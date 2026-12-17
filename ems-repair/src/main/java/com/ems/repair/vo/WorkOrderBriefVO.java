package com.ems.repair.vo;

public record WorkOrderBriefVO(
        Long id,
        String orderNo,
        String status,
        String statusLabel,
        Integer version) {
}
