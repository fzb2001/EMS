package com.ems.repair.vo;

import java.time.LocalDateTime;
import java.util.List;

public record RequestInfoVO(
        Long id,
        String requestNo,
        Long reporterId,
        String reporterName,
        String faultDesc,
        String priority,
        String priorityLabel,
        boolean isDowntime,
        LocalDateTime downtimeStart,
        List<String> photos,
        LocalDateTime createdAt) {
}
