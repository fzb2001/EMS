package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.Priority;
import com.ems.common.enums.RequestStatus;
import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.repair.dto.RepairQuery;
import com.ems.repair.entity.RpRequest;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpRequestMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.vo.RepairDetailVO;
import com.ems.repair.vo.RepairVO;
import com.ems.repair.vo.WorkOrderDetailVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import com.ems.system.service.DepartmentService;
import com.ems.system.vo.DepartmentVO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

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
 * T24/T25 报修单查询：分页（数据范围）、我的报修（H5）、详情（含关联工单与时间线）。
 */
@Service
public class RepairQueryService {

    private final RpRequestMapper requestMapper;
    private final RpWorkOrderMapper workOrderMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final SysUserMapper userMapper;
    private final DepartmentService departmentService;
    private final WorkOrderQueryService workOrderQueryService;
    private final ObjectMapper objectMapper;

    public RepairQueryService(RpRequestMapper requestMapper, RpWorkOrderMapper workOrderMapper,
                              EqEquipmentMapper equipmentMapper, SysUserMapper userMapper,
                              DepartmentService departmentService, WorkOrderQueryService workOrderQueryService,
                              ObjectMapper objectMapper) {
        this.requestMapper = requestMapper;
        this.workOrderMapper = workOrderMapper;
        this.equipmentMapper = equipmentMapper;
        this.userMapper = userMapper;
        this.departmentService = departmentService;
        this.workOrderQueryService = workOrderQueryService;
        this.objectMapper = objectMapper;
    }

    public PageResult<RepairVO> page(RepairQuery query, UserContext user) {
        int pageNum = Math.max(query.pageNum(), 1);
        int pageSize = query.pageSize() <= 0 ? 10 : Math.min(query.pageSize(), 100);
        LambdaQueryWrapper<RpRequest> wrapper = new LambdaQueryWrapper<>();
        if (user.getRole() == Role.OPERATOR || user.getRole() == Role.PRODUCTION_SUPERVISOR) {
            wrapper.eq(RpRequest::getDeptId, user.getDeptId() == null ? -1L : user.getDeptId());
        } else if (query.deptId() != null) {
            wrapper.eq(RpRequest::getDeptId, query.deptId());
        }
        if (query.status() != null) {
            wrapper.eq(RpRequest::getStatus, query.status().name());
        }
        if (query.equipmentId() != null) {
            wrapper.eq(RpRequest::getEquipmentId, query.equipmentId());
        }
        if (query.priority() != null) {
            wrapper.eq(RpRequest::getPriority, query.priority().name());
        }
        if (StringUtils.hasText(query.keyword())) {
            String kw = query.keyword().trim();
            List<Long> eqIds = equipmentMapper.selectList(new LambdaQueryWrapper<EqEquipment>()
                            .and(w -> w.like(EqEquipment::getCode, kw).or().like(EqEquipment::getName, kw)))
                    .stream().map(EqEquipment::getId).toList();
            if (eqIds.isEmpty()) {
                return PageResult.empty(pageNum, pageSize);
            }
            wrapper.in(RpRequest::getEquipmentId, eqIds);
        }
        if (query.startDate() != null) {
            wrapper.ge(RpRequest::getCreatedAt, query.startDate().atStartOfDay());
        }
        if (query.endDate() != null) {
            wrapper.lt(RpRequest::getCreatedAt, query.endDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc(RpRequest::getCreatedAt).orderByDesc(RpRequest::getId);
        Page<RpRequest> page = requestMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        return PageResult.of(toVOList(page.getRecords(), user), page.getTotal(), pageNum, pageSize);
    }

    public List<RepairVO> my(UserContext user) {
        List<RpRequest> requests = requestMapper.selectList(new LambdaQueryWrapper<RpRequest>()
                .eq(RpRequest::getReporterId, user.getUserId())
                .orderByDesc(RpRequest::getCreatedAt)
                .orderByDesc(RpRequest::getId));
        return toVOList(requests, user);
    }

    public RepairDetailVO detail(Long id, UserContext user) {
        RpRequest request = requestMapper.selectById(id);
        if (request == null) {
            throw BizException.notFound("报修单不存在");
        }
        RpWorkOrder order = findOrderByRequest(id);
        assertCanView(request, order, user);
        Role role = user.getRole();
        boolean canCancel = canCancel(order, request, user);
        WorkOrderDetailVO workOrder = order == null ? null : workOrderQueryService.buildDetail(order);
        return new RepairDetailVO(request.getId(), request.getRequestNo(), request.getEquipmentId(),
                equipmentCode(request.getEquipmentId()), equipmentName(request.getEquipmentId()),
                request.getDeptId(), deptName(request.getDeptId()), request.getReporterId(),
                userName(request.getReporterId()), request.getFaultDesc(), request.getPriority(),
                priorityLabel(request.getPriority()), Integer.valueOf(1).equals(request.getIsDowntime()),
                request.getDowntimeStart(), parsePhotos(request.getPhotos()), request.getStatus(),
                requestStatusLabel(request.getStatus()), request.getCancelReason(), request.getCancelledAt(),
                request.getCreatedAt(), canCancel, workOrder);
    }

    private List<RepairVO> toVOList(List<RpRequest> requests, UserContext user) {
        if (requests.isEmpty()) {
            return List.of();
        }
        Set<Long> equipmentIds = new HashSet<>();
        Set<Long> reporterIds = new HashSet<>();
        Set<Long> requestIds = new HashSet<>();
        for (RpRequest request : requests) {
            equipmentIds.add(request.getEquipmentId());
            reporterIds.add(request.getReporterId());
            requestIds.add(request.getId());
        }
        Map<Long, EqEquipment> equipments = equipmentMapper.selectBatchIds(equipmentIds).stream()
                .collect(Collectors.toMap(EqEquipment::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysUser> users = userMapper.selectBatchIds(reporterIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> deptNames = deptNameMap();
        List<RpWorkOrder> orders = workOrderMapper.selectList(new LambdaQueryWrapper<RpWorkOrder>()
                .in(RpWorkOrder::getRequestId, requestIds));
        Map<Long, RpWorkOrder> orderByRequest = new HashMap<>();
        Set<Long> assigneeIds = new HashSet<>();
        for (RpWorkOrder order : orders) {
            orderByRequest.putIfAbsent(order.getRequestId(), order);
            if (order.getAssigneeId() != null) {
                assigneeIds.add(order.getAssigneeId());
            }
        }
        Map<Long, SysUser> assignees = assigneeIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(assigneeIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        List<RepairVO> result = new ArrayList<>();
        for (RpRequest request : requests) {
            EqEquipment equipment = equipments.get(request.getEquipmentId());
            SysUser reporter = users.get(request.getReporterId());
            RpWorkOrder order = orderByRequest.get(request.getId());
            WorkOrderStatus orderStatus = order == null ? null : WorkOrderStatus.valueOf(order.getStatus());
            SysUser assignee = order == null || order.getAssigneeId() == null ? null
                    : assignees.get(order.getAssigneeId());
            result.add(new RepairVO(request.getId(), request.getRequestNo(), request.getEquipmentId(),
                    equipment == null ? null : equipment.getCode(),
                    equipment == null ? null : equipment.getName(),
                    request.getDeptId(), request.getDeptId() == null ? null : deptNames.get(request.getDeptId()),
                    request.getReporterId(), reporter == null ? null : reporter.getRealName(),
                    request.getFaultDesc(), request.getPriority(), priorityLabel(request.getPriority()),
                    Integer.valueOf(1).equals(request.getIsDowntime()),
                    request.getStatus(), requestStatusLabel(request.getStatus()), request.getCreatedAt(),
                    parsePhotos(request.getPhotos()),
                    order == null ? null : order.getId(), order == null ? null : order.getOrderNo(),
                    orderStatus == null ? null : orderStatus.name(),
                    orderStatus == null ? null : orderStatus.getLabel(),
                    assignee == null ? null : assignee.getRealName(),
                    canCancel(order, request, user)));
        }
        return result;
    }

    private void assertCanView(RpRequest request, RpWorkOrder order, UserContext user) {
        Role role = user.getRole();
        if (role == Role.ADMIN || role == Role.EQUIP_MANAGER) {
            return;
        }
        if (role == Role.OPERATOR || role == Role.PRODUCTION_SUPERVISOR) {
            if (!Objects.equals(request.getDeptId(), user.getDeptId())) {
                throw BizException.forbidden("无权访问其他车间的报修单");
            }
            return;
        }
        if (role == Role.TECHNICIAN) {
            if (order == null || !Objects.equals(order.getAssigneeId(), user.getUserId())) {
                throw BizException.forbidden("无权访问该报修单");
            }
            return;
        }
        throw BizException.forbidden("无权访问该报修单");
    }

    private boolean canCancel(RpWorkOrder order, RpRequest request, UserContext user) {
        if (order == null) {
            return false;
        }
        String status = order.getStatus();
        boolean cancellableState = WorkOrderStatus.PENDING.name().equals(status)
                || WorkOrderStatus.ASSIGNED.name().equals(status);
        if (!cancellableState) {
            return false;
        }
        if (user.getRole() == Role.EQUIP_MANAGER || user.getRole() == Role.ADMIN) {
            return true;
        }
        return (user.getRole() == Role.OPERATOR || user.getRole() == Role.PRODUCTION_SUPERVISOR)
                && Objects.equals(request.getReporterId(), user.getUserId());
    }

    private RpWorkOrder findOrderByRequest(Long requestId) {
        return workOrderMapper.selectOne(new LambdaQueryWrapper<RpWorkOrder>()
                .eq(RpWorkOrder::getRequestId, requestId).last("LIMIT 1"));
    }

    private String equipmentCode(Long equipmentId) {
        EqEquipment equipment = equipmentMapper.selectById(equipmentId);
        return equipment == null ? null : equipment.getCode();
    }

    private String equipmentName(Long equipmentId) {
        EqEquipment equipment = equipmentMapper.selectById(equipmentId);
        return equipment == null ? null : equipment.getName();
    }

    private String userName(Long userId) {
        if (userId == null) {
            return null;
        }
        SysUser user = userMapper.selectById(userId);
        return user == null ? null : user.getRealName();
    }

    private Map<Long, String> deptNameMap() {
        Map<Long, String> map = new HashMap<>();
        for (DepartmentVO dept : departmentService.list()) {
            map.put(dept.id(), dept.name());
        }
        return map;
    }

    private String deptName(Long deptId) {
        if (deptId == null) {
            return null;
        }
        return deptNameMap().get(deptId);
    }

    private String priorityLabel(String priority) {
        return Priority.valueOf(priority).getLabel();
    }

    private String requestStatusLabel(String status) {
        return RequestStatus.valueOf(status).getLabel();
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
}
