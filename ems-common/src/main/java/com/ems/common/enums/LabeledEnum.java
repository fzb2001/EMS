package com.ems.common.enums;

/**
 * 可下发前端的枚举统一契约：code（英文大写）与中文 label。
 */
public interface LabeledEnum {

    String getCode();

    String getLabel();
}
