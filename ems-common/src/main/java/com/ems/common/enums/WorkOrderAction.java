package com.ems.common.enums;

/**
 * 工单流转动作（rp_work_order_log.action 时间线展示）。
 */
public enum WorkOrderAction implements LabeledEnum {

    CREATE("提交报修"),
    ASSIGN("派工"),
    REASSIGN("转派"),
    ACCEPT("接单"),
    COMPLETE("报完成"),
    CONFIRM("确认关闭"),
    REJECT("驳回"),
    CANCEL("取消"),
    SHORTAGE("缺件标记"),
    PRIORITY_CHANGE("调整优先级"),
    SUPPLEMENT_MERGE("补充报修并入");

    private final String label;

    WorkOrderAction(String label) {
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
