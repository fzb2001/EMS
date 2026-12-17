package com.ems.job;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.web.Result;
import com.ems.pm.service.PmOverdueSummaryService;
import com.ems.pm.service.PmScanService;
import com.ems.pm.vo.PmOverdueSummaryResult;
import com.ems.pm.vo.PmScanSummary;
import com.ems.repair.service.EquipmentConsistencyService;
import com.ems.repair.service.ShortageSummaryService;
import com.ems.repair.service.SupplementTimeoutScanner;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 定时任务手动触发入口（仅 ADMIN）：用于运维排查与验收（如 AC-16 手工构造脏数据后触发巡检）。
 */
@RestController
@RequestMapping("/api/admin/jobs")
@RequireRole(Role.ADMIN)
public class JobAdminController {

    private final SupplementTimeoutScanner supplementTimeoutScanner;
    private final EquipmentConsistencyService equipmentConsistencyService;
    private final ShortageSummaryService shortageSummaryService;
    private final PmScanService pmScanService;
    private final PmOverdueSummaryService pmOverdueSummaryService;

    public JobAdminController(SupplementTimeoutScanner supplementTimeoutScanner,
                              EquipmentConsistencyService equipmentConsistencyService,
                              ShortageSummaryService shortageSummaryService,
                              PmScanService pmScanService,
                              PmOverdueSummaryService pmOverdueSummaryService) {
        this.supplementTimeoutScanner = supplementTimeoutScanner;
        this.equipmentConsistencyService = equipmentConsistencyService;
        this.shortageSummaryService = shortageSummaryService;
        this.pmScanService = pmScanService;
        this.pmOverdueSummaryService = pmOverdueSummaryService;
    }

    @PostMapping("/supplement-timeout/run")
    public Result<Integer> runSupplementTimeout() {
        return Result.success(supplementTimeoutScanner.scanTimeout());
    }

    @PostMapping("/lock-consistency/run")
    public Result<EquipmentConsistencyService.ConsistencyResult> runLockConsistency() {
        return Result.success(equipmentConsistencyService.checkAndRepair());
    }

    @PostMapping("/shortage-summary/run")
    public Result<ShortageSummaryService.ShortageSummaryResult> runShortageSummary() {
        return Result.success(shortageSummaryService.summarizeYesterday());
    }

    @PostMapping("/pm-due-scan/run")
    public Result<PmScanSummary> runPmDueScan() {
        return Result.success(pmScanService.scanDuePlans());
    }

    @PostMapping("/pm-overdue-summary/run")
    public Result<PmOverdueSummaryResult> runPmOverdueSummary() {
        return Result.success(pmOverdueSummaryService.summarizeOverdue());
    }
}
