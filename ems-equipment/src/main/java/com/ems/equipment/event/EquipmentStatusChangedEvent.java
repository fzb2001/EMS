package com.ems.equipment.event;

import com.ems.common.enums.EquipmentStatus;

/**
 * 设备状态变更事件：由 ems-equipment 在状态操作成功后同步发布，
 * ems-pm 监听后自动挂起 / 恢复 PM 计划（6.12.4），避免设备模块反向依赖 PM 模块。
 */
public record EquipmentStatusChangedEvent(Long equipmentId, EquipmentStatus fromStatus, EquipmentStatus toStatus) {
}
