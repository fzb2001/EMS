package com.ems.job;

import com.ems.repair.service.EquipmentConsistencyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * T53 定时任务：设备锁一致性巡检（每日 00:10；单实例运行，无分布式锁）。
 */
@Component
@ConditionalOnProperty(prefix = "ems.jobs", name = "enabled", havingValue = "true", matchIfMissing = true)
public class EquipmentLockConsistencyJob {

    private static final Logger log = LoggerFactory.getLogger(EquipmentLockConsistencyJob.class);

    private final EquipmentConsistencyService consistencyService;

    public EquipmentLockConsistencyJob(EquipmentConsistencyService consistencyService) {
        this.consistencyService = consistencyService;
    }

    @Scheduled(cron = "${ems.jobs.cron.lock-consistency:0 10 0 * * *}")
    public void run() {
        EquipmentConsistencyService.ConsistencyResult result = consistencyService.checkAndRepair();
        log.info("设备锁一致性巡检任务完成：删锁 {}，补锁 {}，重算设备状态 {}",
                result.terminalLocksRemoved(), result.locksAdded(), result.statusesRepaired());
    }
}
