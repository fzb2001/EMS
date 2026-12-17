package com.ems.repair.vo;

public record EquipmentBriefVO(
        Long id,
        String code,
        String name,
        String categoryName,
        String locationPath,
        String deptName,
        String status,
        String statusLabel) {
}
