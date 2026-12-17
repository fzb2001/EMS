package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.RequestStatus;
import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.service.EquipmentStatusService;
import com.ems.repair.entity.RpEquipmentLock;
import com.ems.repair.entity.RpRequest;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpEquipmentLockMapper;
import com.ems.repair.mapper.RpRequestMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.vo.WorkOrderBriefVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * T24 工单状态流转动作：人工派工 / 转派 / 接单 / 撤销（待派工、已派工）。
 * 每个动作：归属与角色校验 → 状态机校验 → 乐观锁更新 → 时间线日志 → 事务提交后通知。
 */
@Service
public class WorkOrderService {

    private final RpWorkOrderMapper workOrderMapper;
    private final RpRequestMapper requestMapper;
    private final RpEquipmentLockMapper lockMapper;
    private final SysUserMapper userMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final EquipmentStatusService equipmentStatusService;
    private final WorkOrderStateService stateService;
    private final NotifyService notifyService;

    public WorkOrderService(RpWorkOrderMapper workOrderMapper, RpRequestMapper requestMapper,
                            RpEquipmentLockMapper lockMapper, SysUserMapper userMapper,
                            EqEquipmentMapper equipmentMapper, EquipmentStatusService equipmentStatusService,
                            WorkOrderStateService stateService, NotifyService notifyService) {
        this.workOrderMapper = workOrderMapper;
        this.requestMapper = requestMapper;
        this.lockMapper = lockMapper;
        this.userMapper = userMapper;
        this.equipmentMapper = equipmentMapper;
        this.equipmentStatusService = equipmentStatusService;
        this.stateService = stateService;
        this.notifyService = notifyService;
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

    @Transactional
    public WorkOrderBriefVO cancelOrder(Long orderId, String reason, Boolean equipmentRestored, UserContext user) {
        RpWorkOrder order = requireOrder(orderId);
        RpRequest request = findRequest(order.getRequestId());
        boolean isManager = user.getRole() == Role.EQUIP_MANAGER;
        boolean isReporter = user.getRole() == Role.OPERATOR && request != null
                && Objects.equals(request.getReporterId(), user.getUserId());
        if (!isManager && !isReporter) {
            throw BizException.forbidden("无权取消他人的工单");
        }
        if (!StringUtils.hasText(reason)) {
            throw BizException.badRequest("请填写取消原因");
        }
        return doCancel(order, request, reason.trim(), user);
    }

    @Transactional
    public WorkOrderBriefVO cancelRepair(Long requestId, String reason, UserContext user) {
        RpRequest request = requestMapper.selectById(requestId);
        if (request == null) {
            throw BizException.notFound("报修单不存在");
        }
        boolean isManager = user.getRole() == Role.EQUIP_MANAGER;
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
        return doCancel(order, request, cancelReason, user);
    }

    /**
     * 取消收尾：状态机校验 → 更新工单 → 删锁 → 报修单置 CANCELLED → 设备恢复重算 → 日志。
     * M2 仅覆盖 PENDING / ASSIGNED（未开工，视为设备已恢复）；已开工取消的设备恢复选项在 M3 扩展。
     */
    private WorkOrderBriefVO doCancel(RpWorkOrder order, RpRequest request, String reason, UserContext user) {
        stateService.validate(order, WorkOrderAction.CANCEL);
        LocalDateTime now = LocalDateTime.now();
        stateService.applyTransition(order, WorkOrderAction.CANCEL, user, reason,
                WorkOrderStatus.CANCELLED, w -> w
                        .set(RpWorkOrder::getCancelledAt, now)
                        .set(RpWorkOrder::getCancelReason, reason)
                        .set(RpWorkOrder::getEquipmentRestored, 1));

        // 同事务释放设备锁
        lockMapper.delete(new LambdaQueryWrapper<RpEquipmentLock>()
                .eq(RpEquipmentLock::getEquipmentId, order.getEquipmentId())
                .eq(RpEquipmentLock::getWorkOrderId, order.getId()));

        // 报修单置为已撤销
        if (request != null && RequestStatus.SUBMITTED.name().equals(request.getStatus())) {
            requestMapper.update(null, new LambdaUpdateWrapper<RpRequest>()
                    .eq(RpRequest::getId, request.getId())
                    .eq(RpRequest::getStatus, RequestStatus.SUBMITTED.name())
                    .set(RpRequest::getStatus, RequestStatus.CANCELLED.name())
                    .set(RpRequest::getCancelReason, reason)
                    .set(RpRequest::getCancelledAt, now));
        }

        // 未开工取消视为设备已恢复：清除人工保持维修标记并重算设备状态
        equipmentMapper.update(null, new LambdaUpdateWrapper<EqEquipment>()
                .eq(EqEquipment::getId, order.getEquipmentId())
                .set(EqEquipment::getManualMaintenance, 0));
        equipmentStatusService.recalc(order.getEquipmentId(), false);
        return brief(order);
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
