package com.ems.common.enums;

/**
 * 补充报修状态：待同意 → 已并入/已拒绝/已撤回/已失效（后四者为终态）。
 */
public enum SupplementStatus implements LabeledEnum {

    PENDING_APPROVAL("待同意"),
    MERGED("已并入"),
    REJECTED("已拒绝"),
    WITHDRAWN("已撤回"),
    INVALID("已失效");

    private final String label;

    SupplementStatus(String label) {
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
