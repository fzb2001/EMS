package com.ems.repair.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record WorkOrderCancelRequest(
        @NotBlank(message = "请填写取消原因") @Size(max = 255, message = "取消原因不能超过 255 个字符") String reason,
        Boolean equipmentRestored) {
}
