package com.ems.init;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T56 种子数据初始化器测试：
 * - 首次执行生成完整演示数据（7 账号 / 12 设备 / 8 备件 / 36 张工单覆盖 6 态 / 活动工单带锁 / 库存=流水累计）；
 * - 再次执行幂等（不重复插入、计数不变、历史不重算）；
 * - 数据满足统计与巡检前置不变量。
 */
@SpringBootTest
@ActiveProfiles("test")
class SeedDataServiceIntegrationTest {

    private static final String SEED_REQUEST_LIKE = "BX-________-9%";

    @Autowired
    private SeedDataService seedDataService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    @AfterEach
    void cleanupSeedData() {
        // 说明：ems_test 中其他集成测试数据随测试事务回滚或由 CommitTestSupport 清理；
        // 这里按种子数据的固定业务标识精确清理，避免影响其他用例。
        List<Long> seedRequestIds = jdbcTemplate.queryForList(
                "SELECT id FROM rp_request WHERE request_no LIKE ?", Long.class, SEED_REQUEST_LIKE);
        List<Long> seedOrderIds = seedRequestIds.isEmpty() ? List.of()
                : jdbcTemplate.queryForList("SELECT id FROM rp_work_order WHERE request_id IN ("
                + in(seedRequestIds) + ")", Long.class);
        if (!seedOrderIds.isEmpty()) {
            jdbcTemplate.update("DELETE FROM rp_work_order_log WHERE work_order_id IN (" + marks(seedOrderIds.size()) + ")",
                    seedOrderIds.toArray());
            jdbcTemplate.update("DELETE FROM rp_equipment_lock WHERE work_order_id IN (" + marks(seedOrderIds.size()) + ")",
                    seedOrderIds.toArray());
            jdbcTemplate.update("DELETE FROM rp_supplement WHERE work_order_id IN (" + marks(seedOrderIds.size()) + ")",
                    seedOrderIds.toArray());
            jdbcTemplate.update("DELETE FROM sp_usage WHERE work_order_id IN (" + marks(seedOrderIds.size()) + ")",
                    seedOrderIds.toArray());
            jdbcTemplate.update("DELETE FROM rp_work_order WHERE id IN (" + marks(seedOrderIds.size()) + ")",
                    seedOrderIds.toArray());
        }
        if (!seedRequestIds.isEmpty()) {
            jdbcTemplate.update("DELETE FROM rp_request WHERE id IN (" + marks(seedRequestIds.size()) + ")",
                    seedRequestIds.toArray());
        }
        List<Long> seedPartIds = jdbcTemplate.queryForList("SELECT id FROM sp_part WHERE part_no IN "
                + "('PJ-0001','PJ-0002','PJ-0003','PJ-0004','PJ-0005','PJ-0006','PJ-0007','PJ-0008')", Long.class);
        if (!seedPartIds.isEmpty()) {
            jdbcTemplate.update("DELETE FROM sp_stock_log WHERE part_id IN (" + marks(seedPartIds.size()) + ")",
                    seedPartIds.toArray());
            jdbcTemplate.update("DELETE FROM sp_usage WHERE part_id IN (" + marks(seedPartIds.size()) + ")",
                    seedPartIds.toArray());
            jdbcTemplate.update("DELETE FROM sp_part WHERE id IN (" + marks(seedPartIds.size()) + ")", seedPartIds.toArray());
        }
        List<Long> seedEquipmentIds = jdbcTemplate.queryForList("SELECT id FROM eq_equipment WHERE code IN "
                + "('EQ-CNC-0001','EQ-CNC-0002','EQ-CNC-0003','EQ-CNC-0004','EQ-CY-0001','EQ-CY-0002','EQ-CY-0003',"
                + "'EQ-HJ-0001','EQ-HJ-0002','EQ-HJ-0003','EQ-TY-0001','EQ-TY-0002')", Long.class);
        if (!seedEquipmentIds.isEmpty()) {
            jdbcTemplate.update("DELETE FROM eq_equipment WHERE id IN (" + marks(seedEquipmentIds.size()) + ")",
                    seedEquipmentIds.toArray());
        }
        jdbcTemplate.update("DELETE FROM eq_location WHERE code IN ('PLANT01','LOC_WS01','LOC_WS02','LINE_A1',"
                + "'LINE_A2','LINE_B1')");
        jdbcTemplate.update("DELETE FROM eq_category WHERE code IN ('CNC','CY','HJ','TY')");
        jdbcTemplate.update("DELETE FROM sch_duty WHERE duty_date = ? AND technician_id IN (3, 4)",
                Date.valueOf(LocalDate.now()));
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", Date.valueOf(LocalDate.now()));
        jdbcTemplate.update("DELETE FROM sys_user WHERE username IN ('admin','equip','tech01','tech02','op01',"
                + "'sup01','op02')");
        jdbcTemplate.update("DELETE FROM sys_department WHERE code IN ('WS01','WS02','REPAIR')");
        jdbcTemplate.update("DELETE FROM sys_dict_item WHERE type_code IN ('FAULT_TYPE','PART_UNIT')");
    }

    private String in(List<Long> ids) {
        return String.join(",", ids.stream().map(String::valueOf).toList());
    }

    private String marks(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }

    @Test
    void init_generatesConsistentDemoData_andRerunIsIdempotent() {
        SeedDataService.SeedSummary first = seedDataService.init();

        assertThat(first.historyGenerated()).isTrue();
        assertThat(first.users()).isEqualTo(7);
        assertThat(first.equipment()).isEqualTo(12);
        assertThat(first.parts()).isEqualTo(8);
        assertThat(first.workOrders()).isEqualTo(36);
        assertThat(first.activeOrders()).isEqualTo(4);
        assertThat(first.closedOrders()).isEqualTo(28);
        assertThat(first.cancelledOrders()).isEqualTo(4);
        assertThat(first.equipmentLocks()).isEqualTo(4);
        assertThat(first.dutyToday()).isEqualTo(2);
        assertThat(first.usages()).isGreaterThan(0);

        // 演示账号密码统一 123456
        String hash = jdbcTemplate.queryForObject("SELECT password_hash FROM sys_user WHERE username = 'equip'",
                String.class);
        assertThat(passwordEncoder.matches("123456", hash)).isTrue();

        // 历史工单覆盖全部 6 种状态
        List<String> statuses = jdbcTemplate.queryForList("SELECT DISTINCT w.status FROM rp_work_order w "
                + "JOIN rp_request r ON r.id = w.request_id WHERE r.request_no LIKE ?", String.class,
                SEED_REQUEST_LIKE);
        assertThat(statuses).containsExactlyInAnyOrder("PENDING", "ASSIGNED", "IN_PROGRESS", "WAITING_CONFIRM",
                "CLOSED", "CANCELLED");
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ? AND w.status = 'PENDING'", SEED_REQUEST_LIKE)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ? AND w.status = 'ASSIGNED'", SEED_REQUEST_LIKE)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ? AND w.status = 'IN_PROGRESS'", SEED_REQUEST_LIKE)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ? AND w.status = 'WAITING_CONFIRM'", SEED_REQUEST_LIKE)).isEqualTo(1);

        // 已关闭工单时间线合理（不出现关闭早于派工）且落在近 90 天
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ? AND w.status = 'CLOSED' AND (w.assigned_at IS NULL "
                + "OR w.accepted_at < w.assigned_at OR w.completed_at < w.accepted_at "
                + "OR w.closed_at < w.completed_at)", SEED_REQUEST_LIKE)).isZero();
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ? AND w.status = 'CLOSED' AND (w.closed_at < ? OR w.closed_at >= ?)",
                SEED_REQUEST_LIKE, Date.valueOf(LocalDate.now().minusDays(90)),
                Date.valueOf(LocalDate.now().plusDays(1)))).isZero();
        // 统计所需字段完整：停机分钟、工时、故障原因、处理措施
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ? AND w.status = 'CLOSED' AND w.downtime_minutes > 0 "
                + "AND w.work_hours > 0 AND w.fault_cause IS NOT NULL AND w.repair_action IS NOT NULL "
                + "AND w.shortage_flag = 1", SEED_REQUEST_LIKE)).isGreaterThan(0);

        // 设备锁一致性：活动工单均有锁，终态工单不占锁
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "JOIN rp_equipment_lock l ON l.work_order_id = w.id "
                + "WHERE r.request_no LIKE ? AND w.status IN ('CLOSED','CANCELLED')",
                SEED_REQUEST_LIKE)).isZero();
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "LEFT JOIN rp_equipment_lock l ON l.work_order_id = w.id "
                + "WHERE r.request_no LIKE ? AND w.status IN ('PENDING','ASSIGNED','IN_PROGRESS','WAITING_CONFIRM') "
                + "AND l.equipment_id IS NULL", SEED_REQUEST_LIKE)).isZero();

        // 设备状态与 I2' 一致：活动停机工单设备为 MAINTENANCE，其余非停用/报废为 RUNNING
        assertThat(count("SELECT COUNT(*) FROM eq_equipment e WHERE e.deleted = 0 "
                + "AND e.code IN ('EQ-CNC-0001','EQ-CNC-0002','EQ-CNC-0003','EQ-CNC-0004','EQ-CY-0001',"
                + "'EQ-CY-0002','EQ-CY-0003','EQ-HJ-0001','EQ-HJ-0002','EQ-HJ-0003','EQ-TY-0001','EQ-TY-0002') "
                + "AND e.status NOT IN ('STOPPED','SCRAPPED') AND e.status <> (CASE WHEN EXISTS("
                + "SELECT 1 FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE w.equipment_id = e.id AND r.request_no LIKE ? "
                + "AND w.status IN ('PENDING','ASSIGNED','IN_PROGRESS','WAITING_CONFIRM') AND r.is_downtime = 1) "
                + "OR e.manual_maintenance = 1 THEN 'MAINTENANCE' ELSE 'RUNNING' END)",
                SEED_REQUEST_LIKE)).isZero();
        assertThat(count("SELECT COUNT(*) FROM eq_equipment WHERE code IN ('EQ-CY-0003','EQ-HJ-0002') "
                + "AND status = 'MAINTENANCE'")).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM eq_equipment WHERE code = 'EQ-TY-0001' AND status = 'STOPPED'"))
                .isEqualTo(1);

        // 当天值班与游标
        assertThat(count("SELECT COUNT(*) FROM sch_duty WHERE duty_date = ? AND technician_id IN (3, 4)",
                Date.valueOf(LocalDate.now()))).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM sch_dispatch_cursor WHERE duty_date = ?",
                Date.valueOf(LocalDate.now()))).isZero();

        // 库存 = 入库 − 领用（流水累计），领用金额 = 数量 × 单价
        assertThat(count("SELECT COUNT(*) FROM sp_part p WHERE p.part_no IN ('PJ-0001','PJ-0002','PJ-0003',"
                + "'PJ-0004','PJ-0005','PJ-0006','PJ-0007','PJ-0008') AND p.stock_qty <> ("
                + "SELECT COALESCE(SUM(CASE WHEN l.change_type = 'IN' THEN l.quantity "
                + "WHEN l.change_type = 'OUT' THEN -l.quantity ELSE 0 END), 0) "
                + "FROM sp_stock_log l WHERE l.part_id = p.id)")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sp_usage u JOIN sp_part p ON p.id = u.part_id "
                + "WHERE p.part_no LIKE 'PJ-000%' AND u.amount <> u.quantity * u.unit_price")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sp_usage u JOIN sp_part p ON p.id = u.part_id "
                + "WHERE p.part_no LIKE 'PJ-000%'")).isGreaterThan(10);

        // 再次执行：幂等，不重复插入、不重算历史
        int ordersBefore = count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ?", SEED_REQUEST_LIKE);
        int logsBefore = count("SELECT COUNT(*) FROM rp_work_order_log");
        int usagesBefore = count("SELECT COUNT(*) FROM sp_usage");
        int stockLogsBefore = count("SELECT COUNT(*) FROM sp_stock_log");
        int locksBefore = count("SELECT COUNT(*) FROM rp_equipment_lock");
        int usersBefore = count("SELECT COUNT(*) FROM sys_user");
        int equipBefore = count("SELECT COUNT(*) FROM eq_equipment");
        int partsBefore = count("SELECT COUNT(*) FROM sp_part");
        int dictBefore = count("SELECT COUNT(*) FROM sys_dict_item");

        SeedDataService.SeedSummary second = seedDataService.init();

        assertThat(second.historyGenerated()).isFalse();
        assertThat(second.workOrders()).isEqualTo(36);
        assertThat(second.activeOrders()).isEqualTo(4);
        assertThat(second.closedOrders()).isEqualTo(28);
        assertThat(second.cancelledOrders()).isEqualTo(4);
        assertThat(second.equipmentLocks()).isEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM rp_work_order w JOIN rp_request r ON r.id = w.request_id "
                + "WHERE r.request_no LIKE ?", SEED_REQUEST_LIKE)).isEqualTo(ordersBefore);
        assertThat(count("SELECT COUNT(*) FROM rp_work_order_log")).isEqualTo(logsBefore);
        assertThat(count("SELECT COUNT(*) FROM sp_usage")).isEqualTo(usagesBefore);
        assertThat(count("SELECT COUNT(*) FROM sp_stock_log")).isEqualTo(stockLogsBefore);
        assertThat(count("SELECT COUNT(*) FROM rp_equipment_lock")).isEqualTo(locksBefore);
        assertThat(count("SELECT COUNT(*) FROM sys_user")).isEqualTo(usersBefore);
        assertThat(count("SELECT COUNT(*) FROM eq_equipment")).isEqualTo(equipBefore);
        assertThat(count("SELECT COUNT(*) FROM sp_part")).isEqualTo(partsBefore);
        assertThat(count("SELECT COUNT(*) FROM sys_dict_item")).isEqualTo(dictBefore);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
