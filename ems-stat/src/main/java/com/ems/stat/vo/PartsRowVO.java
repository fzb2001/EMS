package com.ems.stat.vo;

import java.math.BigDecimal;

public record PartsRowVO(
        Long partId,
        String partNo,
        String partName,
        String spec,
        String unit,
        int quantity,
        BigDecimal amount) {
}
