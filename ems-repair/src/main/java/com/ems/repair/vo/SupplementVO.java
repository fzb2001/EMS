package com.ems.repair.vo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 补充报修列表/详情项。canApprove / canReject / canWithdraw / canProxy 由后端按当前用户与状态计算，
 * proxyReason 取值 TIMEOUT（主报修人超 4 小时未处理）/ REPORTER_INACTIVE（主报修人已停用）。
 */
public record SupplementVO(
        Long id,
        String supplementNo,
        Long requestId,
        Long workOrderId,
        String orderNo,
        String requestNo,
        Long equipmentId,
        String equipmentName,
        String equipmentCode,
        Long deptId,
        String deptName,
        Long applicantId,
        String applicantName,
        String supplementDesc,
        List<String> photos,
        String status,
        String statusLabel,
        Long approvedBy,
        String approvedByName,
        LocalDateTime approvedAt,
        boolean isProxy,
        String rejectReason,
        LocalDateTime createdAt,
        Long reporterId,
        String reporterName,
        boolean reporterActive,
        boolean canApprove,
        boolean canReject,
        boolean canWithdraw,
        boolean canProxy,
        String proxyReason) {
}
