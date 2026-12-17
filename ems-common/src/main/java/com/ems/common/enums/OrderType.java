package com.ems.common.enums;

/**
 * 工单类型：FAULT 故障工单（来自报修单），PM 预防性维护工单（V1.1）。
 */
public enum OrderType implements LabeledEnum {

    FAULT("故障工单"),
    PM("预防性维护工单");

    private final String label;

    OrderType(String label) {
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
