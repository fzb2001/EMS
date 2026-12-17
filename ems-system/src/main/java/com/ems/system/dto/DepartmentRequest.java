package com.ems.system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DepartmentRequest(
        @NotBlank(message = "车间名称不能为空") @Size(max = 64, message = "车间名称长度不能超过 64 位") String name,
        @NotBlank(message = "车间编码不能为空") @Size(max = 32, message = "车间编码长度不能超过 32 位") String code,
        @Min(value = 0, message = "排序值不能小于 0") Integer sortOrder,
        @Min(value = 0, message = "状态只能为 0 或 1") @Max(value = 1, message = "状态只能为 0 或 1") Integer status) {
}
