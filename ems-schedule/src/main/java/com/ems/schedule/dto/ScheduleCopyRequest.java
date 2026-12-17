package com.ems.schedule.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ScheduleCopyRequest(
        @NotNull(message = "请选择源周起始日") LocalDate fromWeekStart,
        @NotNull(message = "请选择目标周起始日") LocalDate toWeekStart) {
}
