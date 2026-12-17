package com.ems.common.enums;

/**
 * 用户角色：固定角色不可自定义；生产主管 = OPERATOR + isSupervisor=true。
 */
public enum Role implements LabeledEnum {

    ADMIN("系统管理员"),
    EQUIP_MANAGER("设备管理员"),
    TECHNICIAN("维修技术人员"),
    OPERATOR("生产人员");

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

    public boolean isSupervisorRole() {
        return this == OPERATOR;
    }
}
