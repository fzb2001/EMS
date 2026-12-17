package com.ems.common.enums;

/**
 * 报修单状态：SUBMITTED 已提交，CANCELLED 已撤销。
 */
public enum RequestStatus implements LabeledEnum {

    SUBMITTED("已提交"),
    CANCELLED("已撤销");

    private final String label;

    RequestStatus(String label) {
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
