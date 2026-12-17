package com.ems.schedule.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ScheduleVO(
        Long id,
        LocalDate dutyDate,
        Long technicianId,
        String technicianName,
        String remark,
        LocalDateTime createdAt) {
}
