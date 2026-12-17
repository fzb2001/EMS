package com.ems.spare.dto;

import java.time.LocalDate;

public record UsageQuery(int pageNum, int pageSize, Long workOrderId, Long partId,
                         LocalDate startDate, LocalDate endDate) {
}
