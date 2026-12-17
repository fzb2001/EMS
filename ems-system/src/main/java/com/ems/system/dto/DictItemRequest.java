package com.ems.system.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DictItemRequest(
        @NotBlank(message = "字典类型编码不能为空") @Size(max = 32, message = "字典类型编码长度不能超过 32 位") String typeCode,
        @NotBlank(message = "字典类型名称不能为空") @Size(max = 64, message = "字典类型名称长度不能超过 64 位") String typeName,
        @NotBlank(message = "字典项编码不能为空") @Size(max = 32, message = "字典项编码长度不能超过 32 位") String itemCode,
        @NotBlank(message = "字典项名称不能为空") @Size(max = 64, message = "字典项名称长度不能超过 64 位") String itemLabel,
        @Min(value = 0, message = "排序值不能小于 0") Integer sortOrder,
        @Min(value = 0, message = "状态只能为 0 或 1") @Max(value = 1, message = "状态只能为 0 或 1") Integer status,
        @Size(max = 255, message = "备注长度不能超过 255 位") String remark) {
}
