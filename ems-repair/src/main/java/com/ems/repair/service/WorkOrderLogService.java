package com.ems.repair.service;

import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.repair.entity.RpWorkOrderLog;
import com.ems.repair.mapper.RpWorkOrderLogMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 工单流转日志（rp_work_order_log）：只追加，不修改不删除。
 */
@Service
public class WorkOrderLogService {

    public static final long SYSTEM_USER_ID = 0L;

    private final RpWorkOrderLogMapper logMapper;

    public WorkOrderLogService(RpWorkOrderLogMapper logMapper) {
        this.logMapper = logMapper;
    }

    public void write(Long workOrderId, WorkOrderAction action, WorkOrderStatus from, WorkOrderStatus to,
                      Long operatorId, String remark) {
        RpWorkOrderLog log = new RpWorkOrderLog();
        log.setWorkOrderId(workOrderId);
        log.setAction(action.name());
        log.setFromStatus(from == null ? null : from.name());
        log.setToStatus(to == null ? null : to.name());
        log.setOperatorId(operatorId == null ? SYSTEM_USER_ID : operatorId);
        log.setRemark(remark == null || remark.isBlank() ? null : remark.trim());
        log.setCreatedAt(LocalDateTime.now());
        logMapper.insert(log);
    }
}
