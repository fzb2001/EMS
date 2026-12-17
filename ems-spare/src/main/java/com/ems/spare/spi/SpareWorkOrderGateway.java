package com.ems.spare.spi;

import com.ems.common.security.UserContext;

import java.util.Collection;
import java.util.Map;

/**
 * 备件模块访问工单的防腐层：领用前校验工单状态与归属，并为领用记录补齐工单号/设备名。
 * 由 ems-repair 实现。
 */
public interface SpareWorkOrderGateway {

    /** 校验工单存在、处于 IN_PROGRESS/WAITING_CONFIRM 且归属当前技术员；不满足抛 404/400/403 */
    WorkOrderUsageInfo requireUsableForUsage(Long workOrderId, UserContext user);

    /** 批量查询工单摘要（缺失的 ID 不出现在结果中） */
    Map<Long, WorkOrderUsageInfo> lookup(Collection<Long> workOrderIds);
}
