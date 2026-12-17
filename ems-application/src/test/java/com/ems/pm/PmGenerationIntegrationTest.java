package com.ems.pm;

import com.ems.common.enums.Role;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.support.CommitTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T61/T62 PM 到期扫描、幂等、四类跳过、顺延、逾期通知、手动触发生成与 PM 工单流转（AC-20）。
 * 使用真实提交（CommitTestSupport）以验证 afterCommit 通知与事务边界。
 */
class PmGenerationIntegrationTest extends CommitTestSupport {

    private SysDepartment dept;
    private EqCategory category;
    private EqLocation location;
    private EqEquipment equipment;
    private SysUser admin;
    private SysUser equip;
    private SysUser tech;
    private SysUser supervisor;

    @BeforeEach
    void setUp() {
        dept = createDept("PM生成车间");
        category = createCategory("PM生成分类", "PMC" + (System.nanoTime() % 10000));
        location = createLocation(0, 1, "PM生成位置");
        equipment = createEquipment("PM生成设备", category.getId(), location.getId(), dept.getId());
        admin = createUser("pmadmin", Role.ADMIN, null, false);
        equip = createUser("pmequip", Role.EQUIP_MANAGER, null, false);
        tech = createUser("pmtech", Role.TECHNICIAN, dept.getId(), false);
        supervisor = createUser("pmsup", Role.OPERATOR, dept.getId(), true);
        // 当天值班（PM 工单复用自动派工：负载优先 + 并列轮询）
        jdbcTemplate.update("INSERT INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, 'PM 测试值班', ?, NOW())", Date.valueOf(LocalDate.now()), tech.getId(), equip.getId());
    }

    // ------------------------------------------------------------------ helpers

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private long createPlan(String name, int cycleDays, LocalDate nextDueDate) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("equipmentId", equipment.getId());
        payload.put("name", name);
        payload.put("maintainItems", "更换润滑油、检查皮带张紧度、清理散热滤网");
        payload.put("cycleDays", cycleDays);
        payload.put("nextDueDate", nextDueDate.toString());
        payload.put("ownerId", tech.getId());
        MvcResult result = mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(payload)))
                .andExpect(status().isOk()).andReturn();
        return data(result).get("id").asLong();
    }

    private JsonNode runPmScan() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/jobs/pm-due-scan/run")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn();
        return data(result);
    }

    private JsonNode runOverdueSummary() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/jobs/pm-overdue-summary/run")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn();
        return data(result);
    }

    private MvcResult manualGenerate(long planId) throws Exception {
        return mockMvc.perform(post("/api/pm/plans/" + planId + "/generate")
                        .header("Authorization", bearer(equip)))
                .andReturn();
    }

    private String planStatus(long planId) {
        return jdbcTemplate.queryForObject("SELECT status FROM pm_plan WHERE id=?", String.class, planId);
    }

    private LocalDate planNextDue(long planId) {
        return jdbcTemplate.queryForObject("SELECT next_due_date FROM pm_plan WHERE id=?", LocalDate.class, planId);
    }

    private int countOrders(long planId) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_work_order WHERE pm_plan_id=?",
                Integer.class, planId);
        return count == null ? 0 : count;
    }

    private long latestOrderId(long planId) {
        Long id = jdbcTemplate.queryForObject("SELECT id FROM rp_work_order WHERE pm_plan_id=? ORDER BY id DESC LIMIT 1",
                Long.class, planId);
        return id == null ? 0L : id;
    }

    private void setEquipmentStatus(String status) {
        jdbcTemplate.update("UPDATE eq_equipment SET status=? WHERE id=?", status, equipment.getId());
    }

    private void createActiveFaultOrder() {
        long requestId = insertRequestRow(equipment.getId(), dept.getId(), supervisor.getId(), false,
                LocalDateTime.now().minusHours(1));
        long orderId = insertWorkOrderRow(requestId, equipment.getId(), dept.getId(), tech.getId(), "IN_PROGRESS",
                LocalDateTime.now().minusHours(1));
        insertLockRow(equipment.getId(), orderId, supervisor.getId());
    }

    private int messageCount(long receiverId, String msgType) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM nt_message WHERE receiver_id=? AND msg_type=?", Integer.class,
                receiverId, msgType);
        return count == null ? 0 : count;
    }

    // ------------------------------------------------------------------ tests

    @Test
    void dueScan_generatesPmOrder_advancesDueDate_andDispatchesToOnDutyTechnician() throws Exception {
        LocalDate today = LocalDate.now();
        long planId = createPlan("今日到期保养", 7, today);

        JsonNode result = runPmScan();
        assertThat(result.get("generated").asInt()).isEqualTo(1);

        Map<String, Object> order = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order WHERE pm_plan_id=?", planId);
        assertThat(order.get("order_type")).isEqualTo("PM");
        assertThat((String) order.get("order_no")).matches("PM-\\d{8}-\\d{4}");
        assertThat(order.get("request_id")).isNull();
        assertThat(order.get("status")).isEqualTo("ASSIGNED");
        assertThat(((Number) order.get("assignee_id")).longValue()).isEqualTo(tech.getId());
        assertThat(order.get("assigned_at")).isNotNull();

        // 设备锁与流转日志
        Integer lockCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id=? AND work_order_id=?",
                Integer.class, equipment.getId(), order.get("id"));
        assertThat(lockCount).isEqualTo(1);
        Integer createLogs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_work_order_log WHERE work_order_id=? AND action='CREATE'",
                Integer.class, order.get("id"));
        assertThat(createLogs).isEqualTo(1);

        // 计划顺延 7 天并记录生成结果
        assertThat(planNextDue(planId)).isEqualTo(today.plusDays(7));
        assertThat(jdbcTemplate.queryForObject("SELECT last_generated_date FROM pm_plan WHERE id=?",
                LocalDate.class, planId)).isEqualTo(today);
        assertThat(jdbcTemplate.queryForObject("SELECT skip_count FROM pm_plan WHERE id=?", Integer.class, planId))
                .isZero();
        Map<String, Object> genLog = jdbcTemplate.queryForMap(
                "SELECT * FROM pm_generation_log WHERE plan_id=? AND due_date=?", planId, Date.valueOf(today));
        assertThat(genLog.get("result")).isEqualTo("GENERATED");
        assertThat(((Number) genLog.get("work_order_id")).longValue())
                .isEqualTo(((Number) order.get("id")).longValue());

        // 被派技术员收到 PM 通知
        assertThat(messageCount(tech.getId(), "PM_ORDER_DISPATCHED")).isEqualTo(1);
        String content = jdbcTemplate.queryForObject(
                "SELECT content FROM nt_message WHERE receiver_id=? AND msg_type='PM_ORDER_DISPATCHED' LIMIT 1",
                String.class, tech.getId());
        assertThat(content).contains("预防性维护").contains((String) order.get("order_no"));

        // PM 工单不计入故障统计
        MvcResult stat = mockMvc.perform(get("/api/stat/fault").header("Authorization", bearer(equip))
                        .param("startDate", today.toString()).param("endDate", today.toString())
                        .param("dimension", "EQUIPMENT"))
                .andExpect(status().isOk()).andReturn();
        JsonNode statData = data(stat);
        // 设备未关闭 PM 工单（未 CLOSED）本就不计入；关闭后再验证见下方断言
        assertThat(statData.get("summary").get("faultCount").asInt()).isZero();
    }

    @Test
    void dueScan_isIdempotent_sameDueDateNeverGeneratesSecondOrder() throws Exception {
        LocalDate today = LocalDate.now();
        long planId = createPlan("幂等计划", 7, today);
        assertThat(runPmScan().get("generated").asInt()).isEqualTo(1);
        assertThat(countOrders(planId)).isEqualTo(1);

        // 重复触发：next_due_date 已顺延，不再生成
        JsonNode second = runPmScan();
        assertThat(second.get("generated").asInt()).isZero();
        assertThat(countOrders(planId)).isEqualTo(1);

        // 人为把 next_due_date 回拨到同一到期日 → 唯一索引/幂等记录兜底，静默跳过不报错
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("equipmentId", equipment.getId());
        update.put("name", "幂等计划");
        update.put("maintainItems", "更换润滑油、检查皮带张紧度、清理散热滤网");
        update.put("cycleDays", 7);
        update.put("nextDueDate", today.toString());
        update.put("ownerId", tech.getId());
        mockMvc.perform(put("/api/pm/plans/" + planId).header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(update)))
                .andExpect(status().isOk());
        JsonNode third = runPmScan();
        assertThat(third.get("generated").asInt()).isZero();
        assertThat(countOrders(planId)).isEqualTo(1);
        Integer logCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM pm_generation_log WHERE plan_id=?",
                Integer.class, planId);
        assertThat(logCount).isEqualTo(1);
    }

    @Test
    void unfinishedPmOrder_skipsAndMarksOverdue_summaryNotifiesEquipManager_closeClearsOverdue() throws Exception {
        LocalDate today = LocalDate.now();
        // 到期日为 7 天前，首轮扫描生成工单后 next_due_date = 今天，再次到期时上一期仍未关闭
        long planId = createPlan("上期未完成计划", 7, today.minusDays(7));
        assertThat(runPmScan().get("generated").asInt()).isEqualTo(1);
        assertThat(planNextDue(planId)).isEqualTo(today);
        long orderId = latestOrderId(planId);

        JsonNode second = runPmScan();
        assertThat(second.get("generated").asInt()).isZero();
        assertThat(second.get("skipped").asInt()).isEqualTo(1);
        assertThat(countOrders(planId)).isEqualTo(1);
        // 顺延一个周期并标记逾期
        assertThat(planNextDue(planId)).isEqualTo(today.plusDays(7));
        Map<String, Object> plan = jdbcTemplate.queryForMap("SELECT * FROM pm_plan WHERE id=?", planId);
        assertThat(((Number) plan.get("overdue")).intValue()).isEqualTo(1);
        assertThat(plan.get("overdue_since").toString()).isEqualTo(today.toString());
        assertThat(((Number) plan.get("skip_count")).intValue()).isEqualTo(1);
        String result = jdbcTemplate.queryForObject(
                "SELECT result FROM pm_generation_log WHERE plan_id=? AND due_date=?", String.class,
                planId, Date.valueOf(today));
        assertThat(result).isEqualTo("SKIPPED_UNFINISHED");

        // 每日 09:00 逾期汇总：设备管理员收到 1 条汇总通知
        int before = messageCount(equip.getId(), "PM_OVERDUE");
        JsonNode summary = runOverdueSummary();
        assertThat(summary.get("overdueCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(messageCount(equip.getId(), "PM_OVERDUE")).isEqualTo(before + 1);
        String overdueContent = jdbcTemplate.queryForObject(
                "SELECT content FROM nt_message WHERE receiver_id=? AND msg_type='PM_OVERDUE' ORDER BY id DESC LIMIT 1",
                String.class, equip.getId());
        assertThat(overdueContent).contains("PM生成设备").contains("上期未完成计划");

        // 技术员接单 → 报完成 → 设备管理员确认关闭 → 锁释放、设备运行中、计划逾期清除
        mockMvc.perform(post("/api/work-orders/" + orderId + "/accept").header("Authorization", bearer(tech)))
                .andExpect(status().isOk());
        Map<String, Object> completeBody = new LinkedHashMap<>();
        completeBody.put("faultCause", "按计划开展预防性维护作业");
        completeBody.put("repairAction", "完成润滑、紧固与滤网清理并试运行");
        completeBody.put("workHours", 1.5);
        mockMvc.perform(post("/api/work-orders/" + orderId + "/complete").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(completeBody)))
                .andExpect(status().isOk());
        // 生产主管无权确认 PM 工单
        MvcResult supConfirm = mockMvc.perform(post("/api/work-orders/" + orderId + "/confirm")
                        .header("Authorization", bearer(supervisor)))
                .andReturn();
        assertThat(supConfirm.getResponse().getStatus()).isEqualTo(403);
        mockMvc.perform(post("/api/work-orders/" + orderId + "/confirm").header("Authorization", bearer(equip)))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_work_order WHERE id=?", String.class, orderId))
                .isEqualTo("CLOSED");
        Integer locks = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id=?", Integer.class, equipment.getId());
        assertThat(locks).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id=?", String.class,
                equipment.getId())).isEqualTo("RUNNING");
        Map<String, Object> cleared = jdbcTemplate.queryForMap("SELECT * FROM pm_plan WHERE id=?", planId);
        assertThat(((Number) cleared.get("overdue")).intValue()).isZero();
        assertThat(cleared.get("overdue_since")).isNull();
    }

    @Test
    void occupiedByFaultOrder_skipsAndNotifiesEquipManager_andOverThreeSkipsNotifiesManualDecision() throws Exception {
        createActiveFaultOrder();
        LocalDate today = LocalDate.now();
        long planId = createPlan("占用顺延计划", 7, today);

        int before = messageCount(equip.getId(), "PM_SKIPPED");
        JsonNode first = runPmScan();
        assertThat(first.get("generated").asInt()).isZero();
        assertThat(first.get("skipped").asInt()).isEqualTo(1);
        assertThat(countOrders(planId)).isZero();
        assertThat(planNextDue(planId)).isEqualTo(today.plusDays(7));
        assertThat(jdbcTemplate.queryForObject("SELECT skip_count FROM pm_plan WHERE id=?", Integer.class, planId))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT result FROM pm_generation_log WHERE plan_id=? AND due_date=?", String.class,
                planId, Date.valueOf(today))).isEqualTo("SKIPPED_OCCUPIED");
        assertThat(messageCount(equip.getId(), "PM_SKIPPED")).isEqualTo(before + 1);
        String skipMessage = jdbcTemplate.queryForObject(
                "SELECT content FROM nt_message WHERE receiver_id=? AND msg_type='PM_SKIPPED' ORDER BY id DESC LIMIT 1",
                String.class, equip.getId());
        assertThat(skipMessage).contains("PM生成设备").contains("已顺延");

        // 连续顺延超过 3 个周期：模拟下一期到期（到期日推进到昨日以避开今日已记录的唯一键），
        // skip_count 3 → 4，追加人工决策通知
        jdbcTemplate.update("UPDATE pm_plan SET skip_count=3, next_due_date=? WHERE id=?",
                Date.valueOf(today.minusDays(1)), planId);
        int beforeSecond = messageCount(equip.getId(), "PM_SKIPPED");
        JsonNode fourth = runPmScan();
        assertThat(fourth.get("generated").asInt()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT skip_count FROM pm_plan WHERE id=?", Integer.class, planId))
                .isEqualTo(4);
        assertThat(messageCount(equip.getId(), "PM_SKIPPED")).isEqualTo(beforeSecond + 2);
        String decision = jdbcTemplate.queryForObject(
                "SELECT content FROM nt_message WHERE receiver_id=? AND msg_type='PM_SKIPPED' ORDER BY id DESC LIMIT 1",
                String.class, equip.getId());
        assertThat(decision).contains("人工决策");
    }

    @Test
    void deviceUnavailable_suspendsPlanWithoutGenerating_andRecoverResumesGenerating() throws Exception {
        LocalDate today = LocalDate.now();
        long planId = createPlan("设备不可用计划", 7, today);

        mockMvc.perform(put("/api/equipments/" + equipment.getId() + "/status")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("targetStatus", "STOPPED", "remark", "大修"))))
                .andExpect(status().isOk());
        assertThat(planStatus(planId)).isEqualTo("SUSPENDED");

        JsonNode suspendedScan = runPmScan();
        assertThat(suspendedScan.get("generated").asInt()).isZero();
        assertThat(suspendedScan.get("suspended").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(countOrders(planId)).isZero();
        assertThat(planNextDue(planId)).isEqualTo(today);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT result FROM pm_generation_log WHERE plan_id=? AND due_date=?", String.class,
                planId, Date.valueOf(today))).isEqualTo("SKIPPED_DEVICE_UNAVAILABLE");

        // 重新启用（恢复运行）→ 计划自动恢复，到期日不变；扫描后正常生成并顺延
        mockMvc.perform(put("/api/equipments/" + equipment.getId() + "/status")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("targetStatus", "RUNNING"))))
                .andExpect(status().isOk());
        assertThat(planStatus(planId)).isEqualTo("ACTIVE");
        assertThat(planNextDue(planId)).isEqualTo(today);

        JsonNode recovered = runPmScan();
        assertThat(recovered.get("generated").asInt()).isEqualTo(1);
        assertThat(countOrders(planId)).isEqualTo(1);
        assertThat(planNextDue(planId)).isEqualTo(today.plusDays(7));
    }

    @Test
    void manualGenerate_createsOrderAdvancesByCycle_andValidatesPreconditions() throws Exception {
        LocalDate today = LocalDate.now();
        long planId = createPlan("手动生成计划", 7, today.plusDays(3));

        // 操作员/技术员无权手动触发
        mockMvc.perform(post("/api/pm/plans/" + planId + "/generate").header("Authorization", bearer(supervisor)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/pm/plans/" + planId + "/generate").header("Authorization", bearer(tech)))
                .andExpect(status().isForbidden());

        MvcResult generated = manualGenerate(planId);
        assertThat(generated.getResponse().getStatus()).isEqualTo(200);
        JsonNode data = data(generated);
        assertThat(data.get("orderNo").asText()).matches("PM-\\d{8}-\\d{4}");
        assertThat(data.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(data.get("assigneeId").asLong()).isEqualTo(tech.getId());
        assertThat(data.get("nextDueDate").asText()).isEqualTo(today.plusDays(10).toString());
        assertThat(planNextDue(planId)).isEqualTo(today.plusDays(10));
        assertThat(countOrders(planId)).isEqualTo(1);

        // 存在未关闭 PM 工单 → 拒绝
        MvcResult unfinished = manualGenerate(planId);
        assertThat(unfinished.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(unfinished).get("message").asText()).isEqualTo("该计划存在未关闭的 PM 工单，无法手动生成");

        // 停用计划不可手动生成（先取消当前 PM 工单）
        long orderId = latestOrderId(planId);
        mockMvc.perform(post("/api/work-orders/" + orderId + "/cancel").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "调整维护安排"))))
                .andExpect(status().isOk());
        // 取消 PM 工单：到期日不回退
        assertThat(planNextDue(planId)).isEqualTo(today.plusDays(10));
        mockMvc.perform(put("/api/pm/plans/" + planId + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", "DISABLED"))))
                .andExpect(status().isOk());
        MvcResult disabled = manualGenerate(planId);
        assertThat(disabled.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(disabled).get("message").asText()).isEqualTo("仅启用状态的计划可手动生成");

        // 设备存在活动故障工单 → 拒绝（用另一台设备的新计划）
        EqEquipment equipment2 = createEquipment("PM生成设备二", category.getId(), location.getId(), dept.getId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("equipmentId", equipment2.getId());
        payload.put("name", "占用设备计划");
        payload.put("maintainItems", "检查主轴与润滑系统");
        payload.put("cycleDays", 7);
        payload.put("nextDueDate", today.plusDays(2).toString());
        long plan2 = data(mockMvc.perform(post("/api/pm/plans").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(payload)))
                .andExpect(status().isOk()).andReturn()).get("id").asLong();
        long req2 = insertRequestRow(equipment2.getId(), dept.getId(), supervisor.getId(), false,
                LocalDateTime.now().minusMinutes(30));
        long order2 = insertWorkOrderRow(req2, equipment2.getId(), dept.getId(), tech.getId(), "IN_PROGRESS",
                LocalDateTime.now().minusMinutes(30));
        insertLockRow(equipment2.getId(), order2, supervisor.getId());
        MvcResult occupied = manualGenerate(plan2);
        assertThat(occupied.getResponse().getStatus()).isEqualTo(400);
        assertThat(body(occupied).get("message").asText()).isEqualTo("该设备存在活动工单，无法生成 PM 工单");
    }

    @Test
    void disabledPlan_doesNotGenerateByScan_existingPmOrderStillClosable() throws Exception {
        LocalDate today = LocalDate.now();
        long planId = createPlan("停用计划", 7, today);
        assertThat(runPmScan().get("generated").asInt()).isEqualTo(1);
        long orderId = latestOrderId(planId);

        // 停用计划后不再生成新工单，但不影响已生成未关闭工单流转至关闭
        mockMvc.perform(put("/api/pm/plans/" + planId + "/status").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("status", "DISABLED"))))
                .andExpect(status().isOk());
        jdbcTemplate.update("UPDATE pm_plan SET next_due_date=? WHERE id=?", Date.valueOf(today), planId);
        JsonNode scan = runPmScan();
        assertThat(scan.get("generated").asInt()).isZero();
        assertThat(countOrders(planId)).isEqualTo(1);

        mockMvc.perform(post("/api/work-orders/" + orderId + "/accept").header("Authorization", bearer(tech)))
                .andExpect(status().isOk());
        Map<String, Object> completeBody = new LinkedHashMap<>();
        completeBody.put("faultCause", "按计划开展预防性维护作业");
        completeBody.put("repairAction", "完成润滑、紧固与滤网清理并试运行");
        completeBody.put("workHours", 1.0);
        mockMvc.perform(post("/api/work-orders/" + orderId + "/complete").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(completeBody)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/" + orderId + "/confirm").header("Authorization", bearer(equip)))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_work_order WHERE id=?", String.class, orderId))
                .isEqualTo("CLOSED");
        assertThat(planStatus(planId)).isEqualTo("DISABLED");
        // 停用期间人为回拨到期的计划：扫描不生成新工单，到期日保持不回退（本轮扫描未改动）
        assertThat(planNextDue(planId)).isEqualTo(today);

        // 已关闭的 PM 工单仍不计入故障统计
        MvcResult stat = mockMvc.perform(get("/api/stat/fault").header("Authorization", bearer(equip))
                        .param("startDate", today.toString()).param("endDate", today.toString())
                        .param("dimension", "EQUIPMENT"))
                .andExpect(status().isOk()).andReturn();
        JsonNode rows = data(stat).get("rows");
        for (JsonNode row : rows) {
            if (row.get("dimensionId").asLong() == equipment.getId()) {
                assertThat(row.get("faultCount").asInt()).isZero();
            }
        }
    }
}
