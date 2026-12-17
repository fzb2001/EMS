package com.ems.repair.service;

import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.system.spi.UserActiveWorkOrderChecker;
import org.springframework.stereotype.Component;

/**
 * 用户模块 SPI 实现：用户存在指派给本人或由本人报修的活动工单时禁止删除。
 */
@Component
public class RepairUserActiveWorkOrderChecker implements UserActiveWorkOrderChecker {

    private final RpWorkOrderMapper workOrderMapper;

    public RepairUserActiveWorkOrderChecker(RpWorkOrderMapper workOrderMapper) {
        this.workOrderMapper = workOrderMapper;
    }

    @Override
    public boolean hasActiveWorkOrder(Long userId) {
        return userId != null && workOrderMapper.countActiveByUser(userId) > 0;
    }
}
