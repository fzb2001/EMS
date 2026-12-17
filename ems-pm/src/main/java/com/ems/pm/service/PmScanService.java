package com.ems.pm.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.enums.PmGenResult;
import com.ems.common.enums.PmPlanStatus;
import com.ems.pm.entity.PmPlan;
import com.ems.pm.mapper.PmPlanMapper;
import com.ems.pm.vo.PmScanSummary;
import com.ems.repair.service.WorkOrderLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * T61 PM 到期扫描：逐条计划独立事务处理（单条失败不影响其他计划），
 * 唯一索引冲突时静默跳过（6.12.1 重复生成防护）。
 */
@Service
public class PmScanService {

    private static final Logger log = LoggerFactory.getLogger(PmScanService.class);

    private final PmPlanMapper planMapper;
    private final PmGenerationService generationService;

    public PmScanService(PmPlanMapper planMapper, PmGenerationService generationService) {
        this.planMapper = planMapper;
        this.generationService = generationService;
    }

    public PmScanSummary scanDuePlans() {
        LocalDate today = LocalDate.now();
        List<PmPlan> duePlans = planMapper.selectList(new LambdaQueryWrapper<PmPlan>()
                .in(PmPlan::getStatus, PmPlanStatus.ACTIVE.name(), PmPlanStatus.SUSPENDED.name())
                .le(PmPlan::getNextDueDate, today)
                .orderByAsc(PmPlan::getId));
        int generated = 0;
        int skipped = 0;
        int suspended = 0;
        for (PmPlan plan : duePlans) {
            try {
                PmGenerationService.GenerationOutcome outcome = generationService.processDuePlan(
                        plan.getId(), today, WorkOrderLogService.SYSTEM_USER_ID);
                if (outcome == null || outcome.result() == null) {
                    continue;
                }
                if (outcome.result() == PmGenResult.GENERATED) {
                    generated++;
                } else {
                    skipped++;
                    if (outcome.result() == PmGenResult.SKIPPED_DEVICE_UNAVAILABLE) {
                        suspended++;
                    }
                }
            } catch (DuplicateKeyException ex) {
                // 幂等：并发/重跑命中 (plan_id, due_date) 唯一索引，静默跳过不报错
                log.debug("PM 计划 {} 幂等跳过：{}", plan.getId(), ex.getMessage());
            } catch (RuntimeException ex) {
                log.error("PM 计划 {} 到期处理失败（不影响其他计划）", plan.getId(), ex);
            }
        }
        if (generated > 0 || skipped > 0) {
            log.info("PM 到期扫描完成：生成 {} 张工单，跳过 {} 条，挂起 {} 条", generated, skipped, suspended);
        }
        return new PmScanSummary(generated, skipped, suspended);
    }
}
