package com.ems.pm.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.common.enums.EquipmentStatus;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.OrderType;
import com.ems.common.enums.PmGenResult;
import com.ems.common.enums.PmPlanStatus;
import com.ems.common.enums.Priority;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.util.NoGenerator;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.pm.entity.PmGenerationLog;
import com.ems.pm.entity.PmPlan;
import com.ems.pm.mapper.PmGenerationLogMapper;
import com.ems.pm.mapper.PmPlanMapper;
import com.ems.pm.vo.PmGenerateVO;
import com.ems.repair.entity.RpEquipmentLock;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpEquipmentLockMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.service.DispatchService;
import com.ems.repair.service.NotifyService;
import com.ems.repair.service.WorkOrderLogService;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * T61/T62 PM 到期生成：按《开发文档》6.12 规则处理单条计划（每个计划独立事务）。
 * 幂等键 (plan_id, due_date) + last_generated_date 双重校验；生成工单与回写 next_due_date 同一事务。
 */
@Service
public class PmGenerationService {

    private static final Logger log = LoggerFactory.getLogger(PmGenerationService.class);
    private static final String REF_PM_PLAN = "PM_PLAN";
    private static final int MANUAL_DECISION_SKIP_THRESHOLD = 3;

    private final PmPlanMapper planMapper;
    private final PmGenerationLogMapper logMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final RpWorkOrderMapper workOrderMapper;
    private final RpEquipmentLockMapper lockMapper;
    private final DispatchService dispatchService;
    private final WorkOrderLogService workOrderLogService;
    private final NotifyService notifyService;
    private final NoGenerator noGenerator;
    private final SysUserMapper userMapper;

    public PmGenerationService(PmPlanMapper planMapper, PmGenerationLogMapper logMapper,
                               EqEquipmentMapper equipmentMapper, RpWorkOrderMapper workOrderMapper,
                               RpEquipmentLockMapper lockMapper, DispatchService dispatchService,
                               WorkOrderLogService workOrderLogService, NotifyService notifyService,
                               NoGenerator noGenerator, SysUserMapper userMapper) {
        this.planMapper = planMapper;
        this.logMapper = logMapper;
        this.equipmentMapper = equipmentMapper;
        this.workOrderMapper = workOrderMapper;
        this.lockMapper = lockMapper;
        this.dispatchService = dispatchService;
        this.workOrderLogService = workOrderLogService;
        this.notifyService = notifyService;
        this.noGenerator = noGenerator;
        this.userMapper = userMapper;
    }

    /**
     * 到期扫描处理单条计划（独立事务，单条失败不影响其他计划）。
     * 6.12.2 上一期未完成 / 6.12.3 设备被占用 / 6.12.4 设备不可用 三类跳过 + 正常生成。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public GenerationOutcome processDuePlan(Long planId, LocalDate today, Long operatorId) {
        PmPlan plan = planMapper.selectById(planId);
        if (plan == null || plan.getNextDueDate() == null || plan.getNextDueDate().isAfter(today)) {
            return null;
        }
        LocalDate dueDate = plan.getNextDueDate();
        EqEquipment equipment = equipmentMapper.selectById(plan.getEquipmentId());

        // 6.12.4 设备不可用：自动挂起，不生成工单、next_due_date 不变
        if (equipment == null || isUnavailable(equipment)) {
            if (PmPlanStatus.ACTIVE.name().equals(plan.getStatus())) {
                planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                        .eq(PmPlan::getId, planId)
                        .set(PmPlan::getStatus, PmPlanStatus.SUSPENDED.name()));
            }
            insertSkipLogIfAbsent(plan, dueDate, PmGenResult.SKIPPED_DEVICE_UNAVAILABLE,
                    "设备已停用或报废，计划自动挂起");
            return GenerationOutcome.of(PmGenResult.SKIPPED_DEVICE_UNAVAILABLE, plan);
        }
        // 设备已恢复可用但状态仍为挂起（兜底自动恢复）
        if (PmPlanStatus.SUSPENDED.name().equals(plan.getStatus())) {
            planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                    .eq(PmPlan::getId, planId)
                    .set(PmPlan::getStatus, PmPlanStatus.ACTIVE.name()));
            plan.setStatus(PmPlanStatus.ACTIVE.name());
        }

        // 幂等第二道校验：同一到期日已成功生成过 → 静默跳过（跳过类记录不阻止设备恢复后重新生成）
        PmGenerationLog existingLog = logMapper.selectByPlanAndDue(planId, dueDate);
        boolean alreadyGenerated = existingLog != null && PmGenResult.GENERATED.name().equals(existingLog.getResult());
        if (dueDate.equals(plan.getLastGeneratedDate()) || alreadyGenerated) {
            log.debug("PM 计划 {} 到期日 {} 已生成过，静默跳过", planId, dueDate);
            return null;
        }

        // 6.12.2 上一期未完成：不生成、顺延一个周期、标记逾期
        if (workOrderMapper.countUnfinishedPmOrders(planId) > 0) {
            int newSkip = advancePlan(plan, dueDate, today, true);
            insertLog(plan, dueDate, null, PmGenResult.SKIPPED_UNFINISHED,
                    "存在未关闭的 PM 工单，到期日顺延 " + plan.getCycleDays() + " 天");
            return GenerationOutcome.of(PmGenResult.SKIPPED_UNFINISHED, plan).withSkipCount(newSkip);
        }

        // 6.12.3 设备被占用（故障优先，PM 不抢占设备锁）：不生成、顺延、通知设备管理员
        RpWorkOrder activeOrder = workOrderMapper.selectActiveByEquipment(plan.getEquipmentId());
        if (activeOrder != null) {
            int newSkip = advancePlan(plan, dueDate, today, false);
            insertLog(plan, dueDate, null, PmGenResult.SKIPPED_OCCUPIED,
                    "设备存在活动工单 " + activeOrder.getOrderNo() + "，到期日顺延 " + plan.getCycleDays() + " 天");
            String equipmentName = equipment.getName();
            notifyService.sendToEquipManagersAfterCommit(MessageType.PM_SKIPPED, "PM 工单因设备占用顺延",
                    "设备 " + equipmentName + " 预防性维护到期但设备在修，已顺延（计划：" + plan.getName() + "）",
                    REF_PM_PLAN, plan.getId());
            if (newSkip > MANUAL_DECISION_SKIP_THRESHOLD) {
                notifyService.sendToEquipManagersAfterCommit(MessageType.PM_SKIPPED, "PM 计划连续顺延需人工决策",
                        "设备 " + equipmentName + " 预防性维护计划「" + plan.getName() + "」已连续顺延 " + newSkip
                                + " 个周期，请人工决策（需先关闭或取消占用工单）",
                        REF_PM_PLAN, plan.getId());
            }
            return GenerationOutcome.of(PmGenResult.SKIPPED_OCCUPIED, plan).withSkipCount(newSkip);
        }

        return generate(plan, equipment, dueDate, operatorId, "到期自动生成");
    }

    /** T62 手动触发生成（6.12.5）：前置条件校验通过后生成，next_due_date 仍按周期顺延 */
    @Transactional
    public PmGenerateVO manualGenerate(Long planId, UserContext user) {
        PmPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw BizException.notFound("PM 计划不存在");
        }
        if (!PmPlanStatus.ACTIVE.name().equals(plan.getStatus())) {
            throw BizException.badRequest("仅启用状态的计划可手动生成");
        }
        EqEquipment equipment = equipmentMapper.selectById(plan.getEquipmentId());
        if (equipment == null || isUnavailable(equipment)) {
            throw BizException.badRequest("设备已停用/报废，无法生成 PM 工单");
        }
        if (workOrderMapper.countUnfinishedPmOrders(planId) > 0) {
            throw BizException.badRequest("该计划存在未关闭的 PM 工单，无法手动生成");
        }
        if (workOrderMapper.selectActiveByEquipment(equipment.getId()) != null) {
            throw BizException.badRequest("该设备存在活动工单，无法生成 PM 工单");
        }
        LocalDate dueDate = plan.getNextDueDate();
        if (dueDate == null) {
            throw BizException.badRequest("请先设置下次到期日");
        }
        PmGenerationLog existingLog = logMapper.selectByPlanAndDue(planId, dueDate);
        boolean alreadyGenerated = existingLog != null && PmGenResult.GENERATED.name().equals(existingLog.getResult());
        if (dueDate.equals(plan.getLastGeneratedDate()) || alreadyGenerated) {
            throw BizException.badRequest("该到期日已生成过 PM 工单，请调整下次到期日");
        }
        GenerationOutcome outcome = generate(plan, equipment, dueDate, user.getUserId(), "手动触发生成");
        WorkOrderStatus status = WorkOrderStatus.valueOf(outcome.status());
        return new PmGenerateVO(outcome.workOrderId(), outcome.orderNo(), outcome.status(), status.getLabel(),
                outcome.assigneeId(), outcome.assigneeName(), outcome.nextDueDate());
    }

    /** 生成 PM 工单 + 设备锁 + 自动派工 + 回写计划 + 生成记录（同一事务） */
    private GenerationOutcome generate(PmPlan plan, EqEquipment equipment, LocalDate dueDate, Long operatorId,
                                       String remark) {
        LocalDateTime now = LocalDateTime.now();
        RpWorkOrder order = new RpWorkOrder();
        order.setOrderType(OrderType.PM.name());
        order.setPmPlanId(plan.getId());
        order.setEquipmentId(plan.getEquipmentId());
        order.setDeptId(equipment.getDeptId());
        order.setStatus(WorkOrderStatus.PENDING.name());
        order.setPriority(Priority.NORMAL.name());
        order.setVersion(0);
        order.setRejectCount(0);
        order.setShortageFlag(0);
        order.setCreatedAt(now);
        noGenerator.nextDaily("PM", now.toLocalDate(), workOrderMapper::selectMaxNoByPattern, candidate -> {
            order.setOrderNo(candidate);
            workOrderMapper.insert(order);
            return order;
        });
        workOrderLogService.write(order.getId(), WorkOrderAction.CREATE, null, WorkOrderStatus.PENDING,
                operatorId, remark);

        RpEquipmentLock lock = new RpEquipmentLock();
        lock.setEquipmentId(equipment.getId());
        lock.setWorkOrderId(order.getId());
        lock.setLockedAt(now);
        lock.setLockedBy(operatorId);
        lockMapper.insert(lock);

        try {
            dispatchService.autoDispatch(order, now);
        } catch (RuntimeException ex) {
            // 自动派工失败不阻断生成：保留 PENDING 工单与设备锁，等待人工调度
            log.error("PM 工单自动派工失败，保留待派工：{}", order.getOrderNo(), ex);
            order.setStatus(WorkOrderStatus.PENDING.name());
            order.setAssigneeId(null);
            order.setAssignedAt(null);
            if (order.getVersion() != null && order.getVersion() > 0) {
                order.setVersion(order.getVersion() - 1);
            }
        }

        LocalDate nextDue = dueDate.plusDays(plan.getCycleDays());
        planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getId, plan.getId())
                .set(PmPlan::getNextDueDate, nextDue)
                .set(PmPlan::getLastGeneratedDate, dueDate)
                .set(PmPlan::getSkipCount, 0)
                .set(PmPlan::getOverdue, 0)
                .set(PmPlan::getOverdueSince, null));

        recordGeneratedLog(plan, dueDate, order.getId(), remark);

        String assigneeName = null;
        if (order.getAssigneeId() != null) {
            SysUser assignee = userMapper.selectById(order.getAssigneeId());
            assigneeName = assignee == null ? null : assignee.getRealName();
        }
        return new GenerationOutcome(PmGenResult.GENERATED, order.getId(), order.getOrderNo(), order.getStatus(),
                order.getAssigneeId(), assigneeName, nextDue, 0);
    }

    /** 顺延一个周期并累计连续顺延次数；markOverdue=true 时标记逾期（6.12.2） */
    private int advancePlan(PmPlan plan, LocalDate dueDate, LocalDate today, boolean markOverdue) {
        int oldSkip = plan.getSkipCount() == null ? 0 : plan.getSkipCount();
        int newSkip = oldSkip + 1;
        LocalDate nextDue = dueDate.plusDays(plan.getCycleDays());
        LambdaUpdateWrapper<PmPlan> update = new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getId, plan.getId())
                .set(PmPlan::getNextDueDate, nextDue)
                .set(PmPlan::getSkipCount, newSkip);
        if (markOverdue) {
            update.set(PmPlan::getOverdue, 1);
            if (plan.getOverdueSince() == null) {
                update.set(PmPlan::getOverdueSince, today);
            }
        }
        planMapper.update(null, update);
        plan.setNextDueDate(nextDue);
        plan.setSkipCount(newSkip);
        return newSkip;
    }

    /**
     * 记录生成成功：若该 (plan_id, due_date) 已有跳过类记录（如设备不可用挂起后恢复），
     * 则升级为 GENERATED，保持幂等唯一键一行一期的语义；否则新增。
     */
    private void recordGeneratedLog(PmPlan plan, LocalDate dueDate, Long workOrderId, String reason) {
        PmGenerationLog existing = logMapper.selectByPlanAndDue(plan.getId(), dueDate);
        if (existing != null) {
            logMapper.update(null, new LambdaUpdateWrapper<PmGenerationLog>()
                    .eq(PmGenerationLog::getId, existing.getId())
                    .set(PmGenerationLog::getWorkOrderId, workOrderId)
                    .set(PmGenerationLog::getResult, PmGenResult.GENERATED.name())
                    .set(PmGenerationLog::getReason, reason)
                    .set(PmGenerationLog::getCreatedAt, LocalDateTime.now()));
            return;
        }
        insertLog(plan, dueDate, workOrderId, PmGenResult.GENERATED, reason);
    }

    private void insertLog(PmPlan plan, LocalDate dueDate, Long workOrderId, PmGenResult result, String reason) {
        PmGenerationLog genLog = new PmGenerationLog();
        genLog.setPlanId(plan.getId());
        genLog.setDueDate(dueDate);
        genLog.setWorkOrderId(workOrderId);
        genLog.setResult(result.name());
        genLog.setReason(reason);
        genLog.setCreatedAt(LocalDateTime.now());
        logMapper.insert(genLog);
    }

    /** 跳过类记录幂等写入：同一 (plan_id, due_date) 已记录则不重复写 */
    private void insertSkipLogIfAbsent(PmPlan plan, LocalDate dueDate, PmGenResult result, String reason) {
        if (logMapper.selectByPlanAndDue(plan.getId(), dueDate) != null) {
            return;
        }
        insertLog(plan, dueDate, null, result, reason);
    }

    private boolean isUnavailable(EqEquipment equipment) {
        return EquipmentStatus.STOPPED.name().equals(equipment.getStatus())
                || EquipmentStatus.SCRAPPED.name().equals(equipment.getStatus());
    }

    /** 单条计划处理结果 */
    public record GenerationOutcome(PmGenResult result, Long workOrderId, String orderNo, String status,
                                    Long assigneeId, String assigneeName, LocalDate nextDueDate, int skipCount) {

        static GenerationOutcome of(PmGenResult result, PmPlan plan) {
            return new GenerationOutcome(result, null, null, null, null, null, plan.getNextDueDate(),
                    plan.getSkipCount() == null ? 0 : plan.getSkipCount());
        }

        GenerationOutcome withSkipCount(int value) {
            return new GenerationOutcome(result, workOrderId, orderNo, status, assigneeId, assigneeName,
                    nextDueDate, value);
        }
    }
}
