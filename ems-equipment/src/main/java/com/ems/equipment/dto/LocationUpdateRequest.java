package com.ems.equipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LocationUpdateRequest(
        @NotBlank(message = "位置名称不能为空") @Size(max = 64, message = "位置名称长度不能超过 64 位") String name,
        Integer sortOrder) {
}
