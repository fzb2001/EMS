package com.ems.repair.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 备件领用项（M3 备件模块接入后填充，结构对齐接口文档 §6.1）。 */
public record UsageItemVO(
        Long id,
        Long partId,
        String partName,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal amount,
        LocalDateTime usedAt) {
}
