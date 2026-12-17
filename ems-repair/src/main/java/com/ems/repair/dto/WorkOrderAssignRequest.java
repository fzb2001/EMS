package com.ems.repair.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record WorkOrderAssignRequest(
        @NotNull(message = "请选择技术员") Long assigneeId,
        @Size(max = 255, message = "备注不能超过 255 个字符") String remark) {
}
