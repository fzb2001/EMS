package com.ems.job;

import com.ems.repair.service.SupplementTimeoutScanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * T52 定时任务：补充报修超时扫描（每 30 分钟，单实例运行，无分布式锁）。
 */
@Component
@ConditionalOnProperty(prefix = "ems.jobs", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SupplementTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(SupplementTimeoutJob.class);

    private final SupplementTimeoutScanner scanner;

    public SupplementTimeoutJob(SupplementTimeoutScanner scanner) {
        this.scanner = scanner;
    }

    @Scheduled(cron = "${ems.jobs.cron.supplement-timeout:0 */30 * * * *}")
    public void run() {
        int notified = scanner.scanTimeout();
        if (notified > 0) {
            log.info("补充报修超时扫描任务完成：新通知 {} 条", notified);
        }
    }
}
