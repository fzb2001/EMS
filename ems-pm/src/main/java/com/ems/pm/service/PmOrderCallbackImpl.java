package com.ems.pm.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.pm.entity.PmPlan;
import com.ems.pm.mapper.PmPlanMapper;
import com.ems.repair.spi.PmOrderCallback;
import org.springframework.stereotype.Component;

/**
 * T62 PM 工单终态回调实现：关闭或取消后清除计划逾期标记（到期日不回退，6.12.6）。
 */
@Component
public class PmOrderCallbackImpl implements PmOrderCallback {

    private final PmPlanMapper planMapper;

    public PmOrderCallbackImpl(PmPlanMapper planMapper) {
        this.planMapper = planMapper;
    }

    @Override
    public void onPmOrderFinished(Long pmPlanId) {
        planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getId, pmPlanId)
                .set(PmPlan::getOverdue, 0)
                .set(PmPlan::getOverdueSince, null));
    }
}
