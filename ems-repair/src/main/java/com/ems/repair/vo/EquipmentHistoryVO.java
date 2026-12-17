package com.ems.repair.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** T65 设备维修历史时间线条目（含故障工单与 PM 工单，全部状态） */
public record EquipmentHistoryVO(
        Long id,
        String orderNo,
        String orderType,
        String orderTypeLabel,
        String status,
        String statusLabel,
        String priority,
        String priorityLabel,
        Long assigneeId,
        String assigneeName,
        String faultDesc,
        LocalDateTime createdAt,
        LocalDateTime acceptedAt,
        LocalDateTime completedAt,
        LocalDateTime closedAt,
        LocalDateTime cancelledAt,
        BigDecimal workHours,
        Integer downtimeMinutes,
        String faultCause,
        String repairAction,
        boolean shortageFlag,
        boolean overdue) {
}
