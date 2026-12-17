package com.ems.system.vo;

import java.time.LocalDateTime;

public record DepartmentVO(
        Long id,
        String name,
        String code,
        Integer sortOrder,
        Integer status,
        LocalDateTime createdAt) {
}
