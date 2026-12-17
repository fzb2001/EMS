package com.ems.repair.service;

import com.ems.common.enums.Priority;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.equipment.spi.EquipmentActiveOrderProvider;
import com.ems.repair.entity.RpRequest;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpRequestMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 设备模块 SPI 实现：设备详情/扫码/停用校验查询当前活动工单摘要。
 */
@Component
public class RepairActiveOrderProvider implements EquipmentActiveOrderProvider {

    private final RpWorkOrderMapper workOrderMapper;
    private final RpRequestMapper requestMapper;
    private final SysUserMapper userMapper;

    public RepairActiveOrderProvider(RpWorkOrderMapper workOrderMapper, RpRequestMapper requestMapper,
                                     SysUserMapper userMapper) {
        this.workOrderMapper = workOrderMapper;
        this.requestMapper = requestMapper;
        this.userMapper = userMapper;
    }

    @Override
    public Optional<ActiveOrderInfo> findActiveByEquipment(Long equipmentId) {
        if (equipmentId == null) {
            return Optional.empty();
        }
        RpWorkOrder order = workOrderMapper.selectActiveByEquipment(equipmentId);
        if (order == null) {
            return Optional.empty();
        }
        RpRequest request = order.getRequestId() == null ? null : requestMapper.selectById(order.getRequestId());
        String reporterName = request == null ? null : realName(request.getReporterId());
        String assigneeName = realName(order.getAssigneeId());
        return Optional.of(new ActiveOrderInfo(
                order.getId(),
                order.getOrderNo(),
                WorkOrderStatus.valueOf(order.getStatus()),
                Priority.valueOf(order.getPriority()),
                reporterName,
                request == null ? "预防性维护计划" : request.getFaultDesc(),
                order.getCreatedAt(),
                assigneeName));
    }

    private String realName(Long userId) {
        if (userId == null) {
            return null;
        }
        SysUser user = userMapper.selectById(userId);
        return user == null ? null : user.getRealName();
    }
}
