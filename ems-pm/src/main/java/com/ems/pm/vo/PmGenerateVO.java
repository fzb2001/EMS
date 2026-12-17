package com.ems.pm.vo;

import java.time.LocalDate;

public record PmGenerateVO(
        Long workOrderId,
        String orderNo,
        String status,
        String statusLabel,
        Long assigneeId,
        String assigneeName,
        LocalDate nextDueDate) {
}
