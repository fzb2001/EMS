package com.ems.schedule.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record ScheduleCreateRequest(
        @NotNull(message = "请选择值班日期") LocalDate dutyDate,
        @NotEmpty(message = "请选择值班技术员") List<Long> technicianIds,
        @Size(max = 255, message = "备注不能超过 255 个字符") String remark) {
}
