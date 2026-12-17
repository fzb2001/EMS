package com.ems.repair.service;

import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.spare.spi.SpareWorkOrderGateway;
import com.ems.spare.spi.WorkOrderUsageInfo;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 备件模块访问工单的网关实现：领用校验与工单摘要补齐。
 */
@Service
public class SpareWorkOrderGatewayImpl implements SpareWorkOrderGateway {

    private final RpWorkOrderMapper workOrderMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final SysUserMapper userMapper;

    public SpareWorkOrderGatewayImpl(RpWorkOrderMapper workOrderMapper, EqEquipmentMapper equipmentMapper,
                                     SysUserMapper userMapper) {
        this.workOrderMapper = workOrderMapper;
        this.equipmentMapper = equipmentMapper;
        this.userMapper = userMapper;
    }

    @Override
    public WorkOrderUsageInfo requireUsableForUsage(Long workOrderId, UserContext user) {
        RpWorkOrder order = workOrderId == null ? null : workOrderMapper.selectById(workOrderId);
        if (order == null) {
            throw BizException.notFound("工单不存在");
        }
        WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
        if (status != WorkOrderStatus.IN_PROGRESS && status != WorkOrderStatus.WAITING_CONFIRM) {
            throw BizException.badRequest(String.format("当前工单状态为「%s」，无法领用备件", status.getLabel()));
        }
        if (!Objects.equals(order.getAssigneeId(), user.getUserId())) {
            throw BizException.forbidden("无权为他人工单领用备件");
        }
        return toInfo(order, equipmentName(order.getEquipmentId()), assigneeName(order.getAssigneeId()));
    }

    @Override
    public Map<Long, WorkOrderUsageInfo> lookup(Collection<Long> workOrderIds) {
        if (workOrderIds == null || workOrderIds.isEmpty()) {
            return Map.of();
        }
        List<RpWorkOrder> orders = workOrderMapper.selectBatchIds(workOrderIds);
        if (orders.isEmpty()) {
            return Map.of();
        }
        Set<Long> equipmentIds = orders.stream().map(RpWorkOrder::getEquipmentId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> assigneeIds = orders.stream().map(RpWorkOrder::getAssigneeId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, EqEquipment> equipments = equipmentIds.isEmpty() ? Map.of()
                : equipmentMapper.selectBatchIds(equipmentIds).stream()
                .collect(Collectors.toMap(EqEquipment::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysUser> assignees = assigneeIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(assigneeIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        return orders.stream().map(order -> {
            EqEquipment equipment = order.getEquipmentId() == null ? null : equipments.get(order.getEquipmentId());
            SysUser assignee = order.getAssigneeId() == null ? null : assignees.get(order.getAssigneeId());
            return toInfo(order, equipment == null ? null : equipment.getName(),
                    assignee == null ? null : assignee.getRealName());
        }).collect(Collectors.toMap(WorkOrderUsageInfo::id, Function.identity(), (a, b) -> a));
    }

    private WorkOrderUsageInfo toInfo(RpWorkOrder order, String equipmentName, String assigneeName) {
        WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
        return new WorkOrderUsageInfo(order.getId(), order.getOrderNo(), equipmentName, status.name(),
                status.getLabel(), order.getAssigneeId(), assigneeName);
    }

    private String equipmentName(Long equipmentId) {
        if (equipmentId == null) {
            return null;
        }
        EqEquipment equipment = equipmentMapper.selectById(equipmentId);
        return equipment == null ? null : equipment.getName();
    }

    private String assigneeName(Long assigneeId) {
        if (assigneeId == null) {
            return null;
        }
        SysUser user = userMapper.selectById(assigneeId);
        return user == null ? null : user.getRealName();
    }
}
