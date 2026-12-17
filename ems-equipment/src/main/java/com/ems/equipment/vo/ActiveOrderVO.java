package com.ems.equipment.vo;

public record ActiveOrderVO(
        Long id,
        String orderNo,
        String status,
        String statusLabel,
        String priority,
        String priorityLabel,
        String reporterName,
        String faultDesc,
        String createdAt,
        String assigneeName) {
}
