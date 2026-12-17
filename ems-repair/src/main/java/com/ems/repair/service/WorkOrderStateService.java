package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpWorkOrderMapper;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * T24 表驱动工单状态机：声明每个动作的允许起始状态与目标状态，统一校验 + 乐观锁更新 + 流转日志。
 * 派工 / 转派 / 接单 / 报完成 / 确认 / 驳回 / 取消（全部活动状态，角色与设备恢复选项由 Service 校验）。
 */
@Service
public class WorkOrderStateService {

    public record WorkOrderTransition(WorkOrderAction action, Set<WorkOrderStatus> allowedFrom, WorkOrderStatus to) {
    }

    private static final Map<WorkOrderAction, WorkOrderTransition> TRANSITIONS;

    static {
        Map<WorkOrderAction, WorkOrderTransition> map = new EnumMap<>(WorkOrderAction.class);
        map.put(WorkOrderAction.ASSIGN,
                new WorkOrderTransition(WorkOrderAction.ASSIGN, EnumSet.of(WorkOrderStatus.PENDING), WorkOrderStatus.ASSIGNED));
        map.put(WorkOrderAction.REASSIGN,
                new WorkOrderTransition(WorkOrderAction.REASSIGN, EnumSet.of(WorkOrderStatus.ASSIGNED), WorkOrderStatus.ASSIGNED));
        map.put(WorkOrderAction.ACCEPT,
                new WorkOrderTransition(WorkOrderAction.ACCEPT, EnumSet.of(WorkOrderStatus.ASSIGNED), WorkOrderStatus.IN_PROGRESS));
        map.put(WorkOrderAction.COMPLETE,
                new WorkOrderTransition(WorkOrderAction.COMPLETE, EnumSet.of(WorkOrderStatus.IN_PROGRESS),
                        WorkOrderStatus.WAITING_CONFIRM));
        map.put(WorkOrderAction.CONFIRM,
                new WorkOrderTransition(WorkOrderAction.CONFIRM, EnumSet.of(WorkOrderStatus.WAITING_CONFIRM),
                        WorkOrderStatus.CLOSED));
        map.put(WorkOrderAction.REJECT,
                new WorkOrderTransition(WorkOrderAction.REJECT, EnumSet.of(WorkOrderStatus.WAITING_CONFIRM),
                        WorkOrderStatus.IN_PROGRESS));
        map.put(WorkOrderAction.CANCEL,
                new WorkOrderTransition(WorkOrderAction.CANCEL,
                        EnumSet.of(WorkOrderStatus.PENDING, WorkOrderStatus.ASSIGNED,
                                WorkOrderStatus.IN_PROGRESS, WorkOrderStatus.WAITING_CONFIRM),
                        WorkOrderStatus.CANCELLED));
        TRANSITIONS = Collections.unmodifiableMap(map);
    }

    private final RpWorkOrderMapper workOrderMapper;
    private final WorkOrderLogService logService;

    public WorkOrderStateService(RpWorkOrderMapper workOrderMapper, WorkOrderLogService logService) {
        this.workOrderMapper = workOrderMapper;
        this.logService = logService;
    }

    public WorkOrderTransition transitionOf(WorkOrderAction action) {
        return TRANSITIONS.get(action);
    }

    /** 当前状态是否允许执行动作；非法流转返回 400 并提示当前状态与动作。 */
    public void validate(RpWorkOrder order, WorkOrderAction action) {
        WorkOrderStatus current = WorkOrderStatus.valueOf(order.getStatus());
        WorkOrderTransition transition = TRANSITIONS.get(action);
        if (transition == null || !transition.allowedFrom().contains(current)) {
            throw BizException.badRequest(String.format("当前工单状态为「%s」，无法执行「%s」",
                    current.getLabel(), action.getLabel()));
        }
    }

    /**
     * 乐观锁条件更新（id + version）+ 写流转日志。
     * 影响行数为 0 表示并发已被他人更新 → 409。
     */
    public int applyTransition(RpWorkOrder order, WorkOrderAction action, UserContext user, String remark,
                               WorkOrderStatus to, Consumer<LambdaUpdateWrapper<RpWorkOrder>> fieldSetter) {
        WorkOrderStatus from = WorkOrderStatus.valueOf(order.getStatus());
        LambdaUpdateWrapper<RpWorkOrder> wrapper = new LambdaUpdateWrapper<RpWorkOrder>()
                .eq(RpWorkOrder::getId, order.getId())
                .eq(RpWorkOrder::getVersion, order.getVersion())
                .set(RpWorkOrder::getStatus, to.name())
                .setSql("version = version + 1");
        if (fieldSetter != null) {
            fieldSetter.accept(wrapper);
        }
        int rows = workOrderMapper.update(null, wrapper);
        if (rows == 0) {
            throw BizException.conflict("工单已被他人更新，请刷新后重试");
        }
        order.setStatus(to.name());
        order.setVersion(order.getVersion() + 1);
        logService.write(order.getId(), action, from, to, user.getUserId(), remark);
        return order.getVersion();
    }
}
