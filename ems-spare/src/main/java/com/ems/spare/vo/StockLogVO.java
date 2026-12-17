package com.ems.spare.vo;

import java.time.LocalDateTime;

public record StockLogVO(
        Long id,
        Long partId,
        String partNo,
        String partName,
        String changeType,
        String changeTypeLabel,
        Integer quantity,
        Integer beforeQty,
        Integer afterQty,
        Long refId,
        Long operatorId,
        String operatorName,
        String remark,
        LocalDateTime createdAt) {
}
