package com.ems.stat.vo;

import java.math.BigDecimal;
import java.time.LocalDate;

public record OverviewVO(
        LocalDate startDate,
        LocalDate endDate,
        int equipmentCount,
        int faultCount,
        BigDecimal faultRate,
        long totalDowntimeMinutes,
        BigDecimal mtbfHours,
        BigDecimal mttrHours,
        BigDecimal responseHours,
        BigDecimal totalWorkHours,
        BigDecimal totalPartsAmount,
        int shortageOrderCount,
        long urgentOrderCount,
        long timelyOrderCount,
        BigDecimal timelyRate) {
}
