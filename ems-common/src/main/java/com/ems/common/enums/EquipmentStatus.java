package com.ems.common.enums;

/**
 * 设备状态：仅由业务事件驱动（报修/关闭/取消/停用/报废/恢复），管理端只允许受限目标值。
 */
public enum EquipmentStatus implements LabeledEnum {

    RUNNING("运行中"),
    MAINTENANCE("维修中"),
    STOPPED("停用"),
    SCRAPPED("报废");

    private final String label;

    EquipmentStatus(String label) {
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
