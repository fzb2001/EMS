package com.ems.equipment.spi;

import com.ems.common.enums.Priority;
import com.ems.common.enums.WorkOrderStatus;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 设备当前活动工单查询扩展点：由 ems-repair（M2）实现，设备模块不反向依赖报修模块。
 * 未提供实现时视为无活动工单（activeOrder = null）。
 */
public interface EquipmentActiveOrderProvider {

    Optional<ActiveOrderInfo> findActiveByEquipment(Long equipmentId);

    record ActiveOrderInfo(
            Long id,
            String orderNo,
            WorkOrderStatus status,
            Priority priority,
            String reporterName,
            String faultDesc,
            LocalDateTime createdAt,
            String assigneeName) {
    }
}
