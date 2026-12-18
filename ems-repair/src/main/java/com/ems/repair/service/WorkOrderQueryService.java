package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.OrderType;
import com.ems.common.enums.Priority;
import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.service.EquipmentService;
import com.ems.equipment.vo.EquipmentVO;
import com.ems.repair.dto.WorkOrderQuery;
import com.ems.repair.entity.RpRequest;
import com.ems.repair.entity.RpSupplement;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.entity.RpWorkOrderLog;
import com.ems.repair.mapper.RpRequestMapper;
import com.ems.repair.mapper.RpSupplementMapper;
import com.ems.repair.mapper.RpWorkOrderLogMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.vo.EquipmentBriefVO;
import com.ems.repair.vo.EquipmentHistoryVO;
import com.ems.repair.vo.LogItemVO;
import com.ems.repair.vo.RequestInfoVO;
import com.ems.repair.vo.SupplementItemVO;
import com.ems.repair.vo.UsageItemVO;
import com.ems.repair.vo.WorkOrderDetailVO;
import com.ems.repair.vo.WorkOrderVO;
import com.ems.spare.service.SpareUsageService;
import com.ems.spare.vo.UsageVO;
import com.ems.system.service.DepartmentService;
import com.ems.system.vo.DepartmentVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T25/T26 工单查询：列表（数据范围 + overdue + 筛选排序）、我的工单、详情聚合与超时计算。
 */
@Service
public class WorkOrderQueryService {

    private static final String OVERDUE_ORDER_EXPR = "(CASE WHEN priority = 'URGENT' AND status = 'ASSIGNED' "
            + "AND assigned_at < (NOW() - INTERVAL 2 HOUR) THEN 0 ELSE 1 END) ASC";

    private final RpWorkOrderMapper workOrderMapper;
    private final RpRequestMapper requestMapper;
    private final RpWorkOrderLogMapper logMapper;
    private final SysUserMapper userMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final DepartmentService departmentService;
    private final EquipmentService equipmentService;
    private final RpSupplementMapper supplementMapper;
    private final SpareUsageService spareUsageService;
    private final ObjectMapper objectMapper;

    public WorkOrderQueryService(RpWorkOrderMapper workOrderMapper, RpRequestMapper requestMapper,
                                 RpWorkOrderLogMapper logMapper, SysUserMapper userMapper,
                                 EqEquipmentMapper equipmentMapper, DepartmentService departmentService,
                                 EquipmentService equipmentService, RpSupplementMapper supplementMapper,
                                 SpareUsageService spareUsageService, ObjectMapper objectMapper) {
        this.workOrderMapper = workOrderMapper;
        this.requestMapper = requestMapper;
        this.logMapper = logMapper;
        this.userMapper = userMapper;
        this.equipmentMapper = equipmentMapper;
        this.departmentService = departmentService;
        this.equipmentService = equipmentService;
        this.supplementMapper = supplementMapper;
        this.spareUsageService = spareUsageService;
        this.objectMapper = objectMapper;
    }

    public PageResult<WorkOrderVO> page(WorkOrderQuery query, UserContext user) {
        LambdaQueryWrapper<RpWorkOrder> wrapper = new LambdaQueryWrapper<>();
        applyDataScope(wrapper, user);
        return doPage(query, wrapper, false);
    }

    public PageResult<WorkOrderVO> my(WorkOrderQuery query, UserContext user) {
        LambdaQueryWrapper<RpWorkOrder> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(RpWorkOrder::getAssigneeId, user.getUserId());
        return doPage(query, wrapper, true);
    }

    /**
     * T65 设备维修历史：返回该设备全部历史工单（故障 + PM，含全部状态），按创建时间倒序。
     * 先通过设备服务校验设备存在与数据范围（操作员跨车间 403、不存在 404）。
     */
    public List<EquipmentHistoryVO> equipmentHistory(Long equipmentId, UserContext user) {
        equipmentService.get(equipmentId, user);
        List<RpWorkOrder> orders = workOrderMapper.selectList(new LambdaQueryWrapper<RpWorkOrder>()
                .eq(RpWorkOrder::getEquipmentId, equipmentId)
                .orderByDesc(RpWorkOrder::getCreatedAt)
                .orderByDesc(RpWorkOrder::getId));
        if (orders.isEmpty()) {
            return List.of();
        }
        Set<Long> requestIds = orders.stream().map(RpWorkOrder::getRequestId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> assigneeIds = orders.stream().map(RpWorkOrder::getAssigneeId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, RpRequest> requests = loadRequests(requestIds);
        Map<Long, SysUser> assignees = loadUsers(assigneeIds);
        LocalDateTime now = LocalDateTime.now();
        List<EquipmentHistoryVO> result = new ArrayList<>();
        for (RpWorkOrder order : orders) {
            OrderType orderType = OrderType.valueOf(order.getOrderType());
            WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
            Priority priority = Priority.valueOf(order.getPriority());
            RpRequest request = order.getRequestId() == null ? null : requests.get(order.getRequestId());
            SysUser assignee = order.getAssigneeId() == null ? null : assignees.get(order.getAssigneeId());
            result.add(new EquipmentHistoryVO(order.getId(), order.getOrderNo(), orderType.name(),
                    orderType.getLabel(), status.name(), status.getLabel(), priority.name(), priority.getLabel(),
                    order.getAssigneeId(), assignee == null ? null : assignee.getRealName(),
                    request == null ? null : request.getFaultDesc(), order.getCreatedAt(), order.getAcceptedAt(),
                    order.getCompletedAt(), order.getClosedAt(), order.getCancelledAt(), order.getWorkHours(),
                    order.getDowntimeMinutes(), order.getFaultCause(), order.getRepairAction(),
                    Integer.valueOf(1).equals(order.getShortageFlag()),
                    isOverdue(priority, status, order.getAssignedAt(), now)));
        }
        return result;
    }

    public WorkOrderDetailVO detail(Long id, UserContext user) {
        RpWorkOrder order = workOrderMapper.selectById(id);
        if (order == null) {
            throw BizException.notFound("工单不存在");
        }
        assertCanView(order, user);
        return buildDetail(order);
    }

    public void assertCanView(RpWorkOrder order, UserContext user) {
        Role role = user.getRole();
        if (role == Role.ADMIN || role == Role.EQUIP_MANAGER) {
            return;
        }
        if (role == Role.OPERATOR || role == Role.PRODUCTION_SUPERVISOR) {
            if (!Objects.equals(order.getDeptId(), user.getDeptId())) {
                throw BizException.forbidden("无权访问其他车间的工单");
            }
            return;
        }
        if (role == Role.TECHNICIAN) {
            if (!Objects.equals(order.getAssigneeId(), user.getUserId())) {
                throw BizException.forbidden("无权访问他人的工单");
            }
            return;
        }
        throw BizException.forbidden("无权访问该工单");
    }

    public WorkOrderDetailVO buildDetail(RpWorkOrder order) {
        LocalDateTime now = LocalDateTime.now();
        WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
        Priority priority = Priority.valueOf(order.getPriority());
        OrderType orderType = OrderType.valueOf(order.getOrderType());

        String assigneeName = null;
        if (order.getAssigneeId() != null) {
            SysUser assignee = userMapper.selectById(order.getAssigneeId());
            assigneeName = assignee == null ? null : assignee.getRealName();
        }
        Map<Long, String> deptNames = deptNameMap();
        String deptName = order.getDeptId() == null ? null : deptNames.get(order.getDeptId());

        EquipmentBriefVO equipment = buildEquipmentBrief(order.getEquipmentId());
        RequestInfoVO requestInfo = buildRequestInfo(order.getRequestId());

        List<RpWorkOrderLog> logs = logMapper.selectList(new LambdaQueryWrapper<RpWorkOrderLog>()
                .eq(RpWorkOrderLog::getWorkOrderId, order.getId())
                .orderByAsc(RpWorkOrderLog::getId));
        Set<Long> operatorIds = logs.stream().map(RpWorkOrderLog::getOperatorId)
                .filter(id -> id != null && id > 0).collect(Collectors.toSet());
        Map<Long, SysUser> operators = loadUsers(operatorIds);
        List<LogItemVO> logVOs = logs.stream().map(log -> new LogItemVO(
                log.getId(), log.getAction(), actionLabel(log.getAction()), log.getOperatorId(),
                operatorName(log.getOperatorId(), operators), log.getRemark(), log.getCreatedAt())).toList();

        boolean overdue = isOverdue(priority, status, order.getAssignedAt(), now);
        List<SupplementItemVO> supplements = buildSupplements(order.getId());
        List<UsageItemVO> usages = buildUsages(order.getId());

        return new WorkOrderDetailVO(
                order.getId(), order.getOrderNo(), orderType.name(), orderType.getLabel(),
                status.name(), status.getLabel(), priority.name(), priority.getLabel(),
                order.getAssigneeId(), assigneeName, order.getDeptId(), deptName, overdue,
                order.getAssignedAt(), order.getAcceptedAt(), order.getCompletedAt(), order.getConfirmedAt(),
                order.getClosedAt(), order.getCancelledAt(), order.getCreatedAt(),
                order.getFaultCause(), order.getRepairAction(), order.getWorkHours(), order.getRecoveryTime(),
                order.getDowntimeMinutes(), order.getRejectCount(), order.getRejectReason(), order.getCancelReason(),
                order.getEquipmentRestored(), Integer.valueOf(1).equals(order.getShortageFlag()), order.getVersion(),
                equipment, requestInfo, supplements, usages, logVOs);
    }

    private List<SupplementItemVO> buildSupplements(Long workOrderId) {
        List<RpSupplement> supplements = supplementMapper.selectList(new LambdaQueryWrapper<RpSupplement>()
                .eq(RpSupplement::getWorkOrderId, workOrderId)
                .orderByAsc(RpSupplement::getId));
        if (supplements.isEmpty()) {
            return List.of();
        }
        Set<Long> userIds = new HashSet<>();
        for (RpSupplement supplement : supplements) {
            if (supplement.getApplicantId() != null) {
                userIds.add(supplement.getApplicantId());
            }
            if (supplement.getApprovedBy() != null) {
                userIds.add(supplement.getApprovedBy());
            }
        }
        Map<Long, SysUser> users = loadUsers(userIds);
        return supplements.stream().map(supplement -> {
            SysUser applicant = supplement.getApplicantId() == null ? null
                    : users.get(supplement.getApplicantId());
            SysUser approver = supplement.getApprovedBy() == null ? null : users.get(supplement.getApprovedBy());
            return new SupplementItemVO(supplement.getId(), supplement.getSupplementNo(),
                    applicant == null ? null : applicant.getRealName(), supplement.getSupplementDesc(),
                    supplement.getStatus(), Integer.valueOf(1).equals(supplement.getIsProxy()),
                    approver == null ? null : approver.getRealName(), supplement.getCreatedAt());
        }).toList();
    }

    private List<UsageItemVO> buildUsages(Long workOrderId) {
        List<UsageVO> usages = spareUsageService.listByWorkOrder(workOrderId);
        if (usages.isEmpty()) {
            return List.of();
        }
        return usages.stream().map(u -> new UsageItemVO(u.id(), u.partId(), u.partName(), u.quantity(),
                u.unitPrice(), u.amount(), u.usedAt())).toList();
    }

    public static boolean isOverdue(Priority priority, WorkOrderStatus status, LocalDateTime assignedAt,
                                    LocalDateTime now) {
        return priority == Priority.URGENT && status == WorkOrderStatus.ASSIGNED && assignedAt != null
                && assignedAt.isBefore(now.minusHours(2));
    }

    private PageResult<WorkOrderVO> doPage(WorkOrderQuery query, LambdaQueryWrapper<RpWorkOrder> wrapper,
                                           boolean ignoreAssigneeFilter) {
        int pageNum = Math.max(query.pageNum(), 1);
        int pageSize = query.pageSize() <= 0 ? 10 : Math.min(query.pageSize(), 100);
        if (StringUtils.hasText(query.orderNo())) {
            wrapper.like(RpWorkOrder::getOrderNo, query.orderNo().trim());
        }
        if (StringUtils.hasText(query.equipmentKeyword())) {
            String kw = query.equipmentKeyword().trim();
            List<Long> eqIds = equipmentMapper.selectList(new LambdaQueryWrapper<EqEquipment>()
                            .and(w -> w.like(EqEquipment::getCode, kw).or().like(EqEquipment::getName, kw)))
                    .stream().map(EqEquipment::getId).toList();
            if (eqIds.isEmpty()) {
                return PageResult.empty(pageNum, pageSize);
            }
            wrapper.in(RpWorkOrder::getEquipmentId, eqIds);
        }
        if (query.status() != null && !query.status().isEmpty()) {
            wrapper.in(RpWorkOrder::getStatus, query.status().stream().map(Enum::name).toList());
        }
        if (query.priority() != null) {
            wrapper.eq(RpWorkOrder::getPriority, query.priority().name());
        }
        if (!ignoreAssigneeFilter && query.assigneeId() != null) {
            wrapper.eq(RpWorkOrder::getAssigneeId, query.assigneeId());
        }
        if (query.deptId() != null) {
            wrapper.eq(RpWorkOrder::getDeptId, query.deptId());
        }
        if (query.startDate() != null) {
            wrapper.ge(RpWorkOrder::getCreatedAt, query.startDate().atStartOfDay());
        }
        if (query.endDate() != null) {
            wrapper.lt(RpWorkOrder::getCreatedAt, query.endDate().plusDays(1).atStartOfDay());
        }
        if (Boolean.TRUE.equals(query.overdueOnly())) {
            wrapper.eq(RpWorkOrder::getPriority, Priority.URGENT.name())
                    .eq(RpWorkOrder::getStatus, WorkOrderStatus.ASSIGNED.name())
                    .lt(RpWorkOrder::getAssignedAt, LocalDateTime.now().minusHours(2));
        }
        wrapper.last("ORDER BY " + OVERDUE_ORDER_EXPR + ", " + buildSort(query.sort()));
        Page<RpWorkOrder> page = workOrderMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<WorkOrderVO> list = toVOList(page.getRecords(), LocalDateTime.now());
        return PageResult.of(list, page.getTotal(), pageNum, pageSize);
    }

    private List<WorkOrderVO> toVOList(List<RpWorkOrder> orders, LocalDateTime now) {
        if (orders.isEmpty()) {
            return List.of();
        }
        Set<Long> equipmentIds = new HashSet<>();
        Set<Long> requestIds = new HashSet<>();
        Set<Long> assigneeIds = new HashSet<>();
        for (RpWorkOrder order : orders) {
            equipmentIds.add(order.getEquipmentId());
            if (order.getRequestId() != null) {
                requestIds.add(order.getRequestId());
            }
            if (order.getAssigneeId() != null) {
                assigneeIds.add(order.getAssigneeId());
            }
        }
        Map<Long, EqEquipment> equipments = loadEquipments(equipmentIds);
        Map<Long, RpRequest> requests = loadRequests(requestIds);
        Map<Long, SysUser> assignees = loadUsers(assigneeIds);
        Map<Long, String> deptNames = deptNameMap();

        List<WorkOrderVO> result = new ArrayList<>();
        for (RpWorkOrder order : orders) {
            WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
            Priority priority = Priority.valueOf(order.getPriority());
            OrderType orderType = OrderType.valueOf(order.getOrderType());
            EqEquipment equipment = equipments.get(order.getEquipmentId());
            RpRequest request = order.getRequestId() == null ? null : requests.get(order.getRequestId());
            SysUser assignee = order.getAssigneeId() == null ? null : assignees.get(order.getAssigneeId());
            boolean downtime = request != null && Integer.valueOf(1).equals(request.getIsDowntime());
            boolean overdue = isOverdue(priority, status, order.getAssignedAt(), now);
            result.add(new WorkOrderVO(order.getId(), order.getOrderNo(), orderType.name(), orderType.getLabel(),
                    order.getEquipmentId(), equipment == null ? null : equipment.getName(),
                    equipment == null ? null : equipment.getCode(),
                    request == null ? null : request.getFaultDesc(),
                    status.name(), status.getLabel(), priority.name(), priority.getLabel(),
                    order.getAssigneeId(), assignee == null ? null : assignee.getRealName(),
                    order.getDeptId(), order.getDeptId() == null ? null : deptNames.get(order.getDeptId()),
                    order.getAssignedAt(), order.getCreatedAt(), downtime, overdue));
        }
        return result;
    }

    private void applyDataScope(LambdaQueryWrapper<RpWorkOrder> wrapper, UserContext user) {
        Role role = user.getRole();
        if (role == Role.ADMIN || role == Role.EQUIP_MANAGER) {
            return;
        }
        if (role == Role.OPERATOR || role == Role.PRODUCTION_SUPERVISOR) {
            wrapper.eq(RpWorkOrder::getDeptId, user.getDeptId() == null ? -1L : user.getDeptId());
            return;
        }
        if (role == Role.TECHNICIAN) {
            wrapper.eq(RpWorkOrder::getAssigneeId, user.getUserId());
            return;
        }
        wrapper.eq(RpWorkOrder::getId, -1L);
    }

    private String buildSort(String sort) {
        if (!StringUtils.hasText(sort)) {
            return "created_at DESC, id DESC";
        }
        String[] parts = sort.split(",");
        if (parts.length != 2) {
            throw BizException.badRequest("不支持的排序方式");
        }
        String direction = parts[1].trim().toLowerCase();
        if (!"asc".equals(direction) && !"desc".equals(direction)) {
            throw BizException.badRequest("不支持的排序方式");
        }
        String column = switch (parts[0].trim()) {
            case "createdAt" -> "created_at";
            case "assignedAt" -> "assigned_at";
            case "orderNo" -> "order_no";
            case "priority" -> "FIELD(priority,'URGENT','NORMAL','LOW')";
            default -> throw BizException.badRequest("不支持的排序字段");
        };
        return column + " " + direction.toUpperCase() + ", id DESC";
    }

    private EquipmentBriefVO buildEquipmentBrief(Long equipmentId) {
        if (equipmentId == null) {
            return null;
        }
        try {
            EquipmentVO vo = equipmentService.detail(equipmentId);
            return new EquipmentBriefVO(vo.id(), vo.code(), vo.name(), vo.categoryName(), vo.locationPath(),
                    vo.deptName(), vo.status(), vo.statusLabel());
        } catch (BizException ex) {
            EqEquipment equipment = equipmentMapper.selectById(equipmentId);
            if (equipment == null) {
                return null;
            }
            return new EquipmentBriefVO(equipment.getId(), equipment.getCode(), equipment.getName(), null, null,
                    null, equipment.getStatus(), null);
        }
    }

    private RequestInfoVO buildRequestInfo(Long requestId) {
        if (requestId == null) {
            return null;
        }
        RpRequest request = requestMapper.selectById(requestId);
        if (request == null) {
            return null;
        }
        SysUser reporter = request.getReporterId() == null ? null : userMapper.selectById(request.getReporterId());
        Priority priority = Priority.valueOf(request.getPriority());
        return new RequestInfoVO(request.getId(), request.getRequestNo(), request.getReporterId(),
                reporter == null ? null : reporter.getRealName(), request.getFaultDesc(),
                priority.name(), priority.getLabel(), Integer.valueOf(1).equals(request.getIsDowntime()),
                request.getDowntimeStart(), parsePhotos(request.getPhotos()), request.getCreatedAt());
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

    private String actionLabel(String action) {
        try {
            return WorkOrderAction.valueOf(action).getLabel();
        } catch (IllegalArgumentException ex) {
            return action;
        }
    }

    private String operatorName(Long operatorId, Map<Long, SysUser> operators) {
        if (operatorId == null || operatorId == 0L) {
            return "系统";
        }
        SysUser operator = operators.get(operatorId);
        return operator == null ? "用户#" + operatorId : operator.getRealName();
    }

    private Map<Long, EqEquipment> loadEquipments(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return equipmentMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(EqEquipment::getId, Function.identity(), (a, b) -> a));
    }

    private Map<Long, RpRequest> loadRequests(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return requestMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(RpRequest::getId, Function.identity(), (a, b) -> a));
    }

    private Map<Long, SysUser> loadUsers(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
    }

    private Map<Long, String> deptNameMap() {
        Map<Long, String> map = new HashMap<>();
        for (DepartmentVO dept : departmentService.list()) {
            map.put(dept.id(), dept.name());
        }
        return map;
    }
}
