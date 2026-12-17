package com.ems.repair.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SupplementCreateRequest(
        @NotNull(message = "请选择工单") Long workOrderId,
        @NotBlank(message = "请填写补充说明") @Size(max = 1000, message = "补充说明长度不能超过 1000 位") String supplementDesc,
        List<String> photos) {
}
