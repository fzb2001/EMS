package com.ems.repair;

import com.ems.common.enums.Role;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.support.CommitTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T22/T23 事务提交后行为：afterCommit 通知发送、并发提交同一设备只成功一张工单。
 */
class RepairCommitIntegrationTest extends CommitTestSupport {

    private SysUser equip;
    private SysUser tech01;
    private SysUser tech02;
    private SysUser op01;
    private EqEquipment eq1;
    private EqEquipment eq2;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", LocalDate.now());
        SysDepartment dept = createDept("提交测试车间");
        EqLocation plant = createLocation(0, 1, "测试厂区");
        EqLocation ws = createLocation(plant.getId(), 2, "测试车间");
        EqLocation line = createLocation(ws.getId(), 3, "测试产线");
        EqCategory category = createCategory("测试分类", unique("C"));
        equip = createUser("equip", Role.EQUIP_MANAGER, null, false);
        tech01 = createUser("tech01", Role.TECHNICIAN, dept.getId(), false);
        tech02 = createUser("tech02", Role.TECHNICIAN, dept.getId(), false);
        op01 = createUser("op01", Role.OPERATOR, dept.getId(), false);
        eq1 = createEquipment("提交测试设备一", category.getId(), line.getId(), dept.getId());
        eq2 = createEquipment("提交测试设备二", category.getId(), line.getId(), dept.getId());
        jdbcTemplate.update("UPDATE eq_equipment SET name = ? WHERE id = ?", unique("设备"), eq1.getId());
    }

    private void scheduleToday(SysUser... techs) {
        for (SysUser tech : techs) {
            jdbcTemplate.update("INSERT INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                    + "VALUES (?, ?, NULL, ?, NOW())", LocalDate.now(), tech.getId(), equip.getId());
        }
    }

    private Map<String, Object> repairBody(long equipmentId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("equipmentId", equipmentId);
        body.put("faultDesc", "提交测试故障描述");
        body.put("priority", "NORMAL");
        body.put("isDowntime", true);
        body.put("photos", List.of());
        return body;
    }

    private MvcResult submit(SysUser user, long equipmentId,
                             org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        return mockMvc.perform(post("/api/repairs").header("Authorization", bearer(user))
                        .contentType(MediaType.APPLICATION_JSON).content(json(repairBody(equipmentId))))
                .andExpect(expected)
                .andReturn();
    }

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private int messageCount(long receiverId, String msgType) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM nt_message WHERE receiver_id = ? AND msg_type = ?",
                Integer.class, receiverId, msgType);
        return count == null ? 0 : count;
    }

    @Test
    void submit_notifiesAssignedTechnician_afterCommit() throws Exception {
        scheduleToday(tech01);
        MvcResult result = submit(op01, eq1.getId(), status().isOk());
        JsonNode data = bodyOf(result).get("data");
        long workOrderId = data.get("workOrderId").asLong();
        String orderNo = data.get("orderNo").asText();

        List<Map<String, Object>> messages = jdbcTemplate.queryForList(
                "SELECT * FROM nt_message WHERE receiver_id = ?", tech01.getId());
        assertThat(messages).hasSize(1);
        Map<String, Object> msg = messages.get(0);
        assertThat(msg.get("msg_type")).isEqualTo("ORDER_DISPATCHED");
        assertThat(msg.get("title")).isEqualTo("新的派工单");
        assertThat(String.valueOf(msg.get("content")))
                .contains(String.valueOf(jdbcTemplate.queryForObject(
                        "SELECT name FROM eq_equipment WHERE id = ?", String.class, eq1.getId())))
                .contains(orderNo);
        assertThat(msg.get("ref_type")).isEqualTo("WORK_ORDER");
        assertThat(((Number) msg.get("ref_id")).longValue()).isEqualTo(workOrderId);
        assertThat(((Number) msg.get("is_read")).intValue()).isZero();
    }

    @Test
    void submit_withoutSchedule_notifiesAllEquipManagers() throws Exception {
        MvcResult result = submit(op01, eq1.getId(), status().isOk());
        JsonNode data = bodyOf(result).get("data");
        assertThat(data.get("status").asText()).isEqualTo("PENDING");

        List<Map<String, Object>> messages = jdbcTemplate.queryForList(
                "SELECT * FROM nt_message WHERE receiver_id = ?", equip.getId());
        assertThat(messages).hasSize(1);
        Map<String, Object> msg = messages.get(0);
        assertThat(msg.get("msg_type")).isEqualTo("ORDER_PENDING_DISPATCH");
        assertThat(String.valueOf(msg.get("content"))).contains("今日无值班人员");
        assertThat(msg.get("ref_type")).isEqualTo("WORK_ORDER");
        assertThat(messageCount(tech01.getId(), "ORDER_DISPATCHED")).isZero();
    }

    @Test
    void submit_occupied409_createsNothingAndSendsNoExtraNotification() throws Exception {
        scheduleToday(tech01);
        submit(op01, eq1.getId(), status().isOk());
        int messagesBefore = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM nt_message", Integer.class);
        int ordersBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_work_order WHERE equipment_id = ?", Integer.class, eq1.getId());
        int requestsBefore = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_request WHERE equipment_id = ?", Integer.class, eq1.getId());

        MvcResult conflict = submit(op01, eq1.getId(), status().isConflict());
        assertThat(bodyOf(conflict).get("message").asText()).contains("该设备已有报修在处理中");

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM nt_message", Integer.class))
                .isEqualTo(messagesBefore);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_work_order WHERE equipment_id = ?", Integer.class, eq1.getId()))
                .isEqualTo(ordersBefore);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_request WHERE equipment_id = ?", Integer.class, eq1.getId()))
                .isEqualTo(requestsBefore);
    }

    @Test
    void manualAssignAndReassign_notifyTechnicians_afterCommit_andDoNotTouchCursor() throws Exception {
        // 当天无排班 → 报修后 PENDING，便于走人工派工
        MvcResult submitted = submit(op01, eq1.getId(), status().isOk());
        long orderId = bodyOf(submitted).get("data").get("workOrderId").asLong();
        assertThat(bodyOf(submitted).get("data").get("status").asText()).isEqualTo("PENDING");

        Map<String, Object> assignBody = new LinkedHashMap<>();
        assignBody.put("assigneeId", tech01.getId());
        assignBody.put("remark", "人工调度");
        mockMvc.perform(post("/api/work-orders/" + orderId + "/assign")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(assignBody)))
                .andExpect(status().isOk());
        assertThat(messageCount(tech01.getId(), "ORDER_DISPATCHED")).isEqualTo(1);
        Integer cursorCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sch_dispatch_cursor WHERE duty_date = ?", Integer.class, LocalDate.now());
        assertThat(cursorCount).isZero();
        Timestamp assignedAt = jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id = ?", Timestamp.class, orderId);

        Map<String, Object> reassignBody = new LinkedHashMap<>();
        reassignBody.put("assigneeId", tech02.getId());
        reassignBody.put("remark", "转派");
        mockMvc.perform(post("/api/work-orders/" + orderId + "/reassign")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(reassignBody)))
                .andExpect(status().isOk());
        assertThat(messageCount(tech02.getId(), "ORDER_REASSIGNED")).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id = ?", Timestamp.class, orderId)).isEqualTo(assignedAt);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sch_dispatch_cursor WHERE duty_date = ?", Integer.class, LocalDate.now())).isZero();
    }

    @Test
    void concurrentSubmitSameEquipment_onlyOneSucceeds() throws Exception {
        scheduleToday(tech01, tech02);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(5, TimeUnit.SECONDS);
                    return mockMvc.perform(post("/api/repairs").header("Authorization", bearer(op01))
                                    .contentType(MediaType.APPLICATION_JSON).content(json(repairBody(eq1.getId()))))
                            .andReturn();
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            List<Integer> codes = new java.util.ArrayList<>();
            List<String> bodies = new java.util.ArrayList<>();
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(20, TimeUnit.SECONDS);
                codes.add(result.getResponse().getStatus());
                bodies.add(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
            }
            assertThat(codes).as("responses: " + bodies).containsExactlyInAnyOrder(200, 409);
            String conflictBody = bodies.get(codes.indexOf(409));
            assertThat(objectMapper.readTree(conflictBody).get("message").asText())
                    .contains("该设备已有报修在处理中");
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_work_order WHERE equipment_id = ?", Integer.class, eq1.getId()))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_request WHERE equipment_id = ?", Integer.class, eq1.getId()))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?", Integer.class, eq1.getId()))
                .isEqualTo(1);
        assertThat(messageCount(tech01.getId(), "ORDER_DISPATCHED")
                + messageCount(tech02.getId(), "ORDER_DISPATCHED")).isEqualTo(1);
    }
}
