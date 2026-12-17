package com.ems.system.spi;

/**
 * 用户删除/停用保护扩展点：由 ems-repair（M2）实现为查询是否存在指派给该用户或由该用户报修的活动工单。
 * 未提供实现时视为无活动工单。
 */
public interface UserActiveWorkOrderChecker {

    boolean hasActiveWorkOrder(Long userId);
}
