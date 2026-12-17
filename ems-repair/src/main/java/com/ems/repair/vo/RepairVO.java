package com.ems.repair.vo;

import java.time.LocalDateTime;
import java.util.List;

public record RepairVO(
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
        String status,
        String statusLabel,
        LocalDateTime createdAt,
        List<String> photos,
        Long workOrderId,
        String orderNo,
        String orderStatus,
        String orderStatusLabel,
        String assigneeName,
        boolean canCancel) {
}
