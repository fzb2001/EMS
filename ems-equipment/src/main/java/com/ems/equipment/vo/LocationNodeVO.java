package com.ems.equipment.vo;

import java.util.List;

public record LocationNodeVO(
        Long id,
        Long parentId,
        Integer level,
        String name,
        String code,
        Integer sortOrder,
        List<LocationNodeVO> children) {
}
