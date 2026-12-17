package com.ems.common.enums;

/**
 * 工单状态：
 * 活动工单 = PENDING / ASSIGNED / IN_PROGRESS / WAITING_CONFIRM；
 * 终态工单 = CLOSED / CANCELLED。
 */
public enum WorkOrderStatus implements LabeledEnum {

    PENDING("待派工"),
    ASSIGNED("已派工"),
    IN_PROGRESS("维修中"),
    WAITING_CONFIRM("待确认"),
    CLOSED("已关闭"),
    CANCELLED("已取消");

    private final String label;

    WorkOrderStatus(String label) {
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

    public boolean isActive() {
        return this == PENDING || this == ASSIGNED || this == IN_PROGRESS || this == WAITING_CONFIRM;
    }

    public boolean isTerminal() {
        return this == CLOSED || this == CANCELLED;
    }
}
