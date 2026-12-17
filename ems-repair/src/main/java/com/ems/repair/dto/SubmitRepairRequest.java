package com.ems.repair.dto;

import com.ems.common.enums.Priority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SubmitRepairRequest(
        @NotNull(message = "设备不能为空") Long equipmentId,
        @NotBlank(message = "请填写故障描述") @Size(max = 1000, message = "故障描述不能超过 1000 个字符") String faultDesc,
        Priority priority,
        Boolean isDowntime,
        @Size(max = 3, message = "最多上传 3 张照片") List<String> photos) {

    public Priority effectivePriority() {
        return priority == null ? Priority.NORMAL : priority;
    }

    public boolean downtime() {
        return Boolean.TRUE.equals(isDowntime);
    }
}
