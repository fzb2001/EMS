package com.ems.repair.vo;

import java.time.LocalDateTime;

public record WorkOrderVO(
        Long id,
        String orderNo,
        String orderType,
        String orderTypeLabel,
        Long equipmentId,
        String equipmentName,
        String equipmentCode,
        String faultDesc,
        String status,
        String statusLabel,
        String priority,
        String priorityLabel,
        Long assigneeId,
        String assigneeName,
        Long deptId,
        String deptName,
        LocalDateTime assignedAt,
        LocalDateTime createdAt,
        boolean downtime,
        boolean overdue) {
}
