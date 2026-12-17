package com.ems.system.vo;

import java.time.LocalDateTime;

public record DictItemVO(
        Long id,
        String typeCode,
        String typeName,
        String itemCode,
        String itemLabel,
        Integer sortOrder,
        Integer status,
        String remark,
        LocalDateTime createdAt) {
}
