package com.ems.equipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CategoryRequest(
        @NotBlank(message = "分类名称不能为空") @Size(max = 64, message = "分类名称长度不能超过 64 位") String name,
        @NotBlank(message = "分类编码不能为空")
        @Pattern(regexp = "^[A-Z0-9]{2,8}$", message = "分类编码需为 2~8 位大写字母或数字")
        String code,
        Long parentId,
        Integer sortOrder) {
}
