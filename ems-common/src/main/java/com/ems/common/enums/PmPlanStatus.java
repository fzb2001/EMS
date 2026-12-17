package com.ems.common.enums;

/**
 * PM 计划状态（V1.1）：ACTIVE 启用、SUSPENDED 已挂起（设备停用）、DISABLED 已停用。
 */
public enum PmPlanStatus implements LabeledEnum {

    ACTIVE("启用"),
    SUSPENDED("已挂起"),
    DISABLED("已停用");

    private final String label;

    PmPlanStatus(String label) {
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
