package com.ems.spare.dto;

import com.ems.common.enums.StockChangeType;

import java.time.LocalDate;

public record StockLogQuery(int pageNum, int pageSize, Long partId, StockChangeType changeType,
                            LocalDate startDate, LocalDate endDate) {
}
