package com.ems.spare.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record PartCreateRequest(
        @NotBlank(message = "备件名称不能为空") @Size(max = 64, message = "备件名称长度不能超过 64 位") String name,
        @Size(max = 128, message = "规格型号长度不能超过 128 位") String spec,
        @Size(max = 16, message = "单位长度不能超过 16 位") String unit,
        BigDecimal price,
        Integer stockQty,
        Integer safetyStock) {
}
