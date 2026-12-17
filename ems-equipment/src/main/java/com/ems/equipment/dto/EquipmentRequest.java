package com.ems.equipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record EquipmentRequest(
        @NotBlank(message = "设备名称不能为空") @Size(max = 64, message = "设备名称长度不能超过 64 位") String name,
        @NotNull(message = "设备分类不能为空") Long categoryId,
        @NotNull(message = "安装位置不能为空") Long locationId,
        @Size(max = 64, message = "型号长度不能超过 64 位") String model,
        @Size(max = 64, message = "制造商长度不能超过 64 位") String manufacturer,
        LocalDate purchaseDate,
        @Size(max = 255, message = "备注长度不能超过 255 位") String remark) {
}
