package com.ems.repair.vo;

import java.time.LocalDateTime;
import java.util.List;

public record RepairDetailVO(
        Long id,
        String requestNo,
        Long equipmentId,
        String equipmentCode,
        String equipmentName,
        Long deptId,
        String deptName,
        Long reporterId,
        String reporterName,
        String faultDesc,
        String priority,
        String priorityLabel,
        boolean isDowntime,
        LocalDateTime downtimeStart,
        List<String> photos,
        String status,
        String statusLabel,
        String cancelReason,
        LocalDateTime cancelledAt,
        LocalDateTime createdAt,
        boolean canCancel,
        WorkOrderDetailVO workOrder) {
}
