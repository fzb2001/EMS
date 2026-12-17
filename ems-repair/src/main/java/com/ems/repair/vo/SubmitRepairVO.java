package com.ems.repair.vo;

public record SubmitRepairVO(
        Long requestId,
        String requestNo,
        Long workOrderId,
        String orderNo,
        String status,
        String statusLabel,
        String assigneeName) {
}
