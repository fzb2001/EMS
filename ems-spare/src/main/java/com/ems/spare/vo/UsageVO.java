package com.ems.spare.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record UsageVO(
        Long id,
        Long workOrderId,
        String orderNo,
        String equipmentName,
        Long partId,
        String partNo,
        String partName,
        String spec,
        String unit,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal amount,
        Long usedBy,
        String usedByName,
        LocalDateTime usedAt) {
}
