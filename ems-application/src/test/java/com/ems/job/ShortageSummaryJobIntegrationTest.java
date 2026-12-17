package com.ems.job;

import com.ems.common.enums.Role;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.repair.service.ShortageSummaryService;
import com.ems.support.CommitTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T54 缺件汇总：查询昨日 action='SHORTAGE' 的工单（按工单去重），向全体设备管理员发一条汇总站内信。
 */
class ShortageSummaryJobIntegrationTest extends CommitTestSupport {

    @Autowired
    private ShortageSummaryService shortageSummaryService;

    private SysDepartment dept;
    private SysUser equip1;
    private SysUser equip2;
    private SysUser operator;
    private SysUser tech;
    private EqEquipment equipment;
    private long order1;
    private long order2;
    private long orderToday;

    @BeforeEach
    void setUp() {
        dept = createDept("缺件车间");
        equip1 = createUser("ssequip1", Role.EQUIP_MANAGER, null, false);
        equip2 = createUser("ssequip2", Role.EQUIP_MANAGER, null, false);
        operator = createUser("ssop", Role.OPERATOR, dept.getId(), false);
        tech = createUser("sstech", Role.TECHNICIAN, dept.getId(), false);
        EqCategory category = createCategory("缺件分类", unique("JS"));
        EqLocation location = createLocation(0, 3, "缺件产线");
        equipment = createEquipment("缺件测试设备", category.getId(), location.getId(), dept.getId());
        LocalDateTime now = LocalDateTime.now();
        long req1 = insertRequestRow(equipment.getId(), dept.getId(), operator.getId(), true, now.minusDays(2));
        order1 = insertWorkOrderRow(req1, equipment.getId(), dept.getId(), tech.getId(), "CLOSED", now.minusDays(2));
        long req2 = insertRequestRow(equipment.getId(), dept.getId(), operator.getId(), true, now.minusDays(2));
        order2 = insertWorkOrderRow(req2, equipment.getId(), dept.getId(), tech.getId(), "CLOSED", now.minusDays(2));
        long req3 = insertRequestRow(equipment.getId(), dept.getId(), operator.getId(), true, now.minusHours(2));
        orderToday = insertWorkOrderRow(req3, equipment.getId(), dept.getId(), tech.getId(), "IN_PROGRESS",
                now.minusHours(2));

        LocalDateTime yesterdayNoon = LocalDate.now().minusDays(1).atTime(12, 0);
        // order1 昨日被标记缺件两次（应去重为 1 张工单）；另有非 SHORTAGE 日志不参与
        insertWorkOrderLogRow(order1, "SHORTAGE", tech.getId(), yesterdayNoon);
        insertWorkOrderLogRow(order1, "SHORTAGE", tech.getId(), yesterdayNoon.plusMinutes(10));
        insertWorkOrderLogRow(order1, "ACCEPT", tech.getId(), yesterdayNoon.minusMinutes(30));
        insertWorkOrderLogRow(order2, "SHORTAGE", tech.getId(), yesterdayNoon.plusHours(1));
        // 今日的缺件日志不计入昨日汇总
        insertWorkOrderLogRow(orderToday, "SHORTAGE", tech.getId(), LocalDateTime.now().minusMinutes(30));
    }

    @Test
    void summarizeYesterday_sendsSingleSummaryToOneEquipManagers() {
        ShortageSummaryService.ShortageSummaryResult result = shortageSummaryService.summarizeYesterday();

        assertThat(result.orderCount()).isEqualTo(2);
        assertThat(result.notifiedReceivers()).isEqualTo(2);

        for (SysUser manager : new SysUser[]{equip1, equip2}) {
            assertThat(messageCount(manager.getId())).isEqualTo(1);
            String content = jdbcTemplate.queryForObject("SELECT content FROM nt_message WHERE receiver_id = ? "
                    + "AND msg_type = 'SHORTAGE_MARKED'", String.class, manager.getId());
            assertThat(content).contains(orderNo(order1)).contains(orderNo(order2))
                    .doesNotContain(orderNo(orderToday));
            String title = jdbcTemplate.queryForObject("SELECT title FROM nt_message WHERE receiver_id = ? "
                    + "AND msg_type = 'SHORTAGE_MARKED'", String.class, manager.getId());
            assertThat(title).isEqualTo("昨日缺件工单汇总");
        }
        // 非设备管理员不收到该汇总
        assertThat(messageCount(operator.getId())).isZero();
        assertThat(messageCount(tech.getId())).isZero();
    }

    @Test
    void summarizeYesterday_whenNoShortageLogs_sendsNothing() {
        jdbcTemplate.update("UPDATE rp_work_order_log SET created_at = ? WHERE action = 'SHORTAGE'",
                LocalDateTime.now());
        ShortageSummaryService.ShortageSummaryResult result = shortageSummaryService.summarizeYesterday();

        assertThat(result.orderCount()).isZero();
        assertThat(result.notifiedReceivers()).isZero();
        assertThat(messageCount(equip1.getId())).isZero();
        assertThat(messageCount(equip2.getId())).isZero();
    }

    private int messageCount(long receiverId) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM nt_message WHERE receiver_id = ? "
                + "AND msg_type = 'SHORTAGE_MARKED'", Integer.class, receiverId);
        return count == null ? 0 : count;
    }

    private String orderNo(long workOrderId) {
        return jdbcTemplate.queryForObject("SELECT order_no FROM rp_work_order WHERE id = ?", String.class,
                workOrderId);
    }
}
