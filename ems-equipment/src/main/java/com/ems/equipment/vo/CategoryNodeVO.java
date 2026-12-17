package com.ems.equipment.vo;

import java.util.List;

public record CategoryNodeVO(
        Long id,
        Long parentId,
        String name,
        String code,
        Integer sortOrder,
        List<CategoryNodeVO> children) {
}
