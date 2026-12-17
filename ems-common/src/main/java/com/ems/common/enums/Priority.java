package com.ems.common.enums;

/**
 * 优先级：紧急工单已派工超过 2 小时未接单判定超时。
 */
public enum Priority implements LabeledEnum {

    URGENT("紧急"),
    NORMAL("一般"),
    LOW("低");

    private final String label;

    Priority(String label) {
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
