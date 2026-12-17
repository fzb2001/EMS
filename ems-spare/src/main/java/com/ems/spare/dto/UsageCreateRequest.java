package com.ems.spare.dto;

import jakarta.validation.constraints.NotNull;

public record UsageCreateRequest(
        @NotNull(message = "请选择工单") Long workOrderId,
        @NotNull(message = "请选择备件") Long partId,
        @NotNull(message = "请填写领用数量") Integer quantity) {
}
