package com.ems.system.vo;

public record DictOptionVO(
        String typeCode,
        String typeName,
        String itemCode,
        String itemLabel,
        Integer sortOrder) {
}
