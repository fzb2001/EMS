package com.ems.spare.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PartVO(
        Long id,
        String partNo,
        String name,
        String spec,
        String unit,
        BigDecimal price,
        Integer stockQty,
        Integer safetyStock,
        boolean lowStock,
        LocalDateTime createdAt) {
}
