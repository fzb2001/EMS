package com.ems.repair.service;

import com.ems.common.enums.EquipmentStatus;
import com.ems.equipment.service.EquipmentStatusService;
import com.ems.repair.mapper.MaintenanceMapper;
import com.ems.repair.mapper.RpEquipmentLockMapper;
import com.ems.repair.mapper.row.EquipmentStateRow;
import com.ems.repair.mapper.row.LockIssueRow;
import com.ems.repair.mapper.row.OrphanOrderRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * T53 设备锁一致性巡检（每日 00:10）：
 * ① 终态工单占锁 → 删锁并按 I2' 重算设备状态；
 * ② 活动工单无锁 → 补锁；
 * ③ 设备状态与 I2' 不一致 → 重算设备状态（不改工单状态）。
 * 每条修复在独立小事务内执行；异常记录 WARN 日志；查询本身幂等，可重复执行。
 */
@Service
public class EquipmentConsistencyService {

    private static final Logger log = LoggerFactory.getLogger(EquipmentConsistencyService.class);
    private static final long SYSTEM_OPERATOR = 0L;

    private final MaintenanceMapper maintenanceMapper;
    private final RpEquipmentLockMapper lockMapper;
    private final EquipmentStatusService equipmentStatusService;
    private final TransactionTemplate transactionTemplate;

    public EquipmentConsistencyService(MaintenanceMapper maintenanceMapper, RpEquipmentLockMapper lockMapper,
                                       EquipmentStatusService equipmentStatusService,
                                       PlatformTransactionManager transactionManager) {
        this.maintenanceMapper = maintenanceMapper;
        this.lockMapper = lockMapper;
        this.equipmentStatusService = equipmentStatusService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public ConsistencyResult checkAndRepair() {
        int terminalLocksRemoved = 0;
        int locksAdded = 0;
        int statusesRepaired = 0;

        // ① 终态工单仍占锁
        List<LockIssueRow> terminalLocks = maintenanceMapper.selectTerminalHeldLocks();
        for (LockIssueRow issue : terminalLocks) {
            Boolean removed = transactionTemplate.execute(status -> {
                int deleted = lockMapper.deleteById(issue.getEquipmentId());
                if (deleted == 0) {
                    return false;
                }
                boolean hasActiveDowntime = maintenanceMapper.existsActiveDowntime(issue.getEquipmentId()) == 1;
                equipmentStatusService.recalc(issue.getEquipmentId(), hasActiveDowntime);
                return true;
            });
            if (Boolean.TRUE.equals(removed)) {
                terminalLocksRemoved++;
                log.warn("设备锁一致性巡检：终态工单仍占锁，已删除锁并重算设备状态 equipmentId={}, workOrderId={}",
                        issue.getEquipmentId(), issue.getWorkOrderId());
            }
        }

        // ② 活动工单无锁 → 补锁（不修改工单状态）
        List<OrphanOrderRow> orphanOrders = maintenanceMapper.selectActiveOrdersWithoutLock();
        for (OrphanOrderRow order : orphanOrders) {
            Integer inserted = transactionTemplate.execute(status -> maintenanceMapper.insertLockIgnore(
                    order.getEquipmentId(), order.getWorkOrderId(), SYSTEM_OPERATOR));
            if (inserted != null && inserted > 0) {
                locksAdded++;
                log.warn("设备锁一致性巡检：活动工单无锁，已补锁 workOrderId={}, orderNo={}, equipmentId={}",
                        order.getWorkOrderId(), order.getOrderNo(), order.getEquipmentId());
            } else {
                log.warn("设备锁一致性巡检：活动工单无锁，但设备已存在其他锁，跳过补锁 workOrderId={}, orderNo={}, "
                        + "equipmentId={}", order.getWorkOrderId(), order.getOrderNo(), order.getEquipmentId());
            }
        }

        // ③ 设备状态按 I2' 重算：MAINTENANCE ⟺ 存在活动停机工单 或 manual_maintenance=1
        List<EquipmentStateRow> equipments = maintenanceMapper.selectEquipmentStates();
        for (EquipmentStateRow equipment : equipments) {
            boolean hasActiveDowntime = equipment.getHasActiveDowntime() != null
                    && equipment.getHasActiveDowntime() == 1;
            boolean manual = equipment.getManualMaintenance() != null && equipment.getManualMaintenance() == 1;
            EquipmentStatus expected = (hasActiveDowntime || manual)
                    ? EquipmentStatus.MAINTENANCE : EquipmentStatus.RUNNING;
            if (!expected.name().equals(equipment.getStatus())) {
                transactionTemplate.executeWithoutResult(status ->
                        equipmentStatusService.recalc(equipment.getEquipmentId(), hasActiveDowntime));
                statusesRepaired++;
                log.warn("设备锁一致性巡检：设备状态不一致，已按 I2' 重算 equipmentId={}, status={}, expected={}, "
                                + "manualMaintenance={}, hasActiveDowntime={}", equipment.getEquipmentId(),
                        equipment.getStatus(), expected.name(), equipment.getManualMaintenance(),
                        equipment.getHasActiveDowntime());
            }
        }

        if (terminalLocksRemoved > 0 || locksAdded > 0 || statusesRepaired > 0) {
            log.warn("设备锁一致性巡检完成：删除终态占锁 {} 条，补充活动工单锁 {} 条，重算设备状态 {} 台",
                    terminalLocksRemoved, locksAdded, statusesRepaired);
        }
        return new ConsistencyResult(terminalLocksRemoved, locksAdded, statusesRepaired);
    }

    public record ConsistencyResult(int terminalLocksRemoved, int locksAdded, int statusesRepaired) {
    }
}
