package com.ems.equipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LocationCreateRequest(
        Long parentId,
        @NotBlank(message = "位置名称不能为空") @Size(max = 64, message = "位置名称长度不能超过 64 位") String name,
        @NotBlank(message = "位置编码不能为空") @Size(max = 32, message = "位置编码长度不能超过 32 位") String code,
        Integer sortOrder) {
}
