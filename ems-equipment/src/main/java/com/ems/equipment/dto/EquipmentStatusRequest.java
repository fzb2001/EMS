package com.ems.equipment.dto;

import com.ems.common.enums.EquipmentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EquipmentStatusRequest(
        @NotNull(message = "目标状态不能为空") EquipmentStatus targetStatus,
        @Size(max = 255, message = "备注长度不能超过 255 位") String remark) {
}
