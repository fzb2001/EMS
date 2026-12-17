package com.ems.job;

import com.ems.common.enums.Role;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.repair.service.EquipmentConsistencyService;
import com.ems.support.CommitTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T53 设备锁一致性巡检（三条检查）：
 * ① 终态工单占锁 → 删锁并重算设备状态；
 * ② 活动工单无锁 → 补锁；
 * ③ 设备状态与 I2' 不一致 → 重算。
 * 巡检只修复锁与设备状态，不自动修改工单状态；重复执行幂等；异常写 WARN 日志。
 */
@ExtendWith(OutputCaptureExtension.class)
class EquipmentConsistencyJobIntegrationTest extends CommitTestSupport {

    @Autowired
    private EquipmentConsistencyService consistencyService;

    private SysDepartment dept;
    private SysUser equip;
    private SysUser tech;
    private SysUser reporter;
    private EqCategory category;
    private EqLocation location;
    private EqEquipment eqTerminal;
    private EqEquipment eqActiveNoLock;
    private EqEquipment eqActiveWithLock;
    private EqEquipment eqManual;
    private EqEquipment eqClean;
    private long orderTerminal;
    private long orderActiveNoLock;
    private long orderActiveWithLock;

    @BeforeEach
    void setUp() {
        dept = createDept("巡检车间");
        equip = createUser("csequip", Role.EQUIP_MANAGER, null, false);
        tech = createUser("cstech", Role.TECHNICIAN, dept.getId(), false);
        reporter = createUser("csrep", Role.OPERATOR, dept.getId(), false);
        category = createCategory("巡检分类", unique("JC"));
        location = createLocation(0, 3, "巡检产线");
        eqTerminal = createEquipment("终态占锁设备", category.getId(), location.getId(), dept.getId());
        eqActiveNoLock = createEquipment("活动无锁设备", category.getId(), location.getId(), dept.getId());
        eqActiveWithLock = createEquipment("活动有锁状态错设备", category.getId(), location.getId(), dept.getId());
        eqManual = createEquipment("人工保持维修设备", category.getId(), location.getId(), dept.getId());
        eqClean = createEquipment("正常设备", category.getId(), location.getId(), dept.getId());
        LocalDateTime now = LocalDateTime.now();

        // ① 终态（CLOSED）工单仍占锁
        long reqTerminal = insertRequestRow(eqTerminal.getId(), dept.getId(), reporter.getId(), false, now.minusDays(1));
        orderTerminal = insertWorkOrderRow(reqTerminal, eqTerminal.getId(), dept.getId(), tech.getId(), "CLOSED",
                now.minusDays(1));
        jdbcTemplate.update("UPDATE rp_work_order SET closed_at = ? WHERE id = ?", now.minusDays(1), orderTerminal);
        insertLockRow(eqTerminal.getId(), orderTerminal, reporter.getId());

        // ② 活动停机工单无锁，且设备状态为 RUNNING（同时触发 ③）
        long reqActiveNoLock = insertRequestRow(eqActiveNoLock.getId(), dept.getId(), reporter.getId(), true,
                now.minusHours(2));
        orderActiveNoLock = insertWorkOrderRow(reqActiveNoLock, eqActiveNoLock.getId(), dept.getId(), tech.getId(),
                "IN_PROGRESS", now.minusHours(2));

        // ③ 活动停机工单有锁，但设备状态为 RUNNING（状态不一致）
        long reqActiveWithLock = insertRequestRow(eqActiveWithLock.getId(), dept.getId(), reporter.getId(), true,
                now.minusHours(1));
        orderActiveWithLock = insertWorkOrderRow(reqActiveWithLock, eqActiveWithLock.getId(), dept.getId(),
                tech.getId(), "ASSIGNED", now.minusHours(1));
        insertLockRow(eqActiveWithLock.getId(), orderActiveWithLock, reporter.getId());

        // ③ 人工保持维修中但状态被误改为 RUNNING
        jdbcTemplate.update("UPDATE eq_equipment SET manual_maintenance = 1 WHERE id = ?", eqManual.getId());
    }

    @Test
    void patrol_repairsLocksAndEquipmentStatus_withoutTouchingWorkOrderStatus(CapturedOutput output) {
        EquipmentConsistencyService.ConsistencyResult result = consistencyService.checkAndRepair();

        assertThat(result.terminalLocksRemoved()).isEqualTo(1);
        assertThat(result.locksAdded()).isEqualTo(1);
        assertThat(result.statusesRepaired()).isEqualTo(3);

        // ① 终态锁已删除，设备状态重算为 RUNNING
        assertThat(lockCount(eqTerminal.getId())).isZero();
        assertThat(equipmentStatus(eqTerminal.getId())).isEqualTo("RUNNING");
        // ② 活动工单已补锁
        assertThat(lockCount(eqActiveNoLock.getId())).isEqualTo(1);
        assertThat(lockWorkOrder(eqActiveNoLock.getId())).isEqualTo(orderActiveNoLock);
        // ③ 设备状态与 I2' 一致
        assertThat(equipmentStatus(eqActiveNoLock.getId())).isEqualTo("MAINTENANCE");
        assertThat(equipmentStatus(eqActiveWithLock.getId())).isEqualTo("MAINTENANCE");
        assertThat(equipmentStatus(eqManual.getId())).isEqualTo("MAINTENANCE");
        assertThat(equipmentStatus(eqClean.getId())).isEqualTo("RUNNING");
        assertThat(lockCount(eqActiveWithLock.getId())).isEqualTo(1);

        // 工单状态未被巡检修改
        assertThat(workOrderStatus(orderTerminal)).isEqualTo("CLOSED");
        assertThat(workOrderStatus(orderActiveNoLock)).isEqualTo("IN_PROGRESS");
        assertThat(workOrderStatus(orderActiveWithLock)).isEqualTo("ASSIGNED");

        // 告警日志
        assertThat(output.getOut()).contains("设备锁一致性巡检");
        assertThat(output.getOut()).contains("终态工单仍占锁").contains("活动工单无锁").contains("设备状态不一致");

        // 再次执行幂等：无异常可修复
        EquipmentConsistencyService.ConsistencyResult second = consistencyService.checkAndRepair();
        assertThat(second.terminalLocksRemoved()).isZero();
        assertThat(second.locksAdded()).isZero();
        assertThat(second.statusesRepaired()).isZero();
    }

    private int lockCount(long equipmentId) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, equipmentId);
        return count == null ? 0 : count;
    }

    private long lockWorkOrder(long equipmentId) {
        Long id = jdbcTemplate.queryForObject("SELECT work_order_id FROM rp_equipment_lock WHERE equipment_id = ?",
                Long.class, equipmentId);
        return id == null ? 0L : id;
    }

    private String equipmentStatus(long equipmentId) {
        return jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id = ?", String.class, equipmentId);
    }

    private String workOrderStatus(long workOrderId) {
        return jdbcTemplate.queryForObject("SELECT status FROM rp_work_order WHERE id = ?", String.class,
                workOrderId);
    }
}
