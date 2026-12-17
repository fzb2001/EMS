package com.ems.spare.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 库存调整：IN 入库（quantity 必为正）；ADJUST 为差值（可正可负），调整后不得为负。
 */
public record StockAdjustRequest(
        @NotBlank(message = "请选择调整类型") String changeType,
        @NotNull(message = "请填写调整数量") Integer quantity,
        @NotBlank(message = "请填写调整备注") @Size(max = 255, message = "备注长度不能超过 255 位") String remark) {
}
