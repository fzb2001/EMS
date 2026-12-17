package com.ems.spare.vo;

import java.math.BigDecimal;

public record UsageResultVO(Long usageId, int stockQtyAfter, BigDecimal amount) {
}
