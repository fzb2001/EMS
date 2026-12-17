package com.ems.repair;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T22/T23 报修提交与自动派工集成测试（对应 AC-04 ~ AC-06；通知在提交后发送由 RepairCommitIntegrationTest 覆盖）。
 */
class RepairSubmitIntegrationTest extends IntegrationTestSupport {

    private long wsA;
    private long wsB;
    private long category;
    private long equipA1;
    private long equipA2;
    private long equipA3;
    private long equipA4;
    private long equipB1;
    private long equipStopped;
    private long equipScrapped;
    private SysUser equip;
    private SysUser tech01;
    private SysUser tech02;
    private SysUser op01;
    private SysUser op02;
    private SysUser supervisor;
    private long repairDept;

    @BeforeEach
    void setUp() {
        long plant = insertLocationRow(0, 1, "一号厂区", unique("PLANT"));
        wsA = insertLocationRow(plant, 2, "一车间", unique("WSA"));
        wsB = insertLocationRow(plant, 2, "二车间", unique("WSB"));
        insertDeptWithId(wsA, "一车间", unique("DA"));
        insertDeptWithId(wsB, "二车间", unique("DB"));
        repairDept = insertDept("维修班组", unique("DR")).getId();
        long lineA = insertLocationRow(wsA, 3, "加工线", unique("LA"));
        long lineB = insertLocationRow(wsB, 3, "装配线", unique("LB"));
        category = insertCategoryRow("数控机床", "CNC");

        equipA1 = insertEquipmentRow(unique("EQ-A1"), category, lineA, wsA);
        equipA2 = insertEquipmentRow(unique("EQ-A2"), category, lineA, wsA);
        equipA3 = insertEquipmentRow(unique("EQ-A3"), category, lineA, wsA);
        equipA4 = insertEquipmentRow(unique("EQ-A4"), category, lineA, wsA);
        equipB1 = insertEquipmentRow(unique("EQ-B1"), category, lineB, wsB);
        equipStopped = insertEquipmentRow(unique("EQ-ST"), category, lineA, wsA);
        equipScrapped = insertEquipmentRow(unique("EQ-SC"), category, lineA, wsA);
        jdbcTemplate.update("UPDATE eq_equipment SET status='STOPPED' WHERE id=?", equipStopped);
        jdbcTemplate.update("UPDATE eq_equipment SET status='SCRAPPED' WHERE id=?", equipScrapped);

        equip = insertUser(unique("equip"), "123456", Role.EQUIP_MANAGER, null, false, 1);
        tech01 = insertUser(unique("tech01"), "123456", Role.TECHNICIAN, repairDept, false, 1);
        tech02 = insertUser(unique("tech02"), "123456", Role.TECHNICIAN, repairDept, false, 1);
        op01 = insertUser(unique("op01"), "123456", Role.OPERATOR, wsA, false, 1);
        op02 = insertUser(unique("op02"), "123456", Role.OPERATOR, wsB, false, 1);
        supervisor = insertUser(unique("sup"), "123456", Role.OPERATOR, wsA, true, 1);

        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", LocalDate.now());
    }

    private void scheduleToday(SysUser... techs) {
        for (SysUser tech : techs) {
            jdbcTemplate.update("INSERT INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                    + "VALUES (?, ?, NULL, ?, NOW())", LocalDate.now(), tech.getId(), equip.getId());
        }
    }

    private Map<String, Object> repairBody(long equipmentId, String desc, String priority, boolean downtime,
                                           List<String> photos) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("equipmentId", equipmentId);
        body.put("faultDesc", desc);
        body.put("priority", priority);
        body.put("isDowntime", downtime);
        body.put("photos", photos);
        return body;
    }

    private MvcResult submit(SysUser user, Map<String, Object> body,
                             org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        return mockMvc.perform(post("/api/repairs").header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(expected)
                .andReturn();
    }

    private JsonNode readBody(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String equipmentStatus(long id) {
        return jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id=?", String.class, id);
    }

    @Test
    void submit_createsRequestOrderLock_updatesEquipment_logs_andAdvancesCursor() throws Exception {
        scheduleToday(tech01, tech02);
        List<String> photos = List.of("/uploads/202612/a.jpg", "/uploads/202612/b.jpg");
        MvcResult result = submit(op01, repairBody(equipA1, "主轴运转时有明显异响", "NORMAL", true, photos),
                status().isOk());
        JsonNode data = readBody(result).get("data");
        String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        assertThat(data.get("requestNo").asText()).matches("BX-" + today + "-\\d{4}");
        assertThat(data.get("orderNo").asText()).matches("GD-" + today + "-\\d{4}");
        assertThat(data.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(data.get("statusLabel").asText()).isEqualTo("已派工");
        assertThat(data.get("assigneeName").asText()).isEqualTo(tech01.getRealName());
        long requestId = data.get("requestId").asLong();
        long workOrderId = data.get("workOrderId").asLong();

        // 报修单
        Map<String, Object> request = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_request WHERE id=?", requestId);
        assertThat(request.get("status")).isEqualTo("SUBMITTED");
        assertThat(((Number) request.get("dept_id")).longValue()).isEqualTo(wsA);
        assertThat(((Number) request.get("reporter_id")).longValue()).isEqualTo(op01.getId());
        assertThat(((Number) request.get("is_downtime")).intValue()).isEqualTo(1);
        assertThat(request.get("downtime_start")).isNotNull();
        assertThat(String.valueOf(request.get("photos"))).contains("/uploads/202612/a.jpg")
                .contains("/uploads/202612/b.jpg");

        // 工单
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id=?", workOrderId);
        assertThat(order.get("order_type")).isEqualTo("FAULT");
        assertThat(order.get("status")).isEqualTo("ASSIGNED");
        assertThat(((Number) order.get("assignee_id")).longValue()).isEqualTo(tech01.getId());
        assertThat(order.get("assigned_at")).isNotNull();
        assertThat(((Number) order.get("version")).intValue()).isEqualTo(1);
        assertThat(((Number) order.get("request_id")).longValue()).isEqualTo(requestId);

        // 设备锁
        Map<String, Object> lock = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_equipment_lock WHERE equipment_id=?", equipA1);
        assertThat(((Number) lock.get("work_order_id")).longValue()).isEqualTo(workOrderId);
        assertThat(((Number) lock.get("locked_by")).longValue()).isEqualTo(op01.getId());

        // 设备状态联动与游标
        assertThat(equipmentStatus(equipA1)).isEqualTo("MAINTENANCE");
        Long cursor = jdbcTemplate.queryForObject(
                "SELECT last_technician_id FROM sch_dispatch_cursor WHERE duty_date=?", Long.class, LocalDate.now());
        assertThat(cursor).isEqualTo(tech01.getId());

        // 时间线：CREATE(null→PENDING) + ASSIGN(PENDING→ASSIGNED)
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM rp_work_order_log WHERE work_order_id=? ORDER BY id ASC", workOrderId);
        assertThat(logs).hasSize(2);
        assertThat(logs.get(0).get("action")).isEqualTo("CREATE");
        assertThat(logs.get(0).get("from_status")).isNull();
        assertThat(logs.get(0).get("to_status")).isEqualTo("PENDING");
        assertThat(((Number) logs.get(0).get("operator_id")).longValue()).isEqualTo(op01.getId());
        assertThat(logs.get(1).get("action")).isEqualTo("ASSIGN");
        assertThat(logs.get(1).get("from_status")).isEqualTo("PENDING");
        assertThat(logs.get(1).get("to_status")).isEqualTo("ASSIGNED");
        assertThat(((Number) logs.get(1).get("operator_id")).longValue()).isZero();
        assertThat(logs.get(1).get("remark")).isEqualTo("自动派工");
    }

    @Test
    void submit_loadFirstThenRoundRobin_matchesAc06Example() throws Exception {
        scheduleToday(tech01, tech02);
        long[] equipments = {equipA1, equipA2, equipA3, equipA4};
        List<String> assignees = new ArrayList<>();
        for (long eq : equipments) {
            MvcResult result = submit(op01, repairBody(eq, "设备异常描述", "NORMAL", false, List.of()),
                    status().isOk());
            JsonNode data = readBody(result).get("data");
            assertThat(data.get("status").asText()).isEqualTo("ASSIGNED");
            assignees.add(data.get("assigneeName").asText());
        }
        // AC-06 四步示例：0/0→01；1/0→02；1/1 游标=02 回绕→01；2/1→02
        assertThat(assignees).containsExactly(
                tech01.getRealName(), tech02.getRealName(), tech01.getRealName(), tech02.getRealName());
        Long cursor = jdbcTemplate.queryForObject(
                "SELECT last_technician_id FROM sch_dispatch_cursor WHERE duty_date=?", Long.class, LocalDate.now());
        assertThat(cursor).isEqualTo(tech02.getId());
    }

    @Test
    void submit_withoutScheduledTechnicians_keepsPendingAndNoCursor() throws Exception {
        MvcResult result = submit(op01, repairBody(equipA1, "设备无法启动", "URGENT", true, List.of()),
                status().isOk());
        JsonNode data = readBody(result).get("data");
        assertThat(data.get("status").asText()).isEqualTo("PENDING");
        assertThat(data.get("statusLabel").asText()).isEqualTo("待派工");
        assertThat(data.get("assigneeName").isNull()).isTrue();
        long workOrderId = data.get("workOrderId").asLong();
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id=?", workOrderId);
        assertThat(order.get("status")).isEqualTo("PENDING");
        assertThat(order.get("assignee_id")).isNull();
        assertThat(order.get("assigned_at")).isNull();
        assertThat(((Number) order.get("version")).intValue()).isZero();
        Integer lockCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id=?", Integer.class, equipA1);
        assertThat(lockCount).isEqualTo(1);
        Integer cursorCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sch_dispatch_cursor WHERE duty_date=?", Integer.class, LocalDate.now());
        assertThat(cursorCount).isZero();
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM rp_work_order_log WHERE work_order_id=? ORDER BY id ASC", workOrderId);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("action")).isEqualTo("CREATE");
        assertThat(equipmentStatus(equipA1)).isEqualTo("MAINTENANCE");
    }

    @Test
    void submit_withoutDowntime_keepsEquipmentRunning_andNoDowntimeStart() throws Exception {
        scheduleToday(tech01);
        MvcResult result = submit(op01, repairBody(equipA1, "轻微漏油", "LOW", false, List.of()),
                status().isOk());
        long requestId = readBody(result).get("data").get("requestId").asLong();
        Map<String, Object> request = jdbcTemplate.queryForMap("SELECT * FROM rp_request WHERE id=?", requestId);
        assertThat(((Number) request.get("is_downtime")).intValue()).isZero();
        assertThat(request.get("downtime_start")).isNull();
        assertThat(equipmentStatus(equipA1)).isEqualTo("RUNNING");
    }

    @Test
    void submit_occupiedEquipment_returns409WithConflictData_andCreatesNothing() throws Exception {
        scheduleToday(tech01);
        MvcResult first = submit(op01, repairBody(equipA1, "首次报修故障描述", "NORMAL", true, List.of()),
                status().isOk());
        long firstOrderId = readBody(first).get("data").get("workOrderId").asLong();
        String firstOrderNo = readBody(first).get("data").get("orderNo").asText();
        int requestCount = count("SELECT COUNT(*) FROM rp_request");
        int orderCount = count("SELECT COUNT(*) FROM rp_work_order");

        MvcResult second = submit(op01, repairBody(equipA1, "再次报修同一设备", "NORMAL", false, List.of()),
                status().isConflict());
        JsonNode body = readBody(second);
        assertThat(body.get("code").asInt()).isEqualTo(409);
        assertThat(body.get("message").asText()).contains("该设备已有报修在处理中");
        JsonNode conflict = body.get("data");
        assertThat(conflict.get("conflictType").asText()).isEqualTo("EQUIPMENT_OCCUPIED");
        assertThat(conflict.get("activeOrderId").asLong()).isEqualTo(firstOrderId);
        assertThat(conflict.get("orderNo").asText()).isEqualTo(firstOrderNo);
        assertThat(conflict.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(conflict.get("reporterName").asText()).isEqualTo(op01.getRealName());

        assertThat(count("SELECT COUNT(*) FROM rp_request")).isEqualTo(requestCount);
        assertThat(count("SELECT COUNT(*) FROM rp_work_order")).isEqualTo(orderCount);
    }

    @Test
    void submit_validatesDeviceState_deptScopeAndPayload() throws Exception {
        MvcResult stopped = submit(op01, repairBody(equipStopped, "设备已停用测试", "NORMAL", false, List.of()),
                status().isBadRequest());
        assertThat(readBody(stopped).get("message").asText()).contains("该设备已停用/报废，无法报修");

        submit(op01, repairBody(equipScrapped, "设备已报废测试", "NORMAL", false, List.of()),
                status().isBadRequest());

        // 跨车间
        submit(op02, repairBody(equipB1, "跨车间报修成功用例", "NORMAL", false, List.of()), status().isOk());
        MvcResult cross = submit(op01, repairBody(equipB1, "越权报修其他车间设备", "NORMAL", false, List.of()),
                status().isForbidden());
        assertThat(readBody(cross).get("code").asInt()).isEqualTo(403);

        // 设备不存在
        submit(op01, repairBody(9999999L, "不存在的设备", "NORMAL", false, List.of()), status().isNotFound());

        // 字段校验
        submit(op01, repairBody(equipA1, "   ", "NORMAL", false, List.of()), status().isBadRequest());
        submit(op01, repairBody(equipA1, "照片超过三张", "NORMAL", false,
                List.of("a", "b", "c", "d")), status().isBadRequest());

        // 角色：仅 OPERATOR（含主管）可报修
        submit(tech01, repairBody(equipA1, "技术员报修", "NORMAL", false, List.of()), status().isForbidden());
        submit(equip, repairBody(equipA1, "设备管理员报修", "NORMAL", false, List.of()), status().isForbidden());
        submit(supervisor, repairBody(equipA1, "主管报修成功", "NORMAL", false, List.of()), status().isOk());
    }

    @Test
    void submit_generatesSequentialDailyNumbers() throws Exception {
        scheduleToday(tech01);
        MvcResult first = submit(op01, repairBody(equipA1, "第一台设备故障", "NORMAL", false, List.of()),
                status().isOk());
        MvcResult second = submit(op01, repairBody(equipA2, "第二台设备故障", "NORMAL", false, List.of()),
                status().isOk());
        JsonNode d1 = readBody(first).get("data");
        JsonNode d2 = readBody(second).get("data");
        int reqSeq1 = Integer.parseInt(d1.get("requestNo").asText().substring(d1.get("requestNo").asText().length() - 4));
        int reqSeq2 = Integer.parseInt(d2.get("requestNo").asText().substring(d2.get("requestNo").asText().length() - 4));
        int ordSeq1 = Integer.parseInt(d1.get("orderNo").asText().substring(d1.get("orderNo").asText().length() - 4));
        int ordSeq2 = Integer.parseInt(d2.get("orderNo").asText().substring(d2.get("orderNo").asText().length() - 4));
        assertThat(reqSeq2).isEqualTo(reqSeq1 + 1);
        assertThat(ordSeq2).isEqualTo(ordSeq1 + 1);
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
