package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.OrderType;
import com.ems.common.enums.Priority;
import com.ems.common.enums.RequestStatus;
import com.ems.common.enums.Role;
import com.ems.common.enums.SupplementStatus;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.service.EquipmentStatusService;
import com.ems.repair.dto.WorkOrderCompleteRequest;
import com.ems.repair.dto.WorkOrderPriorityRequest;
import com.ems.repair.dto.WorkOrderShortageRequest;
import com.ems.repair.entity.RpEquipmentLock;
import com.ems.repair.entity.RpRequest;
import com.ems.repair.entity.RpSupplement;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpEquipmentLockMapper;
import com.ems.repair.mapper.RpRequestMapper;
import com.ems.repair.mapper.RpSupplementMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.spi.PmOrderCallback;
import com.ems.repair.vo.WorkOrderBriefVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 工单状态流转动作：派工 / 转派 / 接单 / 报完成 / 确认 / 驳回 / 取消 / 缺件标记 / 调整优先级。
 * 每个动作：归属与角色校验 → 状态机校验 → 乐观锁更新 → 时间线日志 → 事务提交后通知。
 */
@Service
public class WorkOrderService {

    private final RpWorkOrderMapper workOrderMapper;
    private final RpRequestMapper requestMapper;
    private final RpEquipmentLockMapper lockMapper;
    private final RpSupplementMapper supplementMapper;
    private final SysUserMapper userMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final EquipmentStatusService equipmentStatusService;
    private final WorkOrderStateService stateService;
    private final NotifyService notifyService;
    private final WorkOrderLogService logWriter;
    private final ObjectProvider<PmOrderCallback> pmOrderCallback;

    public WorkOrderService(RpWorkOrderMapper workOrderMapper, RpRequestMapper requestMapper,
                            RpEquipmentLockMapper lockMapper, RpSupplementMapper supplementMapper,
                            SysUserMapper userMapper, EqEquipmentMapper equipmentMapper,
                            EquipmentStatusService equipmentStatusService, WorkOrderStateService stateService,
                            NotifyService notifyService, WorkOrderLogService logWriter,
                            ObjectProvider<PmOrderCallback> pmOrderCallback) {
        this.workOrderMapper = workOrderMapper;
        this.requestMapper = requestMapper;
        this.lockMapper = lockMapper;
        this.supplementMapper = supplementMapper;
        this.userMapper = userMapper;
        this.equipmentMapper = equipmentMapper;
        this.equipmentStatusService = equipmentStatusService;
        this.stateService = stateService;
        this.notifyService = notifyService;
        this.logWriter = logWriter;
        this.pmOrderCallback = pmOrderCallback;
    }

    @Transactional
    public WorkOrderBriefVO assign(Long orderId, Long assigneeId, String remark, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        stateService.validate(order, WorkOrderAction.ASSIGN);
        SysUser assignee = requireEnabledTechnician(assigneeId);
        LocalDateTime now = LocalDateTime.now();
        stateService.applyTransition(order, WorkOrderAction.ASSIGN, user, trimToNull(remark),
                WorkOrderStatus.ASSIGNED, w -> w
                        .set(RpWorkOrder::getAssigneeId, assignee.getId())
                        .set(RpWorkOrder::getAssignedAt, now));
        String equipmentName = equipmentNameOf(order.getEquipmentId());
        notifyService.sendAfterCommit(List.of(assignee.getId()), MessageType.ORDER_DISPATCHED, "新的派工单",
                "设备 " + equipmentName + " 故障报修已派给您（" + order.getOrderNo() + "）",
                NotifyService.REF_WORK_ORDER, order.getId());
        return brief(order);
    }

    @Transactional
    public WorkOrderBriefVO reassign(Long orderId, Long assigneeId, String remark, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        stateService.validate(order, WorkOrderAction.REASSIGN);
        SysUser assignee = requireEnabledTechnician(assigneeId);
        if (Objects.equals(order.getAssigneeId(), assignee.getId())) {
            throw BizException.badRequest("目标技术员必须与当前技术员不同");
        }
        // 转派不修改 assigned_at（超时计时不重置）
        stateService.applyTransition(order, WorkOrderAction.REASSIGN, user, trimToNull(remark),
                WorkOrderStatus.ASSIGNED, w -> w.set(RpWorkOrder::getAssigneeId, assignee.getId()));
        String equipmentName = equipmentNameOf(order.getEquipmentId());
        notifyService.sendAfterCommit(List.of(assignee.getId()), MessageType.ORDER_REASSIGNED, "工单已转派给您",
                "设备 " + equipmentName + " 工单已转派给您（" + order.getOrderNo() + "）",
                NotifyService.REF_WORK_ORDER, order.getId());
        return brief(order);
    }

    @Transactional
    public WorkOrderBriefVO accept(Long orderId, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        if (order.getAssigneeId() != null && !Objects.equals(order.getAssigneeId(), user.getUserId())) {
            throw BizException.forbidden("无权操作他人的工单");
        }
        stateService.validate(order, WorkOrderAction.ACCEPT);
        if (!Objects.equals(order.getAssigneeId(), user.getUserId())) {
            throw BizException.forbidden("无权操作他人的工单");
        }
        LocalDateTime now = LocalDateTime.now();
        stateService.applyTransition(order, WorkOrderAction.ACCEPT, user, null,
                WorkOrderStatus.IN_PROGRESS, w -> w.set(RpWorkOrder::getAcceptedAt, now));
        return brief(order);
    }

    /**
     * T36 报完成：校验必填项与停机恢复时间，写入完成信息与停机时长，进入待确认并通知确认人。
     */
    @Transactional
    public WorkOrderBriefVO complete(Long orderId, WorkOrderCompleteRequest request, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        if (!Objects.equals(order.getAssigneeId(), user.getUserId())) {
            throw BizException.forbidden("无权操作他人的工单");
        }
        stateService.validate(order, WorkOrderAction.COMPLETE);
        String faultCause = request.faultCause() == null ? "" : request.faultCause().trim();
        String repairAction = request.repairAction() == null ? "" : request.repairAction().trim();
        if (faultCause.length() < 5) {
            throw BizException.badRequest("故障原因不能少于 5 个字符");
        }
        if (repairAction.length() < 5) {
            throw BizException.badRequest("处理措施不能少于 5 个字符");
        }
        BigDecimal workHours = request.workHours();
        if (workHours == null || workHours.signum() <= 0 || workHours.compareTo(BigDecimal.valueOf(720)) > 0) {
            throw BizException.badRequest("工时必须大于 0 且不超过 720 小时");
        }
        RpRequest rpRequest = findRequest(order.getRequestId());
        boolean downtime = rpRequest != null && Integer.valueOf(1).equals(rpRequest.getIsDowntime());
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime recoveryTime = null;
        Integer downtimeMinutes = null;
        if (downtime) {
            recoveryTime = request.recoveryTime();
            if (recoveryTime == null) {
                throw BizException.badRequest("请填写设备恢复时间");
            }
            if (rpRequest.getDowntimeStart() != null && recoveryTime.isBefore(rpRequest.getDowntimeStart())) {
                throw BizException.badRequest("恢复时间不能早于停机开始时间");
            }
            if (recoveryTime.isAfter(now)) {
                throw BizException.badRequest("恢复时间不能晚于当前时间");
            }
            if (rpRequest.getDowntimeStart() != null) {
                downtimeMinutes = (int) Duration.between(rpRequest.getDowntimeStart(), recoveryTime).toMinutes();
            }
        }
        BigDecimal normalizedHours = workHours.setScale(1, RoundingMode.HALF_UP);
        LocalDateTime finalRecoveryTime = recoveryTime;
        Integer finalDowntimeMinutes = downtimeMinutes;
        stateService.applyTransition(order, WorkOrderAction.COMPLETE, user, null,
                WorkOrderStatus.WAITING_CONFIRM, w -> w
                        .set(RpWorkOrder::getCompletedAt, now)
                        .set(RpWorkOrder::getFaultCause, faultCause)
                        .set(RpWorkOrder::getRepairAction, repairAction)
                        .set(RpWorkOrder::getWorkHours, normalizedHours)
                        .set(RpWorkOrder::getRecoveryTime, finalRecoveryTime)
                        .set(RpWorkOrder::getDowntimeMinutes, finalDowntimeMinutes));

        // 确认人：故障工单为本车间主管 + 全体设备管理员；PM 工单仅设备管理员（生产主管无权确认 PM 工单）
        String equipmentName = equipmentNameOf(order.getEquipmentId());
        if (OrderType.PM.name().equals(order.getOrderType())) {
            notifyService.sendToEquipManagersAfterCommit(MessageType.ORDER_WAIT_CONFIRM, "PM 工单待确认",
                    "设备 " + equipmentName + " 预防性维护完成，待您确认（" + order.getOrderNo() + "）",
                    NotifyService.REF_WORK_ORDER, order.getId());
        } else {
            notifyService.sendToEquipManagersAndSupervisorsAfterCommit(order.getDeptId(), MessageType.ORDER_WAIT_CONFIRM,
                    "工单待确认", "设备 " + equipmentName + " 维修完成，待您确认（" + order.getOrderNo() + "）",
                    NotifyService.REF_WORK_ORDER, order.getId());
        }
        return brief(order);
    }

    /**
     * T37 确认关闭：释放设备锁、清除人工保持维修并重算设备为运行中、待同意补充报修置失效并通知申请人、通知报修人。
     */
    @Transactional
    public WorkOrderBriefVO confirm(Long orderId, String remark, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        requireConfirmer(order, user);
        stateService.validate(order, WorkOrderAction.CONFIRM);
        LocalDateTime now = LocalDateTime.now();
        stateService.applyTransition(order, WorkOrderAction.CONFIRM, user, trimToNull(remark),
                WorkOrderStatus.CLOSED, w -> w
                        .set(RpWorkOrder::getConfirmedAt, now)
                        .set(RpWorkOrder::getClosedAt, now));

        String equipmentName = equipmentNameOf(order.getEquipmentId());
        lockMapper.delete(new LambdaQueryWrapper<RpEquipmentLock>()
                .eq(RpEquipmentLock::getEquipmentId, order.getEquipmentId())
                .eq(RpEquipmentLock::getWorkOrderId, order.getId()));
        releaseLockAndRestore(order, true);
        invalidatePendingSupplements(order, equipmentName, "原工单已关闭");
        notifyPmPlanFinished(order);

        RpRequest rpRequest = findRequest(order.getRequestId());
        if (rpRequest != null && rpRequest.getReporterId() != null) {
            notifyService.sendAfterCommit(List.of(rpRequest.getReporterId()), MessageType.ORDER_CLOSED,
                    "工单已关闭", "您报修的设备 " + equipmentName + " 已修复关闭（" + order.getOrderNo() + "）",
                    NotifyService.REF_WORK_ORDER, order.getId());
        }
        return brief(order);
    }

    /**
     * T37 驳回：退回维修中、驳回次数 +1、记录原因并通知技术员；不清空完成信息。
     */
    @Transactional
    public WorkOrderBriefVO reject(Long orderId, String reason, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        requireConfirmer(order, user);
        stateService.validate(order, WorkOrderAction.REJECT);
        if (!StringUtils.hasText(reason)) {
            throw BizException.badRequest("请填写驳回原因");
        }
        String trimmed = reason.trim();
        int nextRejectCount = (order.getRejectCount() == null ? 0 : order.getRejectCount()) + 1;
        stateService.applyTransition(order, WorkOrderAction.REJECT, user, trimmed,
                WorkOrderStatus.IN_PROGRESS, w -> w
                        .set(RpWorkOrder::getRejectCount, nextRejectCount)
                        .set(RpWorkOrder::getRejectReason, trimmed));
        if (order.getAssigneeId() != null) {
            notifyService.sendAfterCommit(List.of(order.getAssigneeId()), MessageType.ORDER_REJECTED,
                    "工单被驳回", "工单 " + order.getOrderNo() + " 被驳回：" + trimmed,
                    NotifyService.REF_WORK_ORDER, order.getId());
        }
        return brief(order);
    }

    @Transactional
    public WorkOrderBriefVO cancelOrder(Long orderId, String reason, Boolean equipmentRestored, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        RpRequest request = findRequest(order.getRequestId());
        boolean isManager = user.getRole() == Role.EQUIP_MANAGER || user.getRole() == Role.ADMIN;
        boolean isReporter = user.getRole() == Role.OPERATOR && request != null
                && Objects.equals(request.getReporterId(), user.getUserId());
        if (!isManager && !isReporter) {
            throw BizException.forbidden("无权取消他人的工单");
        }
        if (!StringUtils.hasText(reason)) {
            throw BizException.badRequest("请填写取消原因");
        }
        return doCancel(order, request, reason.trim(), equipmentRestored, user);
    }

    @Transactional
    public WorkOrderBriefVO cancelRepair(Long requestId, String reason, UserContext user) {
        RpRequest request = requestMapper.selectById(requestId);
        if (request == null) {
            throw BizException.notFound("报修单不存在");
        }
        boolean isManager = user.getRole() == Role.EQUIP_MANAGER || user.getRole() == Role.ADMIN;
        boolean isReporter = user.getRole() == Role.OPERATOR
                && Objects.equals(request.getReporterId(), user.getUserId());
        if (!isManager && !isReporter) {
            throw BizException.forbidden("无权撤销他人的报修单");
        }
        RpWorkOrder order = workOrderMapper.selectOne(new LambdaQueryWrapper<RpWorkOrder>()
                .eq(RpWorkOrder::getRequestId, requestId).last("LIMIT 1"));
        if (order == null) {
            throw BizException.badRequest("报修单暂无对应工单，无法撤销");
        }
        String cancelReason = StringUtils.hasText(reason) ? reason.trim() : "报修人撤销";
        return doCancel(order, request, cancelReason, null, user);
    }

    /**
     * T38 缺件标记：技术员本人操作，状态不变；标记缺件时通知全体设备管理员。
     */
    @Transactional
    public WorkOrderBriefVO markShortage(Long orderId, WorkOrderShortageRequest request, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        if (!Objects.equals(order.getAssigneeId(), user.getUserId())) {
            throw BizException.forbidden("无权操作他人的工单");
        }
        WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
        if (status != WorkOrderStatus.IN_PROGRESS && status != WorkOrderStatus.WAITING_CONFIRM) {
            throw BizException.badRequest(String.format("当前工单状态为「%s」，无法标记缺件", status.getLabel()));
        }
        if (request == null || request.flag() == null) {
            throw BizException.badRequest("请指定是否标记缺件");
        }
        boolean flag = request.flag();
        int value = flag ? 1 : 0;
        workOrderMapper.update(null, new LambdaUpdateWrapper<RpWorkOrder>()
                .eq(RpWorkOrder::getId, order.getId())
                .set(RpWorkOrder::getShortageFlag, value));
        order.setShortageFlag(value);
        String remark = StringUtils.hasText(request.remark()) ? request.remark().trim()
                : (flag ? "缺件待补" : "取消缺件标记");
        logServiceAction(order, WorkOrderAction.SHORTAGE, status, user, remark);
        if (flag) {
            String equipmentName = equipmentNameOf(order.getEquipmentId());
            String reason = StringUtils.hasText(request.remark()) ? request.remark().trim() : "未说明";
            notifyService.sendToEquipManagersAfterCommit(MessageType.SHORTAGE_MARKED, "工单缺件待补",
                    "工单 " + order.getOrderNo() + " 标记缺件：" + reason + "（设备 " + equipmentName + "）",
                    NotifyService.REF_WORK_ORDER, order.getId());
        }
        return brief(order);
    }

    /**
     * T39 调整优先级：设备管理员在活动工单上操作，记录原因与日志。
     */
    @Transactional
    public WorkOrderBriefVO changePriority(Long orderId, WorkOrderPriorityRequest request, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
        if (!status.isActive()) {
            throw BizException.badRequest(String.format("当前工单状态为「%s」，无法调整优先级", status.getLabel()));
        }
        if (request == null || request.priority() == null) {
            throw BizException.badRequest("请选择优先级");
        }
        if (!StringUtils.hasText(request.reason())) {
            throw BizException.badRequest("请填写调整原因");
        }
        Priority oldPriority = Priority.valueOf(order.getPriority());
        Priority newPriority = request.priority();
        workOrderMapper.update(null, new LambdaUpdateWrapper<RpWorkOrder>()
                .eq(RpWorkOrder::getId, order.getId())
                .eq(RpWorkOrder::getVersion, order.getVersion())
                .set(RpWorkOrder::getPriority, newPriority.name())
                .setSql("version = version + 1"));
        order.setPriority(newPriority.name());
        order.setVersion(order.getVersion() + 1);
        logServiceAction(order, WorkOrderAction.PRIORITY_CHANGE, status, user,
                "优先级由「" + oldPriority.getLabel() + "」调整为「" + newPriority.getLabel() + "」："
                        + request.reason().trim());
        return brief(order);
    }

    /**
     * 取消收尾：状态机校验 → 更新工单 → 删锁 → 报修单置 CANCELLED → 设备状态恢复/保持维修中 →
     * 补充报修置 INVALID 并通知 → 管理员取消时通知报修人。
     */
    private WorkOrderBriefVO doCancel(RpWorkOrder order, RpRequest request, String reason, Boolean equipmentRestored,
                                      UserContext user) {
        WorkOrderStatus current = WorkOrderStatus.valueOf(order.getStatus());
        boolean started = current == WorkOrderStatus.IN_PROGRESS || current == WorkOrderStatus.WAITING_CONFIRM;
        boolean isManager = user.getRole() == Role.EQUIP_MANAGER || user.getRole() == Role.ADMIN;
        if (started && !isManager) {
            throw BizException.forbidden("仅设备管理员可取消已开工工单");
        }
        boolean downtime = request != null && Integer.valueOf(1).equals(request.getIsDowntime());
        boolean restored;
        if (started && downtime) {
            if (equipmentRestored == null) {
                throw BizException.badRequest("请选择设备是否已恢复运行");
            }
            restored = equipmentRestored;
        } else {
            restored = true;
        }
        stateService.validate(order, WorkOrderAction.CANCEL);
        LocalDateTime now = LocalDateTime.now();
        boolean finalRestored = restored;
        stateService.applyTransition(order, WorkOrderAction.CANCEL, user, reason, WorkOrderStatus.CANCELLED, w -> w
                .set(RpWorkOrder::getCancelledAt, now)
                .set(RpWorkOrder::getCancelReason, reason)
                .set(RpWorkOrder::getEquipmentRestored, finalRestored ? 1 : 0));

        lockMapper.delete(new LambdaQueryWrapper<RpEquipmentLock>()
                .eq(RpEquipmentLock::getEquipmentId, order.getEquipmentId())
                .eq(RpEquipmentLock::getWorkOrderId, order.getId()));

        if (request != null && RequestStatus.SUBMITTED.name().equals(request.getStatus())) {
            requestMapper.update(null, new LambdaUpdateWrapper<RpRequest>()
                    .eq(RpRequest::getId, request.getId())
                    .eq(RpRequest::getStatus, RequestStatus.SUBMITTED.name())
                    .set(RpRequest::getStatus, RequestStatus.CANCELLED.name())
                    .set(RpRequest::getCancelReason, reason)
                    .set(RpRequest::getCancelledAt, now));
        }

        String equipmentName = equipmentNameOf(order.getEquipmentId());
        releaseLockAndRestore(order, restored);
        if (!restored) {
            equipmentMapper.update(null, new LambdaUpdateWrapper<EqEquipment>()
                    .eq(EqEquipment::getId, order.getEquipmentId())
                    .notIn(EqEquipment::getStatus, "STOPPED", "SCRAPPED")
                    .set(EqEquipment::getManualMaintenance, 1)
                    .set(EqEquipment::getStatus, "MAINTENANCE"));
        }
        invalidatePendingSupplements(order, equipmentName, "原工单已取消");
        notifyPmPlanFinished(order);

        if (request != null && request.getReporterId() != null
                && !Objects.equals(request.getReporterId(), user.getUserId())) {
            notifyService.sendAfterCommit(List.of(request.getReporterId()), MessageType.ORDER_CLOSED,
                    "工单已取消", "您的报修工单 " + order.getOrderNo() + " 已被取消：" + reason,
                    NotifyService.REF_WORK_ORDER, order.getId());
        }
        return brief(order);
    }

    /** PM 工单进入终态（关闭/取消）后回调 PM 模块清除计划逾期标记（6.12.2 / 6.12.6） */
    private void notifyPmPlanFinished(RpWorkOrder order) {
        if (OrderType.PM.name().equals(order.getOrderType()) && order.getPmPlanId() != null) {
            PmOrderCallback callback = pmOrderCallback.getIfAvailable();
            if (callback != null) {
                callback.onPmOrderFinished(order.getPmPlanId());
            }
        }
    }

    /** 删除设备锁；设备恢复时清除人工保持维修标记并重算（recalc 统一收口 I2'） */
    private void releaseLockAndRestore(RpWorkOrder order, boolean restored) {
        if (restored) {
            equipmentMapper.update(null, new LambdaUpdateWrapper<EqEquipment>()
                    .eq(EqEquipment::getId, order.getEquipmentId())
                    .set(EqEquipment::getManualMaintenance, 0));
            equipmentStatusService.recalc(order.getEquipmentId(), false);
        }
    }

    /** 工单进入终态：待同意的补充报修置为已失效并逐个通知申请人 */
    private void invalidatePendingSupplements(RpWorkOrder order, String equipmentName, String reason) {
        List<RpSupplement> pending = supplementMapper.selectList(new LambdaQueryWrapper<RpSupplement>()
                .eq(RpSupplement::getWorkOrderId, order.getId())
                .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name()));
        for (RpSupplement supplement : pending) {
            supplementMapper.update(null, new LambdaUpdateWrapper<RpSupplement>()
                    .eq(RpSupplement::getId, supplement.getId())
                    .eq(RpSupplement::getStatus, SupplementStatus.PENDING_APPROVAL.name())
                    .set(RpSupplement::getStatus, SupplementStatus.INVALID.name()));
            if (supplement.getApplicantId() != null) {
                notifyService.sendAfterCommit(List.of(supplement.getApplicantId()), MessageType.SUPPLEMENT_REJECTED,
                        "补充报修已失效", reason + "，您对设备 " + equipmentName + " 的补充报修已失效，可重新报修（"
                                + supplement.getSupplementNo() + "）",
                        NotifyService.REF_SUPPLEMENT, supplement.getId());
            }
        }
    }

    private void requireConfirmer(RpWorkOrder order, UserContext user) {
        // ADMIN 拥有全部业务权限；设备主管可确认全部工单
        if (user.getRole() == Role.ADMIN || user.getRole() == Role.EQUIP_MANAGER) {
            return;
        }
        if (OrderType.FAULT.name().equals(order.getOrderType()) && user.getRole() == Role.PRODUCTION_SUPERVISOR) {
            if (!Objects.equals(order.getDeptId(), user.getDeptId())) {
                throw BizException.forbidden("无权确认其他车间的工单");
            }
            return;
        }
        throw BizException.forbidden("无权确认工单");
    }

    private void logServiceAction(RpWorkOrder order, WorkOrderAction action, WorkOrderStatus status,
                                  UserContext user, String remark) {
        // 通过状态机持有的日志服务写入（状态不变的动作不更新 version）
        logWriter.write(order.getId(), action, status, status, user.getUserId(), remark);
    }

    public RpWorkOrder requireOrder(Long orderId) {
        RpWorkOrder order = workOrderMapper.selectById(orderId);
        if (order == null) {
            throw BizException.notFound("工单不存在");
        }
        return order;
    }

    public RpRequest findRequest(Long requestId) {
        return requestId == null ? null : requestMapper.selectById(requestId);
    }

    private SysUser requireEnabledTechnician(Long userId) {
        if (userId == null) {
            throw BizException.badRequest("请选择技术员");
        }
        SysUser user = userMapper.selectById(userId);
        if (user == null || !Role.TECHNICIAN.name().equals(user.getRole())) {
            throw BizException.badRequest("所选用户不是维修技术员");
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw BizException.badRequest("所选维修技术员已停用");
        }
        return user;
    }

    private String equipmentNameOf(Long equipmentId) {
        EqEquipment equipment = equipmentMapper.selectById(equipmentId);
        return equipment == null ? "设备" : equipment.getName();
    }

    private WorkOrderBriefVO brief(RpWorkOrder order) {
        WorkOrderStatus status = WorkOrderStatus.valueOf(order.getStatus());
        return new WorkOrderBriefVO(order.getId(), order.getOrderNo(), status.name(), status.getLabel(),
                order.getVersion());
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
