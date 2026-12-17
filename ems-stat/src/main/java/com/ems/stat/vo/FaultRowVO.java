package com.ems.stat.vo;

import java.math.BigDecimal;

public record FaultRowVO(
        Long dimensionId,
        String dimensionName,
        String dimensionCode,
        int equipmentCount,
        int faultCount,
        BigDecimal faultRate,
        long downtimeMinutes,
        BigDecimal mtbfHours,
        BigDecimal mttrHours,
        BigDecimal responseHours) {
}
