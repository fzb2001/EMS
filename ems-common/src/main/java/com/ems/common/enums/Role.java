package com.ems.common.enums;

/**
 * 用户角色：固定角色，不可自定义。
 * 生产主管为独立角色（{@link #PRODUCTION_SUPERVISOR}），不再通过 isSupervisor 组合标记表达。
 */
public enum Role implements LabeledEnum {

    ADMIN("系统管理员"),
    EQUIP_MANAGER("设备主管"),
    TECHNICIAN("维修人员"),
    OPERATOR("生产操作员"),
    PRODUCTION_SUPERVISOR("生产主管");

    private final String label;

    Role(String label) {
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
