package com.ems.common.enums;

/**
 * 站内信类型（对应开发文档 6.10 的 13 类通知）。
 */
public enum MessageType implements LabeledEnum {

    ORDER_DISPATCHED("工单已派工"),
    ORDER_PENDING_DISPATCH("工单待人工调度"),
    ORDER_REASSIGNED("工单已转派"),
    ORDER_WAIT_CONFIRM("工单待确认"),
    ORDER_REJECTED("工单被驳回"),
    ORDER_CLOSED("工单已关闭"),
    SUPPLEMENT_SUBMITTED("补充报修待确认"),
    SUPPLEMENT_MERGED("补充报修已并入"),
    SUPPLEMENT_REJECTED("补充报修被拒绝"),
    SUPPLEMENT_TIMEOUT("补充报修超时未处理"),
    PM_ORDER_DISPATCHED("PM 工单已派工"),
    PM_SKIPPED("PM 因占用顺延"),
    PM_OVERDUE("PM 计划逾期"),
    SHORTAGE_MARKED("缺件标记");

    private final String label;

    MessageType(String label) {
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
