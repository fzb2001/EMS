package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.EquipmentStatus;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.Role;
import com.ems.common.enums.SupplementStatus;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.util.NoGenerator;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.repair.dto.SupplementCreateRequest;
import com.ems.repair.dto.SupplementQuery;
import com.ems.repair.entity.RpRequest;
import com.ems.repair.entity.RpSupplement;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpRequestMapper;
import com.ems.repair.mapper.RpSupplementMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.vo.SupplementActionVO;
import com.ems.repair.vo.SupplementVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import com.ems.system.service.DepartmentService;
import com.ems.system.vo.DepartmentVO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T40/T41 补充报修：提交、同意并入、拒绝、撤回、代行判定与「待我处理」列表。
 * <ul>
 *   <li>不创建新工单、不占用设备锁、不改变原工单状态/assignee/assigned_at；</li>
 *   <li>同意权归主报修人；主报修人停用或超过 4 小时未处理时，本车间主管或设备管理员可代行（is_proxy=1）；</li>
 *   <li>申请人不可自行审批自己的补充报修。</li>
 * </ul>
 */
@Service
public class SupplementService {

    public static final int PROXY_TIMEOUT_HOURS = 4;

    private final RpSupplementMapper supplementMapper;
    private final RpRequestMapper requestMapper;
    private final RpWorkOrderMapper workOrderMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final SysUserMapper userMapper;
    private final DepartmentService departmentService;
    private final WorkOrderLogService logService;
    private final NotifyService notifyService;
    private final NoGenerator noGenerator;
    private final ObjectMapper objectMapper;

    public SupplementService(RpSupplementMapper supplementMapper, RpRequestMapper requestMapper,
                             RpWorkOrderMapper workOrderMapper, EqEquipmentMapper equipmentMapper,
                             SysUserMapper userMapper, DepartmentService departmentService,
                             WorkOrderLogService logService, NotifyService notifyService,
                             NoGenerator noGenerator, ObjectMapper objectMapper) {
        this.supplementMapper = supplementMapper;
        this.requestMapper = requestMapper;
        this.workOrderMapper = workOrderMapper;
        this.equipmentMapper = equipmentMapper;
        this.userMapper = userMapper;
        this.departmentService = departmentService;
        this.logService = logService;
        this.notifyService = notifyService;
        this.noGenerator = noGenerator;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public SupplementVO submit(SupplementCreateRequest request, UserContext user) {
        RpWorkOrder order = workOrderMapper.selectById(request.workOrderId());
        if (order == null) {
            throw BizException.notFound("工单不存在");
        }
        WorkOrderStatus orderStatus = WorkOrderStatus.valueOf(order.getStatus());
        if (!orderStatus.isActive()) {
            throw BizException.badRequest("工单已关闭，请直接报修");
        }
        EqEquipment equipment = equipmentMapper.selectById(order.getEquipmentId());
        if (equipment != null) {
            EquipmentStatus equipmentStatus = EquipmentStatus.valueOf(equipment.getStatus());
            if (equipmentStatus == EquipmentStatus.STOPPED || equipmentStatus == EquipmentStatus.SCRAPPED) {
                throw BizException.badRequest("该设备已停用/报废，无法补充报修");
            }
        }
        if ((user.getRole() == Role.OPERATOR || user.getRole() == Role.PRODUCTION_SUPERVISOR)
                && !Objects.equals(order.getDeptId(), user.getDeptId())) {
            throw BizException.forbidden("无权为其他车间的设备补充报修");
        }
        RpRequest rpRequest = order.getRequestId() == null ? null : requestMapper.selectById(order.getRequestId());
        if (rpRequest == null) {
            throw BizException.badRequest("工单缺少报修单信息，无法补充报修");
        }
        Long pendingCount = supplementMapper.selectCount(new LambdaQueryWrapper<RpSupplement>()
                .eq(RpSupplement::getWorkOrderId, order.getId())
                .eq(RpSupplement::getApplicantId, user.getUserId())
                .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name()));
        if (pendingCount != null && pendingCount > 0) {
            throw BizException.badRequest("您有一条补充报修正在等待主报修人处理");
        }

        LocalDateTime now = LocalDateTime.now();
        RpSupplement supplement = new RpSupplement();
        supplement.setRequestId(rpRequest.getId());
        supplement.setWorkOrderId(order.getId());
        supplement.setEquipmentId(order.getEquipmentId());
        supplement.setDeptId(order.getDeptId());
        supplement.setApplicantId(user.getUserId());
        supplement.setSupplementDesc(request.supplementDesc().trim());
        supplement.setPhotos(toPhotosJson(request.photos()));
        supplement.setStatus(SupplementStatus.PENDING_APPROVAL.name());
        supplement.setIsProxy(0);
        supplement.setCreatedAt(now);
        noGenerator.nextDaily("BC", now.toLocalDate(), supplementMapper::selectMaxNoByPattern, candidate -> {
            supplement.setSupplementNo(candidate);
            supplementMapper.insert(supplement);
            return supplement;
        });

        String applicantName = userNameOf(user.getUserId());
        String equipmentName = equipment == null ? "设备" : equipment.getName();
        notifyService.sendAfterCommit(List.of(rpRequest.getReporterId()), MessageType.SUPPLEMENT_SUBMITTED,
                "有新的补充报修待您确认",
                applicantName + " 申请补充报修设备 " + equipmentName + "，请确认（" + supplement.getSupplementNo()
                        + "，工单 " + order.getOrderNo() + "）",
                NotifyService.REF_SUPPLEMENT, supplement.getId());
        return toVOList(List.of(supplement), user).get(0);
    }

    public PageResult<SupplementVO> page(SupplementQuery query, UserContext user) {
        int pageNum = Math.max(query.pageNum(), 1);
        int pageSize = query.pageSize() <= 0 ? 10 : Math.min(query.pageSize(), 100);
        LambdaQueryWrapper<RpSupplement> wrapper = new LambdaQueryWrapper<>();
        if (user.getRole() == Role.OPERATOR || user.getRole() == Role.PRODUCTION_SUPERVISOR) {
            wrapper.eq(RpSupplement::getDeptId, user.getDeptId() == null ? -1L : user.getDeptId());
        }
        if (query.status() != null) {
            wrapper.eq(RpSupplement::getStatus, query.status().name());
        }
        if (query.workOrderId() != null) {
            wrapper.eq(RpSupplement::getWorkOrderId, query.workOrderId());
        }
        if (query.applicantId() != null) {
            wrapper.eq(RpSupplement::getApplicantId, query.applicantId());
        }
        if (StringUtils.hasText(query.keyword())) {
            String kw = query.keyword().trim();
            List<Long> applicantIds = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                            .like(SysUser::getRealName, kw)).stream().map(SysUser::getId).toList();
            List<Long> orderIds = workOrderMapper.selectList(new LambdaQueryWrapper<RpWorkOrder>()
                            .like(RpWorkOrder::getOrderNo, kw)).stream().map(RpWorkOrder::getId).toList();
            List<Long> equipmentIds = equipmentMapper.selectList(new LambdaQueryWrapper<EqEquipment>()
                            .and(w -> w.like(EqEquipment::getName, kw).or().like(EqEquipment::getCode, kw)))
                    .stream().map(EqEquipment::getId).toList();
            wrapper.and(w -> {
                w.like(RpSupplement::getSupplementNo, kw).or().like(RpSupplement::getSupplementDesc, kw);
                if (!applicantIds.isEmpty()) {
                    w.or().in(RpSupplement::getApplicantId, applicantIds);
                }
                if (!orderIds.isEmpty()) {
                    w.or().in(RpSupplement::getWorkOrderId, orderIds);
                }
                if (!equipmentIds.isEmpty()) {
                    w.or().in(RpSupplement::getEquipmentId, equipmentIds);
                }
            });
        }
        wrapper.orderByDesc(RpSupplement::getCreatedAt).orderByDesc(RpSupplement::getId);
        Page<RpSupplement> page = supplementMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return PageResult.of(toVOList(page.getRecords(), user), page.getTotal(), pageNum, pageSize);
    }

    /** 待我处理：作为主报修人待同意 + 可代行的超时/主报修人停用单据 */
    public List<SupplementVO> pending(UserContext user) {
        List<RpSupplement> candidates = supplementMapper.selectList(new LambdaQueryWrapper<RpSupplement>()
                .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name())
                .orderByAsc(RpSupplement::getCreatedAt).orderByAsc(RpSupplement::getId));
        return toVOList(candidates, user).stream()
                .filter(vo -> !Objects.equals(vo.applicantId(), user.getUserId())
                        && (Objects.equals(vo.reporterId(), user.getUserId()) || vo.canProxy()))
                .toList();
    }

    public SupplementVO detail(Long id, UserContext user) {
        RpSupplement supplement = require(id);
        RpWorkOrder order = workOrderMapper.selectById(supplement.getWorkOrderId());
        RpRequest rpRequest = supplement.getRequestId() == null ? null
                : requestMapper.selectById(supplement.getRequestId());
        Role role = user.getRole();
        boolean allowed = role == Role.ADMIN || role == Role.EQUIP_MANAGER;
        if (!allowed && (role == Role.OPERATOR || role == Role.PRODUCTION_SUPERVISOR)) {
            allowed = Objects.equals(supplement.getDeptId(), user.getDeptId());
        }
        if (!allowed && role == Role.TECHNICIAN) {
            allowed = (order != null && Objects.equals(order.getAssigneeId(), user.getUserId()))
                    || (rpRequest != null && Objects.equals(rpRequest.getReporterId(), user.getUserId()));
        }
        if (!allowed) {
            throw BizException.forbidden("无权访问该补充报修");
        }
        return toVOList(List.of(supplement), user).get(0);
    }

    @Transactional
    public SupplementActionVO approve(Long id, UserContext user) {
        return decide(id, true, null, user);
    }

    @Transactional
    public SupplementActionVO reject(Long id, String reason, UserContext user) {
        return decide(id, false, reason, user);
    }

    @Transactional
    public SupplementActionVO withdraw(Long id, UserContext user) {
        RpSupplement supplement = require(id);
        if (!Objects.equals(supplement.getApplicantId(), user.getUserId())) {
            throw BizException.forbidden("只能撤回自己提交的补充报修");
        }
        if (!SupplementStatus.PENDING_APPROVAL.name().equals(supplement.getStatus())) {
            throw BizException.badRequest("当前状态无法撤回");
        }
        supplementMapper.update(null, new LambdaUpdateWrapper<RpSupplement>()
                .eq(RpSupplement::getId, id)
                .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name())
                .set(RpSupplement::getStatus, SupplementStatus.WITHDRAWN.name()));
        return new SupplementActionVO(SupplementStatus.WITHDRAWN.name(),
                SupplementStatus.WITHDRAWN.getLabel(), false, null, null);
    }

    private SupplementActionVO decide(Long id, boolean approve, String rejectReason, UserContext user) {
        RpSupplement supplement = require(id);
        SupplementStatus status = SupplementStatus.valueOf(supplement.getStatus());
        if (status != SupplementStatus.PENDING_APPROVAL) {
            throw BizException.badRequest("该补充报修已处理");
        }
        if (Objects.equals(supplement.getApplicantId(), user.getUserId())) {
            throw BizException.forbidden(approve ? "申请人不能自行同意补充报修" : "申请人不能自行拒绝补充报修");
        }
        RpRequest rpRequest = supplement.getRequestId() == null ? null
                : requestMapper.selectById(supplement.getRequestId());
        RpWorkOrder order = supplement.getWorkOrderId() == null ? null
                : workOrderMapper.selectById(supplement.getWorkOrderId());
        if (rpRequest == null || order == null) {
            throw BizException.badRequest("补充报修关联的工单信息不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        boolean isOwner = Objects.equals(rpRequest.getReporterId(), user.getUserId());
        if (!isOwner) {
            boolean isEquipManager = user.getRole() == Role.EQUIP_MANAGER;
            boolean isDeptSupervisor = user.getRole() == Role.PRODUCTION_SUPERVISOR
                    && Objects.equals(order.getDeptId(), user.getDeptId());
            if (!isEquipManager && !isDeptSupervisor) {
                throw BizException.forbidden("无权处理该补充报修");
            }
            SysUser reporter = rpRequest.getReporterId() == null ? null
                    : userMapper.selectById(rpRequest.getReporterId());
            boolean reporterActive = reporter != null && Integer.valueOf(1).equals(reporter.getStatus());
            boolean timeoutReached = supplement.getCreatedAt() != null
                    && !supplement.getCreatedAt().isAfter(now.minusHours(PROXY_TIMEOUT_HOURS));
            if (reporterActive && !timeoutReached) {
                throw BizException.forbidden("主报修人未停用且未超过 4 小时，暂不可代行");
            }
        }
        boolean isProxy = !isOwner;
        String equipmentName = equipmentNameOf(order.getEquipmentId());
        String reporterName = userNameOf(rpRequest.getReporterId());
        if (approve) {
            supplementMapper.update(null, new LambdaUpdateWrapper<RpSupplement>()
                    .eq(RpSupplement::getId, id)
                    .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name())
                    .set(RpSupplement::getStatus, SupplementStatus.MERGED.name())
                    .set(RpSupplement::getApprovedBy, user.getUserId())
                    .set(RpSupplement::getApprovedAt, now)
                    .set(RpSupplement::getIsProxy, isProxy ? 1 : 0)
                    .set(RpSupplement::getRejectReason, null));
            WorkOrderStatus orderStatus = WorkOrderStatus.valueOf(order.getStatus());
            String remark = isProxy
                    ? "代 " + reporterName + " 同意，并入补充报修 " + supplement.getSupplementNo()
                    : "并入补充报修 " + supplement.getSupplementNo();
            logService.write(order.getId(), WorkOrderAction.SUPPLEMENT_MERGE, orderStatus, orderStatus,
                    user.getUserId(), remark);
            String proxyNote = isProxy ? "，由 " + userNameOf(user.getUserId()) + " 代行同意" : "";
            if (order.getAssigneeId() != null) {
                notifyService.sendAfterCommit(List.of(order.getAssigneeId()), MessageType.SUPPLEMENT_MERGED,
                        "补充报修已并入", "设备 " + equipmentName + " 的补充报修已并入工单（" + order.getOrderNo() + "）"
                                + proxyNote, NotifyService.REF_SUPPLEMENT, supplement.getId());
            }
            notifyService.sendAfterCommit(List.of(supplement.getApplicantId()), MessageType.SUPPLEMENT_MERGED,
                    "补充报修已并入", "您对设备 " + equipmentName + " 的补充报修已获同意并入工单（"
                            + supplement.getSupplementNo() + "）" + proxyNote,
                    NotifyService.REF_SUPPLEMENT, supplement.getId());
            return new SupplementActionVO(SupplementStatus.MERGED.name(), SupplementStatus.MERGED.getLabel(),
                    isProxy, user.getUserId(), userNameOf(user.getUserId()));
        }
        if (!StringUtils.hasText(rejectReason)) {
            throw BizException.badRequest("请填写驳回原因");
        }
        String reason = rejectReason.trim();
        supplementMapper.update(null, new LambdaUpdateWrapper<RpSupplement>()
                .eq(RpSupplement::getId, id)
                .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name())
                .set(RpSupplement::getStatus, SupplementStatus.REJECTED.name())
                .set(RpSupplement::getRejectReason, reason)
                .set(RpSupplement::getApprovedBy, user.getUserId())
                .set(RpSupplement::getApprovedAt, now)
                .set(RpSupplement::getIsProxy, isProxy ? 1 : 0));
        notifyService.sendAfterCommit(List.of(supplement.getApplicantId()), MessageType.SUPPLEMENT_REJECTED,
                "补充报修被拒绝", "您对设备 " + equipmentName + " 的补充报修未获同意：" + reason + "（"
                        + supplement.getSupplementNo() + "）",
                NotifyService.REF_SUPPLEMENT, supplement.getId());
        return new SupplementActionVO(SupplementStatus.REJECTED.name(), SupplementStatus.REJECTED.getLabel(),
                isProxy, user.getUserId(), userNameOf(user.getUserId()));
    }

    private RpSupplement require(Long id) {
        RpSupplement supplement = supplementMapper.selectById(id);
        if (supplement == null) {
            throw BizException.notFound("补充报修不存在");
        }
        return supplement;
    }

    private List<SupplementVO> toVOList(List<RpSupplement> supplements, UserContext user) {
        if (supplements.isEmpty()) {
            return List.of();
        }
        Set<Long> orderIds = supplements.stream().map(RpSupplement::getWorkOrderId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> requestIds = supplements.stream().map(RpSupplement::getRequestId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> equipmentIds = supplements.stream().map(RpSupplement::getEquipmentId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> userIds = new HashSet<>();
        for (RpSupplement s : supplements) {
            if (s.getApplicantId() != null) {
                userIds.add(s.getApplicantId());
            }
            if (s.getApprovedBy() != null) {
                userIds.add(s.getApprovedBy());
            }
        }
        Map<Long, RpWorkOrder> orders = orderIds.isEmpty() ? Map.of()
                : workOrderMapper.selectBatchIds(orderIds).stream()
                .collect(Collectors.toMap(RpWorkOrder::getId, Function.identity(), (a, b) -> a));
        Map<Long, RpRequest> requests = requestIds.isEmpty() ? Map.of()
                : requestMapper.selectBatchIds(requestIds).stream()
                .collect(Collectors.toMap(RpRequest::getId, Function.identity(), (a, b) -> a));
        for (RpRequest r : requests.values()) {
            if (r.getReporterId() != null) {
                userIds.add(r.getReporterId());
            }
        }
        Map<Long, EqEquipment> equipments = equipmentIds.isEmpty() ? Map.of()
                : equipmentMapper.selectBatchIds(equipmentIds).stream()
                .collect(Collectors.toMap(EqEquipment::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysUser> users = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> deptNames = new HashMap<>();
        for (DepartmentVO dept : departmentService.list()) {
            deptNames.put(dept.id(), dept.name());
        }
        LocalDateTime now = LocalDateTime.now();
        List<SupplementVO> result = new ArrayList<>();
        for (RpSupplement s : supplements) {
            RpWorkOrder order = s.getWorkOrderId() == null ? null : orders.get(s.getWorkOrderId());
            RpRequest rpRequest = s.getRequestId() == null ? null : requests.get(s.getRequestId());
            EqEquipment equipment = s.getEquipmentId() == null ? null : equipments.get(s.getEquipmentId());
            SysUser applicant = s.getApplicantId() == null ? null : users.get(s.getApplicantId());
            SysUser approver = s.getApprovedBy() == null ? null : users.get(s.getApprovedBy());
            Long reporterId = rpRequest == null ? null : rpRequest.getReporterId();
            SysUser reporter = reporterId == null ? null : users.get(reporterId);
            boolean reporterActive = reporter != null && Integer.valueOf(1).equals(reporter.getStatus());
            boolean pending = SupplementStatus.PENDING_APPROVAL.name().equals(s.getStatus());
            boolean isApplicant = Objects.equals(user.getUserId(), s.getApplicantId());
            boolean isOwner = Objects.equals(user.getUserId(), reporterId);
            boolean roleAllowed = user.getRole() == Role.EQUIP_MANAGER
                    || (user.getRole() == Role.PRODUCTION_SUPERVISOR
                    && order != null && Objects.equals(order.getDeptId(), user.getDeptId()));
            boolean timeoutReached = s.getCreatedAt() != null
                    && !s.getCreatedAt().isAfter(now.minusHours(PROXY_TIMEOUT_HOURS));
            boolean canProxy = pending && !isOwner && !isApplicant && roleAllowed
                    && (!reporterActive || timeoutReached);
            boolean canDecide = pending && !isApplicant && (isOwner || canProxy);
            String proxyReason = canProxy ? (reporterActive ? "TIMEOUT" : "REPORTER_INACTIVE") : null;
            SupplementStatus status = SupplementStatus.valueOf(s.getStatus());
            result.add(new SupplementVO(
                    s.getId(), s.getSupplementNo(), s.getRequestId(), s.getWorkOrderId(),
                    order == null ? null : order.getOrderNo(),
                    rpRequest == null ? null : rpRequest.getRequestNo(),
                    s.getEquipmentId(),
                    equipment == null ? null : equipment.getName(),
                    equipment == null ? null : equipment.getCode(),
                    s.getDeptId(), s.getDeptId() == null ? null : deptNames.get(s.getDeptId()),
                    s.getApplicantId(), applicant == null ? null : applicant.getRealName(),
                    s.getSupplementDesc(), parsePhotos(s.getPhotos()),
                    status.name(), status.getLabel(),
                    s.getApprovedBy(), approver == null ? null : approver.getRealName(), s.getApprovedAt(),
                    Integer.valueOf(1).equals(s.getIsProxy()), s.getRejectReason(), s.getCreatedAt(),
                    reporterId, reporter == null ? null : reporter.getRealName(), reporterActive,
                    canDecide, canDecide, pending && isApplicant, canProxy, proxyReason));
        }
        return result;
    }

    private String equipmentNameOf(Long equipmentId) {
        EqEquipment equipment = equipmentId == null ? null : equipmentMapper.selectById(equipmentId);
        return equipment == null ? "设备" : equipment.getName();
    }

    private String userNameOf(Long userId) {
        if (userId == null) {
            return "用户";
        }
        SysUser user = userMapper.selectById(userId);
        return user == null ? "用户#" + userId : user.getRealName();
    }

    private List<String> parsePhotos(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            List<String> photos = objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
            return photos == null ? List.of() : photos;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String toPhotosJson(List<String> photos) {
        if (photos == null || photos.isEmpty()) {
            return null;
        }
        List<String> cleaned = photos.stream().filter(Objects::nonNull).map(String::trim)
                .filter(s -> !s.isEmpty()).toList();
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(cleaned);
        } catch (JsonProcessingException ex) {
            throw BizException.badRequest("照片参数格式不正确");
        }
    }
}
