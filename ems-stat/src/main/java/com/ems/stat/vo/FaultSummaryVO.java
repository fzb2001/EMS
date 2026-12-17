package com.ems.stat.vo;

import java.math.BigDecimal;

public record FaultSummaryVO(
        int faultCount,
        int equipmentCount,
        BigDecimal faultRate,
        long totalDowntimeMinutes,
        BigDecimal mtbfHours,
        BigDecimal mttrHours,
        BigDecimal responseHours,
        long urgentOrderCount,
        long timelyOrderCount,
        BigDecimal timelyRate) {
}
