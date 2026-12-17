package com.ems.common.enums;

/**
 * 库存变动类型：IN 入库、OUT 领用、ADJUST 调整。
 */
public enum StockChangeType implements LabeledEnum {

    IN("入库"),
    OUT("领用"),
    ADJUST("调整");

    private final String label;

    StockChangeType(String label) {
        this.label = label;
    }

    @Override
    public String getCode() {
        return name();
    }

    @Override
    public String getLabel() {
        return label;
    }
}
