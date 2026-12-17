package com.ems.job;

import com.ems.repair.service.ShortageSummaryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * T54 定时任务：昨日缺件工单汇总（每日 09:00；单实例运行，无分布式锁）。
 */
@Component
@ConditionalOnProperty(prefix = "ems.jobs", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ShortageSummaryJob {

    private static final Logger log = LoggerFactory.getLogger(ShortageSummaryJob.class);

    private final ShortageSummaryService shortageSummaryService;

    public ShortageSummaryJob(ShortageSummaryService shortageSummaryService) {
        this.shortageSummaryService = shortageSummaryService;
    }

    @Scheduled(cron = "${ems.jobs.cron.shortage-summary:0 0 9 * * *}")
    public void run() {
        ShortageSummaryService.ShortageSummaryResult result = shortageSummaryService.summarizeYesterday();
        if (result.orderCount() > 0) {
            log.info("缺件汇总任务完成：昨日缺件工单 {} 张，通知 {} 人", result.orderCount(), result.notifiedReceivers());
        }
    }
}
