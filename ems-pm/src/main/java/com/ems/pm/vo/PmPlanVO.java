package com.ems.pm.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PmPlanVO(
        Long id,
        Long equipmentId,
        String equipmentCode,
        String equipmentName,
        String name,
        String maintainItems,
        Integer cycleDays,
        LocalDate nextDueDate,
        Long ownerId,
        String ownerName,
        String status,
        String statusLabel,
        boolean overdue,
        LocalDate overdueSince,
        Integer skipCount,
        LocalDate lastGeneratedDate,
        int generatedCount,
        int closedCount,
        LocalDateTime createdAt) {
}
