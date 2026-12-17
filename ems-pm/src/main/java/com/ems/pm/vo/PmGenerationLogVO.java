package com.ems.pm.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PmGenerationLogVO(
        Long id,
        Long planId,
        String planName,
        String equipmentName,
        LocalDate dueDate,
        Long workOrderId,
        String workOrderNo,
        String result,
        String resultLabel,
        String reason,
        LocalDateTime createdAt) {
}
