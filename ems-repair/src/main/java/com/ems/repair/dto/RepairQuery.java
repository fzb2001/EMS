package com.ems.repair.dto;

import com.ems.common.enums.Priority;
import com.ems.common.enums.RequestStatus;

import java.time.LocalDate;

public record RepairQuery(
        int pageNum,
        int pageSize,
        RequestStatus status,
        Long deptId,
        Long equipmentId,
        String keyword,
        Priority priority,
        LocalDate startDate,
        LocalDate endDate) {
}
