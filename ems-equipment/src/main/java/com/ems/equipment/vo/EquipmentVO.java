package com.ems.equipment.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record EquipmentVO(
        Long id,
        String code,
        String name,
        Long categoryId,
        String categoryName,
        Long locationId,
        String locationPath,
        Long deptId,
        String deptName,
        String model,
        String manufacturer,
        LocalDate purchaseDate,
        String status,
        String statusLabel,
        boolean manualMaintenance,
        String qrCodeUrl,
        String remark,
        LocalDateTime createdAt,
        ActiveOrderVO activeOrder) {
}
