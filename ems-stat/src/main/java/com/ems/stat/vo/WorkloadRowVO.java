package com.ems.stat.vo;

import java.math.BigDecimal;

public record WorkloadRowVO(
        Long userId,
        String userName,
        int acceptedCount,
        int completedCount,
        int closedCount,
        int rejectCount,
        BigDecimal workHours) {
}
