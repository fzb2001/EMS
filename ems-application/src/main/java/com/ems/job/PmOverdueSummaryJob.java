package com.ems.job;

import com.ems.pm.service.PmOverdueSummaryService;
import com.ems.pm.vo.PmOverdueSummaryResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * T61 定时任务：PM 逾期汇总（每日 09:00；单实例运行，无分布式锁）。
 */
@Component
@ConditionalOnProperty(prefix = "ems.jobs", name = "enabled", havingValue = "true", matchIfMissing = true)
public class PmOverdueSummaryJob {

    private static final Logger log = LoggerFactory.getLogger(PmOverdueSummaryJob.class);

    private final PmOverdueSummaryService overdueSummaryService;

    public PmOverdueSummaryJob(PmOverdueSummaryService overdueSummaryService) {
        this.overdueSummaryService = overdueSummaryService;
    }

    @Scheduled(cron = "${ems.jobs.cron.pm-overdue-summary:0 0 9 * * *}")
    public void run() {
        PmOverdueSummaryResult result = overdueSummaryService.summarizeOverdue();
        if (result.overdueCount() > 0) {
            log.info("PM 逾期汇总任务完成：逾期计划 {} 个，通知 {} 人",
                    result.overdueCount(), result.notifiedReceivers());
        }
    }
}
