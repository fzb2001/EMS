package com.ems.repair.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record WorkOrderDetailVO(
        Long id,
        String orderNo,
        String orderType,
        String orderTypeLabel,
        String status,
        String statusLabel,
        String priority,
        String priorityLabel,
        Long assigneeId,
        String assigneeName,
        Long deptId,
        String deptName,
        boolean overdue,
        LocalDateTime assignedAt,
        LocalDateTime acceptedAt,
        LocalDateTime completedAt,
        LocalDateTime confirmedAt,
        LocalDateTime closedAt,
        LocalDateTime cancelledAt,
        LocalDateTime createdAt,
        String faultCause,
        String repairAction,
        BigDecimal workHours,
        LocalDateTime recoveryTime,
        Integer downtimeMinutes,
        Integer rejectCount,
        String rejectReason,
        String cancelReason,
        Integer equipmentRestored,
        boolean shortageFlag,
        Integer version,
        EquipmentBriefVO equipment,
        RequestInfoVO request,
        List<SupplementItemVO> supplements,
        List<UsageItemVO> usages,
        List<LogItemVO> logs) {
}
