package com.ems.job;

import com.ems.pm.service.PmScanService;
import com.ems.pm.vo.PmScanSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * T61 定时任务：PM 到期扫描（每日 00:05；单实例运行，无分布式锁）。
 */
@Component
@ConditionalOnProperty(prefix = "ems.jobs", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PmDueScanJob {

    private static final Logger log = LoggerFactory.getLogger(PmDueScanJob.class);

    private final PmScanService pmScanService;

    public PmDueScanJob(PmScanService pmScanService) {
        this.pmScanService = pmScanService;
    }

    @Scheduled(cron = "${ems.jobs.cron.pm-due-scan:0 5 0 * * *}")
    public void run() {
        PmScanSummary summary = pmScanService.scanDuePlans();
        if (summary.generated() > 0 || summary.skipped() > 0) {
            log.info("PM 到期扫描任务完成：生成 {}，跳过 {}，挂起 {}",
                    summary.generated(), summary.skipped(), summary.suspended());
        }
    }
}
