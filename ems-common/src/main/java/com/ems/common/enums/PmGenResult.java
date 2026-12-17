package com.ems.common.enums;

/**
 * PM 生成记录结果（pm_generation_log.result）：GENERATED 生成成功；
 * 三类跳过对应《开发文档》6.12.2 / 6.12.3 / 6.12.4。
 */
public enum PmGenResult implements LabeledEnum {

    GENERATED("已生成"),
    SKIPPED_UNFINISHED("上期未完成顺延"),
    SKIPPED_OCCUPIED("设备被占用顺延"),
    SKIPPED_DEVICE_UNAVAILABLE("设备不可用挂起");

    private final String label;

    PmGenResult(String label) {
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
