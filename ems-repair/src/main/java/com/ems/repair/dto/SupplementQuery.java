package com.ems.repair.dto;

import com.ems.common.enums.SupplementStatus;

public record SupplementQuery(int pageNum, int pageSize, SupplementStatus status, Long workOrderId,
                              Long applicantId, String keyword) {
}
