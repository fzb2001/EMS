package com.ems.spare.spi;

/**
 * 领用/领用记录所需的工单摘要信息（由 ems-repair 提供，避免 spare 反向依赖 repair）。
 */
public record WorkOrderUsageInfo(
        Long id,
        String orderNo,
        String equipmentName,
        String status,
        String statusLabel,
        Long assigneeId,
        String assigneeName) {
}
