package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.OrderType;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.schedule.mapper.SchDispatchCursorMapper;
import com.ems.schedule.service.ScheduleService;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * T23 自动派工：负载优先（在手工单量 ASSIGNED+IN_PROGRESS 最少），并列时按当日游标轮询。
 * 游标只被自动派工推进；人工派工与转派不修改游标。
 */
@Service
public class DispatchService {

    private final ScheduleService scheduleService;
    private final SchDispatchCursorMapper cursorMapper;
    private final RpWorkOrderMapper workOrderMapper;
    private final SysUserMapper userMapper;
    private final EqEquipmentMapper equipmentMapper;
    private final WorkOrderLogService logService;
    private final NotifyService notifyService;

    public DispatchService(ScheduleService scheduleService, SchDispatchCursorMapper cursorMapper,
                           RpWorkOrderMapper workOrderMapper, SysUserMapper userMapper,
                           EqEquipmentMapper equipmentMapper, WorkOrderLogService logService,
                           NotifyService notifyService) {
        this.scheduleService = scheduleService;
        this.cursorMapper = cursorMapper;
        this.workOrderMapper = workOrderMapper;
        this.userMapper = userMapper;
        this.equipmentMapper = equipmentMapper;
        this.logService = logService;
        this.notifyService = notifyService;
    }

    /**
     * 嵌套事务（保存点）执行：派工异常时仅回滚派工动作，不影响外层报修提交保留 PENDING 工单与设备锁。
     */
    @Transactional(propagation = Propagation.NESTED)
    public DispatchOutcome autoDispatch(RpWorkOrder order, LocalDateTime now) {
        LocalDate dutyDate = now.toLocalDate();
        List<Long> candidates = scheduleService.enabledTechnicianIdsOn(dutyDate);
        EqEquipment equipment = equipmentMapper.selectById(order.getEquipmentId());
        String equipmentName = equipment == null ? "设备" : equipment.getName();
        boolean pmOrder = OrderType.PM.name().equals(order.getOrderType());

        if (candidates.isEmpty()) {
            notifyService.sendToEquipManagersAfterCommit(MessageType.ORDER_PENDING_DISPATCH, "工单待人工调度",
                    pmOrder
                            ? "设备 " + equipmentName + " 预防性维护到期今日无值班人员，请尽快调度（"
                            + order.getOrderNo() + "）"
                            : "设备 " + equipmentName + " 故障报修今日无值班人员，请尽快调度（"
                            + order.getOrderNo() + "）",
                    NotifyService.REF_WORK_ORDER, order.getId());
            return new DispatchOutcome(WorkOrderStatus.PENDING, null, null);
        }

        Map<Long, Integer> loadMap = new HashMap<>();
        List<Map<String, Object>> rows = workOrderMapper.countInHandByAssignees(candidates);
        for (Map<String, Object> row : rows) {
            Object assigneeId = row.get("assignee_id");
            Object cnt = row.get("cnt");
            if (assigneeId != null && cnt != null) {
                loadMap.put(((Number) assigneeId).longValue(), ((Number) cnt).intValue());
            }
        }
        int minLoad = Integer.MAX_VALUE;
        for (Long id : candidates) {
            minLoad = Math.min(minLoad, loadMap.getOrDefault(id, 0));
        }
        final int min = minLoad;
        List<Long> ties = new ArrayList<>(candidates.stream()
                .filter(id -> loadMap.getOrDefault(id, 0) == min)
                .sorted(Comparator.naturalOrder())
                .toList());

        Long chosen;
        if (ties.size() == 1) {
            chosen = ties.get(0);
        } else {
            cursorMapper.insertIgnore(dutyDate);
            Long last = cursorMapper.selectForUpdate(dutyDate);
            long lastId = last == null ? 0L : last;
            chosen = ties.stream().filter(id -> id > lastId).findFirst().orElse(ties.get(0));
        }

        int rowsUpdated = workOrderMapper.update(null, new LambdaUpdateWrapper<RpWorkOrder>()
                .eq(RpWorkOrder::getId, order.getId())
                .eq(RpWorkOrder::getVersion, order.getVersion())
                .set(RpWorkOrder::getStatus, WorkOrderStatus.ASSIGNED.name())
                .set(RpWorkOrder::getAssigneeId, chosen)
                .set(RpWorkOrder::getAssignedAt, now)
                .setSql("version = version + 1"));
        if (rowsUpdated != 1) {
            throw BizException.conflict("工单已被他人更新，请刷新后重试");
        }
        order.setStatus(WorkOrderStatus.ASSIGNED.name());
        order.setAssigneeId(chosen);
        order.setAssignedAt(now);
        order.setVersion(order.getVersion() + 1);

        cursorMapper.upsertLastTechnician(dutyDate, chosen);
        logService.write(order.getId(), WorkOrderAction.ASSIGN, WorkOrderStatus.PENDING, WorkOrderStatus.ASSIGNED,
                WorkOrderLogService.SYSTEM_USER_ID, "自动派工");

        SysUser assignee = userMapper.selectById(chosen);
        String assigneeName = assignee == null ? null : assignee.getRealName();
        if (pmOrder) {
            notifyService.sendAfterCommit(List.of(chosen), MessageType.PM_ORDER_DISPATCHED, "PM 工单已派工",
                    "设备 " + equipmentName + " 预防性维护到期（" + order.getOrderNo() + "）",
                    NotifyService.REF_WORK_ORDER, order.getId());
        } else {
            notifyService.sendAfterCommit(List.of(chosen), MessageType.ORDER_DISPATCHED, "新的派工单",
                    "设备 " + equipmentName + " 故障报修已派给您（" + order.getOrderNo() + "）",
                    NotifyService.REF_WORK_ORDER, order.getId());
        }
        return new DispatchOutcome(WorkOrderStatus.ASSIGNED, chosen, assigneeName);
    }

    public record DispatchOutcome(WorkOrderStatus status, Long assigneeId, String assigneeName) {
    }
}
