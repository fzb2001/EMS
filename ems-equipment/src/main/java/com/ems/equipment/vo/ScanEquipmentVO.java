package com.ems.equipment.vo;

public record ScanEquipmentVO(
        Long id,
        String code,
        String name,
        String categoryName,
        String locationPath,
        Long deptId,
        String status,
        String statusLabel) {
}
