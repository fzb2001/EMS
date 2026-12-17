package com.ems.repair.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record WorkOrderCompleteRequest(
        String faultCause,
        String repairAction,
        BigDecimal workHours,
        LocalDateTime recoveryTime) {
}
