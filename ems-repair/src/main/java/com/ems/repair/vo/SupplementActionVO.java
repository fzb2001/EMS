package com.ems.repair.vo;

public record SupplementActionVO(
        String status,
        String statusLabel,
        boolean isProxy,
        Long approvedBy,
        String approvedByName) {
}
