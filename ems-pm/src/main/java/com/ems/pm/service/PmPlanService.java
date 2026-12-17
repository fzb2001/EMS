package com.ems.pm.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.EquipmentStatus;
import com.ems.common.enums.PmGenResult;
import com.ems.common.enums.PmPlanStatus;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.pm.dto.PmPlanRequest;
import com.ems.pm.entity.PmGenerationLog;
import com.ems.pm.entity.PmPlan;
import com.ems.pm.mapper.PmGenerationLogMapper;
import com.ems.pm.mapper.PmPlanMapper;
import com.ems.pm.vo.PmGenerationLogVO;
import com.ems.pm.vo.PmPlanVO;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T60 PM 计划管理：分页查询、新增、修改（改设备拒绝 / 改周期重算到期日）、启停、软删除、生成记录查询。
 * 状态迁移遵循《开发文档》6.12.4 / 6.12.5：ACTIVE ⇄ DISABLED 人工操作；ACTIVE ⇄ SUSPENDED 由设备不可用自动触发。
 */
@Service
public class PmPlanService {

    private final PmPlanMapper planMapper;
    private final PmGenerationLogMapper logMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final SysUserMapper userMapper;
    private final RpWorkOrderMapper workOrderMapper;

    public PmPlanService(PmPlanMapper planMapper, PmGenerationLogMapper logMapper,
                         EqEquipmentMapper equipmentMapper, SysUserMapper userMapper,
                         RpWorkOrderMapper workOrderMapper) {
        this.planMapper = planMapper;
        this.logMapper = logMapper;
        this.equipmentMapper = equipmentMapper;
        this.userMapper = userMapper;
        this.workOrderMapper = workOrderMapper;
    }

    public PageResult<PmPlanVO> page(int pageNum, int pageSize, String keyword, String status, Long equipmentId) {
        int safePageNum = Math.max(pageNum, 1);
        int safePageSize = pageSize <= 0 ? 10 : Math.min(pageSize, 100);
        LambdaQueryWrapper<PmPlan> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            List<Long> eqIds = equipmentMapper.selectList(new LambdaQueryWrapper<EqEquipment>()
                            .and(w -> w.like(EqEquipment::getCode, kw).or().like(EqEquipment::getName, kw)))
                    .stream().map(EqEquipment::getId).toList();
            wrapper.and(w -> {
                w.like(PmPlan::getName, kw);
                if (!eqIds.isEmpty()) {
                    w.or().in(PmPlan::getEquipmentId, eqIds);
                }
            });
        }
        if (StringUtils.hasText(status)) {
            PmPlanStatus planStatus = parseStatus(status);
            wrapper.eq(PmPlan::getStatus, planStatus.name());
        }
        if (equipmentId != null) {
            wrapper.eq(PmPlan::getEquipmentId, equipmentId);
        }
        wrapper.orderByAsc(PmPlan::getNextDueDate).orderByAsc(PmPlan::getId);
        Page<PmPlan> page = planMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return PageResult.of(toVOList(page.getRecords()), page.getTotal(), safePageNum, safePageSize);
    }

    @Transactional
    public PmPlanVO create(PmPlanRequest request) {
        EqEquipment equipment = requireEquipment(request.equipmentId());
        validateOwner(request.ownerId());
        LocalDateTime now = LocalDateTime.now();
        PmPlan plan = new PmPlan();
        plan.setEquipmentId(equipment.getId());
        plan.setName(request.name().trim());
        plan.setMaintainItems(request.maintainItems().trim());
        plan.setCycleDays(request.cycleDays());
        plan.setNextDueDate(request.nextDueDate());
        plan.setOwnerId(request.ownerId());
        plan.setStatus(initialStatus(equipment));
        plan.setOverdue(0);
        plan.setSkipCount(0);
        plan.setDeleted(0);
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);
        planMapper.insert(plan);
        return toVOList(List.of(plan)).get(0);
    }

    @Transactional
    public PmPlanVO update(Long id, PmPlanRequest request) {
        PmPlan existing = requirePlan(id);
        if (request.equipmentId() != null && !Objects.equals(existing.getEquipmentId(), request.equipmentId())) {
            throw BizException.badRequest("不允许修改关联设备，请停用原计划后新建计划");
        }
        validateOwner(request.ownerId());
        LocalDate newDueDate = resolveNextDueDate(existing, request);
        planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getId, id)
                .set(PmPlan::getName, request.name().trim())
                .set(PmPlan::getMaintainItems, request.maintainItems().trim())
                .set(PmPlan::getCycleDays, request.cycleDays())
                .set(PmPlan::getNextDueDate, newDueDate)
                .set(PmPlan::getOwnerId, request.ownerId())
                // 计划被修改时重置连续顺延次数（《02 数据库设计》3.16）
                .set(PmPlan::getSkipCount, 0));
        return toVOList(List.of(requirePlan(id))).get(0);
    }

    @Transactional
    public PmPlanVO changeStatus(Long id, String statusRaw) {
        PmPlan existing = requirePlan(id);
        PmPlanStatus target = parseStatus(statusRaw);
        if (target == PmPlanStatus.SUSPENDED) {
            throw BizException.badRequest("仅支持启用或停用计划，挂起由设备不可用自动触发");
        }
        String newStatus = target.name();
        if (target == PmPlanStatus.ACTIVE) {
            EqEquipment equipment = equipmentMapper.selectById(existing.getEquipmentId());
            if (equipment == null || isUnavailable(equipment)) {
                newStatus = PmPlanStatus.SUSPENDED.name();
            }
        }
        planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getId, id)
                .set(PmPlan::getStatus, newStatus)
                .set(PmPlan::getSkipCount, 0));
        return toVOList(List.of(requirePlan(id))).get(0);
    }

    @Transactional
    public void delete(Long id) {
        requirePlan(id);
        planMapper.deleteById(id);
    }

    /** 设备不可用时挂起计划（6.12.4）：仅 ACTIVE → SUSPENDED，不累计逾期、next_due_date 不变 */
    @Transactional
    public int suspendByEquipment(Long equipmentId) {
        return planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getEquipmentId, equipmentId)
                .eq(PmPlan::getStatus, PmPlanStatus.ACTIVE.name())
                .set(PmPlan::getStatus, PmPlanStatus.SUSPENDED.name()));
    }

    /** 设备恢复可用时自动恢复计划（6.12.4）：SUSPENDED → ACTIVE，next_due_date 不变 */
    @Transactional
    public int resumeByEquipment(Long equipmentId) {
        return planMapper.update(null, new LambdaUpdateWrapper<PmPlan>()
                .eq(PmPlan::getEquipmentId, equipmentId)
                .eq(PmPlan::getStatus, PmPlanStatus.SUSPENDED.name())
                .set(PmPlan::getStatus, PmPlanStatus.ACTIVE.name()));
    }

    public PageResult<PmGenerationLogVO> pageLogs(int pageNum, int pageSize, Long planId, String result,
                                                  String keyword) {
        int safePageNum = Math.max(pageNum, 1);
        int safePageSize = pageSize <= 0 ? 10 : Math.min(pageSize, 100);
        LambdaQueryWrapper<PmGenerationLog> wrapper = new LambdaQueryWrapper<>();
        if (planId != null) {
            wrapper.eq(PmGenerationLog::getPlanId, planId);
        }
        if (StringUtils.hasText(result)) {
            try {
                wrapper.eq(PmGenerationLog::getResult, PmGenResult.valueOf(result.trim().toUpperCase()).name());
            } catch (IllegalArgumentException ex) {
                throw BizException.badRequest("不支持的生成结果类型");
            }
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            List<Long> eqIds = equipmentMapper.selectList(new LambdaQueryWrapper<EqEquipment>()
                            .and(w -> w.like(EqEquipment::getCode, kw).or().like(EqEquipment::getName, kw)))
                    .stream().map(EqEquipment::getId).toList();
            List<Long> planIds = planMapper.selectList(new LambdaQueryWrapper<PmPlan>()
                            .like(PmPlan::getName, kw)
                            .or(!eqIds.isEmpty(), w -> w.in(PmPlan::getEquipmentId, eqIds)))
                    .stream().map(PmPlan::getId).toList();
            if (planIds.isEmpty()) {
                return PageResult.empty(safePageNum, safePageSize);
            }
            wrapper.in(PmGenerationLog::getPlanId, planIds);
        }
        wrapper.orderByDesc(PmGenerationLog::getDueDate).orderByDesc(PmGenerationLog::getId);
        Page<PmGenerationLog> page = logMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return PageResult.of(toLogVOList(page.getRecords()), page.getTotal(), safePageNum, safePageSize);
    }

    public List<PmGenerationLogVO> recentLogs(Long planId, int limit) {
        LambdaQueryWrapper<PmGenerationLog> wrapper = new LambdaQueryWrapper<PmGenerationLog>()
                .eq(PmGenerationLog::getPlanId, planId)
                .orderByDesc(PmGenerationLog::getId)
                .last("LIMIT " + Math.max(1, Math.min(limit, 100)));
        return toLogVOList(logMapper.selectList(wrapper));
    }

    public PmPlan requirePlan(Long id) {
        PmPlan plan = planMapper.selectById(id);
        if (plan == null) {
            throw BizException.notFound("PM 计划不存在");
        }
        return plan;
    }

    // ------------------------------------------------------------------

    private LocalDate resolveNextDueDate(PmPlan existing, PmPlanRequest request) {
        if (request.nextDueDate() != null && !request.nextDueDate().equals(existing.getNextDueDate())) {
            return request.nextDueDate();
        }
        boolean cycleChanged = !Objects.equals(existing.getCycleDays(), request.cycleDays());
        if (cycleChanged && existing.getLastGeneratedDate() != null) {
            return existing.getLastGeneratedDate().plusDays(request.cycleDays());
        }
        return existing.getNextDueDate();
    }

    private String initialStatus(EqEquipment equipment) {
        return isUnavailable(equipment) ? PmPlanStatus.SUSPENDED.name() : PmPlanStatus.ACTIVE.name();
    }

    private boolean isUnavailable(EqEquipment equipment) {
        String status = equipment.getStatus();
        return EquipmentStatus.STOPPED.name().equals(status) || EquipmentStatus.SCRAPPED.name().equals(status);
    }

    private PmPlanStatus parseStatus(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw BizException.badRequest("请选择计划状态");
        }
        try {
            return PmPlanStatus.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("不支持的计划状态");
        }
    }

    private EqEquipment requireEquipment(Long equipmentId) {
        EqEquipment equipment = equipmentMapper.selectById(equipmentId);
        if (equipment == null) {
            throw BizException.badRequest("设备不存在");
        }
        return equipment;
    }

    private void validateOwner(Long ownerId) {
        if (ownerId == null) {
            return;
        }
        SysUser owner = userMapper.selectById(ownerId);
        if (owner == null || !Integer.valueOf(1).equals(owner.getStatus())) {
            throw BizException.badRequest("负责人不存在或已停用");
        }
    }

    private List<PmPlanVO> toVOList(List<PmPlan> plans) {
        if (plans.isEmpty()) {
            return List.of();
        }
        Set<Long> equipmentIds = plans.stream().map(PmPlan::getEquipmentId).collect(Collectors.toSet());
        Set<Long> ownerIds = plans.stream().map(PmPlan::getOwnerId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, EqEquipment> equipments = equipmentIds.isEmpty() ? Map.of()
                : equipmentMapper.selectBatchIds(equipmentIds).stream()
                .collect(Collectors.toMap(EqEquipment::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysUser> owners = ownerIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(ownerIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        List<PmPlanVO> result = new ArrayList<>();
        for (PmPlan plan : plans) {
            EqEquipment equipment = equipments.get(plan.getEquipmentId());
            SysUser owner = plan.getOwnerId() == null ? null : owners.get(plan.getOwnerId());
            PmPlanStatus status = PmPlanStatus.valueOf(plan.getStatus());
            result.add(new PmPlanVO(plan.getId(), plan.getEquipmentId(),
                    equipment == null ? null : equipment.getCode(),
                    equipment == null ? null : equipment.getName(),
                    plan.getName(), plan.getMaintainItems(), plan.getCycleDays(), plan.getNextDueDate(),
                    plan.getOwnerId(), owner == null ? null : owner.getRealName(),
                    status.name(), status.getLabel(), Integer.valueOf(1).equals(plan.getOverdue()),
                    plan.getOverdueSince(), plan.getSkipCount() == null ? 0 : plan.getSkipCount(),
                    plan.getLastGeneratedDate(), logMapper.countGenerated(plan.getId()),
                    workOrderMapper.countClosedPmOrders(plan.getId()), plan.getCreatedAt()));
        }
        return result;
    }

    private List<PmGenerationLogVO> toLogVOList(List<PmGenerationLog> logs) {
        if (logs.isEmpty()) {
            return List.of();
        }
        Set<Long> planIds = logs.stream().map(PmGenerationLog::getPlanId).collect(Collectors.toSet());
        Map<Long, PmPlan> plans = new HashMap<>();
        for (PmPlan plan : planMapper.selectBatchIds(planIds)) {
            plans.put(plan.getId(), plan);
        }
        Set<Long> equipmentIds = plans.values().stream().map(PmPlan::getEquipmentId).collect(Collectors.toSet());
        Map<Long, EqEquipment> equipments = equipmentIds.isEmpty() ? Map.of()
                : equipmentMapper.selectBatchIds(equipmentIds).stream()
                .collect(Collectors.toMap(EqEquipment::getId, Function.identity(), (a, b) -> a));
        Set<Long> workOrderIds = logs.stream().map(PmGenerationLog::getWorkOrderId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, RpWorkOrder> orders = workOrderIds.isEmpty() ? Map.of()
                : workOrderMapper.selectBatchIds(workOrderIds).stream()
                .collect(Collectors.toMap(RpWorkOrder::getId, Function.identity(), (a, b) -> a));
        List<PmGenerationLogVO> result = new ArrayList<>();
        for (PmGenerationLog log : logs) {
            PmPlan plan = plans.get(log.getPlanId());
            EqEquipment equipment = plan == null ? null : equipments.get(plan.getEquipmentId());
            RpWorkOrder order = log.getWorkOrderId() == null ? null : orders.get(log.getWorkOrderId());
            PmGenResult genResult;
            String resultLabel;
            try {
                genResult = PmGenResult.valueOf(log.getResult());
                resultLabel = genResult.getLabel();
            } catch (IllegalArgumentException ex) {
                resultLabel = log.getResult();
            }
            result.add(new PmGenerationLogVO(log.getId(), log.getPlanId(),
                    plan == null ? "计划#" + log.getPlanId() : plan.getName(),
                    equipment == null ? null : equipment.getName(),
                    log.getDueDate(), log.getWorkOrderId(), order == null ? null : order.getOrderNo(),
                    log.getResult(), resultLabel, log.getReason(), log.getCreatedAt()));
        }
        return result;
    }
}
