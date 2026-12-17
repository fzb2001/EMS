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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T36/T37 报完成校验与停机时长、确认关闭与驳回（含锁释放、设备重算、补充报修失效、提交后通知）。
 */
class WorkOrderExecutionIntegrationTest extends CommitTestSupport {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private SysDepartment dept1;
    private SysDepartment dept2;
    private SysUser equip;
    private SysUser sup01;
    private SysUser sup2;
    private SysUser op01;
    private SysUser tech01;
    private SysUser tech02;
    private EqEquipment eq1;
    private EqEquipment eq2;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", LocalDate.now());
        dept1 = createDept("执行测试一车间");
        dept2 = createDept("执行测试二车间");
        EqLocation plant = createLocation(0, 1, "执行测试厂区");
        EqLocation ws = createLocation(plant.getId(), 2, "执行测试车间");
        EqLocation line = createLocation(ws.getId(), 3, "执行测试产线");
        EqCategory category = createCategory("执行测试分类", unique("C"));
        equip = createUser("equip_ex", Role.EQUIP_MANAGER, null, false);
        sup01 = createUser("sup01", Role.OPERATOR, dept1.getId(), true);
        sup2 = createUser("sup02", Role.OPERATOR, dept2.getId(), true);
        op01 = createUser("op01", Role.OPERATOR, dept1.getId(), false);
        tech01 = createUser("tech01", Role.TECHNICIAN, dept1.getId(), false);
        tech02 = createUser("tech02", Role.TECHNICIAN, dept2.getId(), false);
        eq1 = createEquipment("执行测试设备一", category.getId(), line.getId(), dept1.getId());
        eq2 = createEquipment("执行测试设备二", category.getId(), line.getId(), dept2.getId());
    }

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private record Flow(long requestId, long orderId, String orderNo, String requestNo) {
    }

    private Flow createInProgressOrder(EqEquipment equipment, SysUser reporter, SysUser tech, boolean downtime)
            throws Exception {
        jdbcTemplate.update("INSERT IGNORE INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, NULL, ?, NOW())", LocalDate.now(), tech.getId(), equip.getId());
        Map<String, Object> repair = new LinkedHashMap<>();
        repair.put("equipmentId", equipment.getId());
        repair.put("faultDesc", "执行测试故障描述");
        repair.put("priority", "NORMAL");
        repair.put("isDowntime", downtime);
        repair.put("photos", List.of());
        MvcResult submitted = mockMvc.perform(post("/api/repairs").header("Authorization", bearer(reporter))
                        .contentType(MediaType.APPLICATION_JSON).content(json(repair)))
                .andExpect(status().isOk()).andReturn();
        JsonNode data = bodyOf(submitted).get("data");
        long orderId = data.get("workOrderId").asLong();
        // 若自动派工给其他值班技术员，人工转派给目标技术员以保证归属确定
        Long assignee = jdbcTemplate.queryForObject("SELECT assignee_id FROM rp_work_order WHERE id = ?",
                Long.class, orderId);
        if (!java.util.Objects.equals(assignee, tech.getId())) {
            mockMvc.perform(post("/api/work-orders/" + orderId + "/reassign")
                            .header("Authorization", bearer(equip))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("assigneeId", tech.getId(), "remark", "测试转派"))))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/work-orders/" + orderId + "/accept").header("Authorization", bearer(tech)))
                .andExpect(status().isOk());
        return new Flow(data.get("requestId").asLong(), orderId, data.get("orderNo").asText(),
                data.get("requestNo").asText());
    }

    private Map<String, Object> completeBody(String faultCause, String repairAction, Object workHours,
                                             String recoveryTime) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("faultCause", faultCause);
        body.put("repairAction", repairAction);
        body.put("workHours", workHours);
        if (recoveryTime != null) {
            body.put("recoveryTime", recoveryTime);
        }
        return body;
    }

    private MvcResult complete(SysUser tech, long orderId, Map<String, Object> body,
                               org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        return mockMvc.perform(post("/api/work-orders/" + orderId + "/complete")
                        .header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(expected).andReturn();
    }

    private int messageCount(long receiverId, String msgType) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM nt_message WHERE receiver_id = ? AND msg_type = ?",
                Integer.class, receiverId, msgType);
        return count == null ? 0 : count;
    }

    private List<Map<String, Object>> messagesOf(long receiverId) {
        return jdbcTemplate.queryForList("SELECT * FROM nt_message WHERE receiver_id = ? ORDER BY id ASC",
                receiverId);
    }

    @Test
    void complete_success_setsWaitingConfirm_calculatesDowntime_andNotifiesConfirmersAfterCommit() throws Exception {
        Flow flow = createInProgressOrder(eq1, op01, tech01, true);
        LocalDateTime start = LocalDateTime.now().minusHours(3).withNano(0);
        LocalDateTime recovery = start.plusMinutes(150);
        jdbcTemplate.update("UPDATE rp_request SET downtime_start = ? WHERE id = ?",
                Timestamp.valueOf(start), flow.requestId());
        Timestamp acceptedAt = jdbcTemplate.queryForObject(
                "SELECT accepted_at FROM rp_work_order WHERE id = ?", Timestamp.class, flow.orderId());
        Timestamp assignedAt = jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id = ?", Timestamp.class, flow.orderId());

        MvcResult result = complete(tech01, flow.orderId(),
                completeBody("主轴前轴承磨损导致异响", "更换主轴前轴承并试运行 30 分钟", 2.5, FMT.format(recovery)),
                status().isOk());
        JsonNode data = bodyOf(result).get("data");
        assertThat(data.get("status").asText()).isEqualTo("WAITING_CONFIRM");
        assertThat(data.get("statusLabel").asText()).isEqualTo("待确认");
        assertThat(data.get("orderNo").asText()).isEqualTo(flow.orderNo());

        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("status")).isEqualTo("WAITING_CONFIRM");
        assertThat(order.get("fault_cause")).isEqualTo("主轴前轴承磨损导致异响");
        assertThat(order.get("repair_action")).isEqualTo("更换主轴前轴承并试运行 30 分钟");
        assertThat(new java.math.BigDecimal(order.get("work_hours").toString())).isEqualByComparingTo("2.5");
        assertThat(order.get("downtime_minutes")).isEqualTo(150);
        assertThat(order.get("completed_at")).isNotNull();
        Timestamp acceptedAfter = jdbcTemplate.queryForObject(
                "SELECT accepted_at FROM rp_work_order WHERE id = ?", Timestamp.class, flow.orderId());
        Timestamp assignedAfter = jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id = ?", Timestamp.class, flow.orderId());
        assertThat(acceptedAfter).isEqualTo(acceptedAt);
        assertThat(assignedAfter).isEqualTo(assignedAt);

        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("COMPLETE");
        assertThat(log.get("from_status")).isEqualTo("IN_PROGRESS");
        assertThat(log.get("to_status")).isEqualTo("WAITING_CONFIRM");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(tech01.getId());

        // 确认人：本车间主管 + 设备管理员收到待确认通知；跨车间主管不收
        assertThat(messageCount(sup01.getId(), "ORDER_WAIT_CONFIRM")).isEqualTo(1);
        assertThat(messageCount(equip.getId(), "ORDER_WAIT_CONFIRM")).isEqualTo(1);
        assertThat(messageCount(sup2.getId(), "ORDER_WAIT_CONFIRM")).isZero();
        Map<String, Object> msg = messagesOf(sup01.getId()).get(0);
        assertThat(msg.get("title")).isEqualTo("工单待确认");
        assertThat(String.valueOf(msg.get("content"))).contains(flow.orderNo()).contains(eq1.getName());
        assertThat(msg.get("ref_type")).isEqualTo("WORK_ORDER");
        assertThat(((Number) msg.get("ref_id")).longValue()).isEqualTo(flow.orderId());
    }

    @Test
    void complete_withoutDowntime_ignoresRecoveryTime_andSetsDowntimeMinutesNull() throws Exception {
        // 未勾选停机报修 → 设备状态保持 RUNNING
        Flow flow = createInProgressOrder(eq2, sup2, tech02, false);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id = ?", String.class,
                eq2.getId())).isEqualTo("RUNNING");
        MvcResult result = complete(tech02, flow.orderId(),
                completeBody("电机接线松动", "重新紧固接线端子并测试", 1.0, FMT.format(LocalDateTime.now())),
                status().isOk());
        assertThat(bodyOf(result).get("data").get("status").asText()).isEqualTo("WAITING_CONFIRM");
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("recovery_time")).isNull();
        assertThat(order.get("downtime_minutes")).isNull();
    }

    @Test
    void complete_validationRules_rejectInvalidPayload_keepingStatusInProgress() throws Exception {
        Flow flow = createInProgressOrder(eq1, op01, tech01, true);
        LocalDateTime start = LocalDateTime.now().minusHours(2).withNano(0);
        jdbcTemplate.update("UPDATE rp_request SET downtime_start = ? WHERE id = ?",
                Timestamp.valueOf(start), flow.requestId());
        String validRecovery = FMT.format(LocalDateTime.now().minusMinutes(10));

        MvcResult shortCause = complete(tech01, flow.orderId(),
                completeBody("异响", "更换轴承并试运行", 1.0, validRecovery), status().isBadRequest());
        assertThat(bodyOf(shortCause).get("message").asText()).isEqualTo("故障原因不能少于 5 个字符");
        MvcResult shortAction = complete(tech01, flow.orderId(),
                completeBody("主轴轴承磨损导致异响", "修好", 1.0, validRecovery), status().isBadRequest());
        assertThat(bodyOf(shortAction).get("message").asText()).isEqualTo("处理措施不能少于 5 个字符");

        for (Object badHours : new Object[]{null, 0, -1, 721}) {
            MvcResult bad = complete(tech01, flow.orderId(),
                    completeBody("主轴轴承磨损导致异响", "更换主轴前轴承并试运行", badHours, validRecovery),
                    status().isBadRequest());
            assertThat(bodyOf(bad).get("message").asText()).isEqualTo("工时必须大于 0 且不超过 720 小时");
        }
        MvcResult noRecovery = complete(tech01, flow.orderId(),
                completeBody("主轴轴承磨损导致异响", "更换主轴前轴承并试运行", 1.0, null), status().isBadRequest());
        assertThat(bodyOf(noRecovery).get("message").asText()).isEqualTo("请填写设备恢复时间");
        MvcResult beforeStart = complete(tech01, flow.orderId(),
                completeBody("主轴轴承磨损导致异响", "更换主轴前轴承并试运行", 1.0,
                        FMT.format(start.minusMinutes(1))), status().isBadRequest());
        assertThat(bodyOf(beforeStart).get("message").asText()).isEqualTo("恢复时间不能早于停机开始时间");
        MvcResult future = complete(tech01, flow.orderId(),
                completeBody("主轴轴承磨损导致异响", "更换主轴前轴承并试运行", 1.0,
                        FMT.format(LocalDateTime.now().plusMinutes(10))), status().isBadRequest());
        assertThat(bodyOf(future).get("message").asText()).isEqualTo("恢复时间不能晚于当前时间");

        // 非本人技术员
        MvcResult otherTech = complete(tech02, flow.orderId(),
                completeBody("主轴轴承磨损导致异响", "更换主轴前轴承并试运行", 1.0, validRecovery),
                status().isForbidden());
        assertThat(bodyOf(otherTech).get("message").asText()).isEqualTo("无权操作他人的工单");

        // 状态仍为维修中，无完成字段写入
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("status")).isEqualTo("IN_PROGRESS");
        assertThat(order.get("fault_cause")).isNull();
        assertThat(order.get("completed_at")).isNull();

        // 已派工状态报完成 → 400 状态提示
        Flow assignedFlow = createAssignedOrder(eq2, sup2, tech02);
        MvcResult wrongState = complete(tech02, assignedFlow.orderId(),
                completeBody("主轴轴承磨损导致异响", "更换主轴前轴承并试运行", 1.0, null), status().isBadRequest());
        assertThat(bodyOf(wrongState).get("message").asText()).isEqualTo("当前工单状态为「已派工」，无法执行「报完成」");
    }

    private Flow createAssignedOrder(EqEquipment equipment, SysUser reporter, SysUser tech) throws Exception {
        jdbcTemplate.update("INSERT IGNORE INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, NULL, ?, NOW())", LocalDate.now(), tech.getId(), equip.getId());
        Map<String, Object> repair = new LinkedHashMap<>();
        repair.put("equipmentId", equipment.getId());
        repair.put("faultDesc", "执行测试分配故障");
        repair.put("priority", "NORMAL");
        repair.put("isDowntime", false);
        repair.put("photos", List.of());
        MvcResult submitted = mockMvc.perform(post("/api/repairs").header("Authorization", bearer(reporter))
                        .contentType(MediaType.APPLICATION_JSON).content(json(repair)))
                .andExpect(status().isOk()).andReturn();
        JsonNode data = bodyOf(submitted).get("data");
        return new Flow(data.get("requestId").asLong(), data.get("workOrderId").asLong(),
                data.get("orderNo").asText(), data.get("requestNo").asText());
    }

    private long toWaitingConfirm(Flow flow, SysUser tech, boolean downtime) throws Exception {
        if (downtime) {
            jdbcTemplate.update("UPDATE rp_request SET downtime_start = ? WHERE id = ?",
                    Timestamp.valueOf(LocalDateTime.now().minusHours(1).withNano(0)), flow.requestId());
        }
        String recovery = downtime ? FMT.format(LocalDateTime.now().minusMinutes(30)) : null;
        complete(tech, flow.orderId(), completeBody("主轴前轴承磨损导致异响", "更换主轴前轴承并试运行", 2.0, recovery),
                status().isOk());
        return flow.orderId();
    }

    private long insertSupplement(Flow flow, SysUser applicant, String status, String noSuffix) {
        String no = "BC-T-" + unique(noSuffix);
        jdbcTemplate.update("INSERT INTO rp_supplement (supplement_no, request_id, work_order_id, equipment_id, "
                        + "dept_id, applicant_id, supplement_desc, status, is_proxy, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, '补充发现联轴器裂纹', ?, 0, NOW())",
                no, flow.requestId(), flow.orderId(), eq1.getId(), dept1.getId(), applicant.getId(), status);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    @Test
    void confirm_closesOrder_releasesLock_restoresEquipment_invalidatesPendingSupplements_andNotifiesAfterCommit()
            throws Exception {
        Flow flow = createInProgressOrder(eq1, op01, tech01, true);
        toWaitingConfirm(flow, tech01, true);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id = ?", String.class,
                eq1.getId())).isEqualTo("MAINTENANCE");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isEqualTo(1);

        long pendingId = insertSupplement(flow, sup2, "PENDING_APPROVAL", "pending");
        long mergedId = insertSupplement(flow, sup2, "MERGED", "merged");
        // 设备此前被标记人工保持维修，确认后应清除并恢复运行（manual_maintenance 置 0）
        jdbcTemplate.update("UPDATE eq_equipment SET manual_maintenance = 1 WHERE id = ?", eq1.getId());

        MvcResult result = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(sup01))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("remark", "修复确认"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"))
                .andExpect(jsonPath("$.data.statusLabel").value("已关闭"))
                .andReturn();
        assertThat(bodyOf(result).get("data").get("orderNo").asText()).isEqualTo(flow.orderNo());

        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("status")).isEqualTo("CLOSED");
        assertThat(order.get("confirmed_at")).isNotNull();
        assertThat(order.get("closed_at")).isNotNull();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isZero();
        Map<String, Object> equipment = jdbcTemplate.queryForMap("SELECT * FROM eq_equipment WHERE id = ?",
                eq1.getId());
        assertThat(equipment.get("status")).isEqualTo("RUNNING");
        assertThat(((Number) equipment.get("manual_maintenance")).intValue()).isZero();

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_supplement WHERE id = ?", String.class,
                pendingId)).isEqualTo("INVALID");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_supplement WHERE id = ?", String.class,
                mergedId)).isEqualTo("MERGED");

        // 报修人收到关闭通知
        List<Map<String, Object>> reporterMsgs = messagesOf(op01.getId()).stream()
                .filter(m -> "ORDER_CLOSED".equals(m.get("msg_type"))).toList();
        assertThat(reporterMsgs).hasSize(1);
        assertThat(reporterMsgs.get(0).get("title")).isEqualTo("工单已关闭");
        assertThat(String.valueOf(reporterMsgs.get(0).get("content")))
                .contains(eq1.getName()).contains(flow.orderNo());
        assertThat(reporterMsgs.get(0).get("ref_type")).isEqualTo("WORK_ORDER");

        // 待同意补充报修的申请人收到失效通知
        List<Map<String, Object>> applicantMsgs = messagesOf(sup2.getId()).stream()
                .filter(m -> "SUPPLEMENT".equals(m.get("ref_type"))
                        && ((Number) m.get("ref_id")).longValue() == pendingId).toList();
        assertThat(applicantMsgs).hasSize(1);
        assertThat(applicantMsgs.get(0).get("title")).isEqualTo("补充报修已失效");
        assertThat(String.valueOf(applicantMsgs.get(0).get("content"))).contains("已失效");

        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("CONFIRM");
        assertThat(log.get("from_status")).isEqualTo("WAITING_CONFIRM");
        assertThat(log.get("to_status")).isEqualTo("CLOSED");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(sup01.getId());

        // 已关闭后再次确认 → 400 状态不可流转
        MvcResult again = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(sup01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(again).get("message").asText()).isEqualTo("当前工单状态为「已关闭」，无法执行「确认关闭」");
    }

    @Test
    void confirm_permissionsAndStateGuards() throws Exception {
        Flow flow = createInProgressOrder(eq1, op01, tech01, true);
        // 维修中直接确认 → 400
        MvcResult wrongState = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(sup01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(wrongState).get("message").asText()).isEqualTo("当前工单状态为「维修中」，无法执行「确认关闭」");

        toWaitingConfirm(flow, tech01, true);
        // 跨车间主管 → 403
        MvcResult crossDept = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(sup2))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(crossDept).get("message").asText()).isEqualTo("无权确认其他车间的工单");
        // 普通生产人员（非主管）→ 403
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        // 技术员 → 403（角色不允许）
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        // 设备管理员可确认
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("remark", "管理员确认"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
    }

    @Test
    void reject_movesBackToInProgress_incrementsRejectCount_notifiesTechnician_andAllowsRecomplete() throws Exception {
        Flow flow = createInProgressOrder(eq1, op01, tech01, true);
        toWaitingConfirm(flow, tech01, true);
        Map<String, Object> before = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());

        MvcResult noReason = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/reject")
                        .header("Authorization", bearer(sup01))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("reason", "   "))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(noReason).get("message").asText()).isEqualTo("请填写驳回原因");

        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/reject")
                        .header("Authorization", bearer(sup01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "未更换密封件，请返工"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.statusLabel").value("维修中"));

        Map<String, Object> after = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(after.get("status")).isEqualTo("IN_PROGRESS");
        assertThat(((Number) after.get("reject_count")).intValue()).isEqualTo(1);
        assertThat(after.get("reject_reason")).isEqualTo("未更换密封件，请返工");
        // 驳回不清空完成信息
        assertThat(after.get("completed_at")).isNotNull();
        assertThat(after.get("fault_cause")).isNotNull();

        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("REJECT");
        assertThat(log.get("from_status")).isEqualTo("WAITING_CONFIRM");
        assertThat(log.get("to_status")).isEqualTo("IN_PROGRESS");
        assertThat(log.get("remark")).isEqualTo("未更换密封件，请返工");

        List<Map<String, Object>> techMsgs = messagesOf(tech01.getId()).stream()
                .filter(m -> "ORDER_REJECTED".equals(m.get("msg_type"))).toList();
        assertThat(techMsgs).hasSize(1);
        assertThat(techMsgs.get(0).get("title")).isEqualTo("工单被驳回");
        assertThat(String.valueOf(techMsgs.get(0).get("content")))
                .contains("未更换密封件，请返工").contains(flow.orderNo());
        assertThat(techMsgs.get(0).get("ref_type")).isEqualTo("WORK_ORDER");

        // 再次报完成覆盖停机时长
        LocalDateTime newStart = LocalDateTime.now().minusHours(4).withNano(0);
        LocalDateTime newRecovery = newStart.plusMinutes(180);
        jdbcTemplate.update("UPDATE rp_request SET downtime_start = ? WHERE id = ?",
                Timestamp.valueOf(newStart), flow.requestId());
        complete(tech01, flow.orderId(),
                completeBody("主轴前轴承磨损导致异响", "更换主轴前轴承与密封件并试运行", 3.0, FMT.format(newRecovery)),
                status().isOk());
        Map<String, Object> recompleted = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(recompleted.get("status")).isEqualTo("WAITING_CONFIRM");
        assertThat(recompleted.get("downtime_minutes")).isEqualTo(180);
        assertThat(((Number) recompleted.get("reject_count")).intValue()).isEqualTo(1);
        assertThat(before).isNotNull();
    }
}
