package com.ems.pm.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.PmPlanStatus;
import com.ems.common.enums.Role;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.pm.entity.PmPlan;
import com.ems.pm.mapper.PmPlanMapper;
import com.ems.pm.vo.PmOverdueSummaryResult;
import com.ems.repair.service.NotifyService;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T61 PM 逾期汇总（每日 09:00）：汇总逾期且启用的计划，向全体设备管理员发送一条汇总站内信；
 * 无逾期计划时不发送。
 */
@Service
public class PmOverdueSummaryService {

    private static final Logger log = LoggerFactory.getLogger(PmOverdueSummaryService.class);
    private static final int CONTENT_MAX_LENGTH = 500;

    private final PmPlanMapper planMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final SysUserMapper userMapper;
    private final NotifyService notifyService;

    public PmOverdueSummaryService(PmPlanMapper planMapper, EqEquipmentMapper equipmentMapper,
                                   SysUserMapper userMapper, NotifyService notifyService) {
        this.planMapper = planMapper;
        this.equipmentMapper = equipmentMapper;
        this.userMapper = userMapper;
        this.notifyService = notifyService;
    }

    public PmOverdueSummaryResult summarizeOverdue() {
        List<PmPlan> overduePlans = planMapper.selectList(new LambdaQueryWrapper<PmPlan>()
                .eq(PmPlan::getOverdue, 1)
                .eq(PmPlan::getStatus, PmPlanStatus.ACTIVE.name())
                .orderByAsc(PmPlan::getId));
        if (overduePlans.isEmpty()) {
            log.info("PM 逾期汇总：当前无逾期计划");
            return new PmOverdueSummaryResult(0, 0);
        }
        List<SysUser> receivers = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, Role.EQUIP_MANAGER.name())
                .eq(SysUser::getStatus, 1));
        if (receivers.isEmpty()) {
            log.warn("PM 逾期汇总：逾期计划 {} 个，但无启用的设备管理员可通知", overduePlans.size());
            return new PmOverdueSummaryResult(overduePlans.size(), 0);
        }
        Map<Long, EqEquipment> equipments = equipmentMapper.selectBatchIds(
                        overduePlans.stream().map(PmPlan::getEquipmentId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(EqEquipment::getId, Function.identity(), (a, b) -> a));
        String detail = overduePlans.stream().map(plan -> {
            EqEquipment equipment = equipments.get(plan.getEquipmentId());
            return (equipment == null ? "设备" : equipment.getName()) + "（" + plan.getName()
                    + "，下次到期日 " + plan.getNextDueDate() + "）";
        }).collect(Collectors.joining("、"));
        String content = "以下 " + overduePlans.size() + " 个 PM 计划已逾期，请尽快处理：" + detail;
        if (content.length() > CONTENT_MAX_LENGTH) {
            content = content.substring(0, CONTENT_MAX_LENGTH - 1) + "…";
        }
        notifyService.sendAfterCommit(receivers.stream().map(SysUser::getId).toList(),
                MessageType.PM_OVERDUE, "PM 计划逾期提醒", content, "PM_PLAN", null);
        log.info("PM 逾期汇总：逾期计划 {} 个，已通知 {} 名设备管理员", overduePlans.size(), receivers.size());
        return new PmOverdueSummaryResult(overduePlans.size(), receivers.size());
    }
}
