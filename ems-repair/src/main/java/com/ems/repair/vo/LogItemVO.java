package com.ems.repair.vo;

import java.time.LocalDateTime;

public record LogItemVO(
        Long id,
        String action,
        String actionLabel,
        Long operatorId,
        String operatorName,
        String remark,
        LocalDateTime createdAt) {
}
