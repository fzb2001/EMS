package com.ems.pm.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record PmPlanRequest(
        @NotNull(message = "请选择关联设备") Long equipmentId,
        @NotBlank(message = "请填写计划名称") @Size(max = 64, message = "计划名称不能超过 64 个字符") String name,
        @NotBlank(message = "请填写维护项目") @Size(max = 1000, message = "维护项目不能超过 1000 个字符")
        String maintainItems,
        @NotNull(message = "请填写周期天数") @Min(value = 1, message = "周期必须为 1~3650 天")
        @Max(value = 3650, message = "周期必须为 1~3650 天") Integer cycleDays,
        @NotNull(message = "请选择下次到期日") LocalDate nextDueDate,
        Long ownerId) {
}
