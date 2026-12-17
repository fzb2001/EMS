package com.ems.repair.spi;

/**
 * PM 工单终态回调扩展点：由 ems-pm 实现（V1.1），repair 模块不反向依赖 PM 模块。
 * PM 工单关闭或取消后清除对应计划的逾期标记（6.12.2 / 6.12.6）。
 */
public interface PmOrderCallback {

    void onPmOrderFinished(Long pmPlanId);
}
