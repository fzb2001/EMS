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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T40/T41 补充报修：提交 / 同意 / 拒绝 / 撤回 / 代行判定 / 待我处理列表 / 数据范围与通知。
 */
class SupplementApiIntegrationTest extends CommitTestSupport {

    private SysDepartment dept1;
    private SysDepartment dept2;
    private SysUser equip;
    private SysUser admin;
    private SysUser sup01;
    private SysUser sup2;
    private SysUser op01;
    private SysUser op02;
    private SysUser op03;
    private SysUser op04;
    private SysUser tech01;
    private SysUser tech02;
    private EqEquipment eq1;
    private EqEquipment eq2;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", LocalDate.now());
        dept1 = createDept("补充测试一车间");
        dept2 = createDept("补充测试二车间");
        EqLocation plant = createLocation(0, 1, "补充测试厂区");
        EqLocation ws = createLocation(plant.getId(), 2, "补充测试车间");
        EqLocation line = createLocation(ws.getId(), 3, "补充测试产线");
        EqCategory category = createCategory("补充测试分类", unique("C"));
        equip = createUser("equip_sp", Role.EQUIP_MANAGER, null, false);
        admin = createUser("admin_sp", Role.ADMIN, null, false);
        sup01 = createUser("sup01_sp", Role.OPERATOR, dept1.getId(), true);
        sup2 = createUser("sup02_sp", Role.OPERATOR, dept2.getId(), true);
        op01 = createUser("op01_sp", Role.OPERATOR, dept1.getId(), false);
        op02 = createUser("op02_sp", Role.OPERATOR, dept1.getId(), false);
        op03 = createUser("op03_sp", Role.OPERATOR, dept2.getId(), false);
        op04 = createUser("op04_sp", Role.OPERATOR, dept2.getId(), false);
        tech01 = createUser("tech01_sp", Role.TECHNICIAN, dept1.getId(), false);
        tech02 = createUser("tech02_sp", Role.TECHNICIAN, dept2.getId(), false);
        eq1 = createEquipment("补充测试设备一", category.getId(), line.getId(), dept1.getId());
        eq2 = createEquipment("补充测试设备二", category.getId(), line.getId(), dept2.getId());
    }

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private record OrderFlow(long requestId, long orderId, String orderNo) {
    }

    private OrderFlow createOrder(EqEquipment equipment, SysDepartment dept, SysUser reporter, SysUser tech)
            throws Exception {
        jdbcTemplate.update("INSERT IGNORE INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, NULL, ?, NOW())", LocalDate.now(), tech.getId(), equip.getId());
        Map<String, Object> repair = new LinkedHashMap<>();
        repair.put("equipmentId", equipment.getId());
        repair.put("faultDesc", "补充测试主故障描述");
        repair.put("priority", "NORMAL");
        repair.put("isDowntime", false);
        repair.put("photos", List.of());
        MvcResult submitted = mockMvc.perform(post("/api/repairs").header("Authorization", bearer(reporter))
                        .contentType(MediaType.APPLICATION_JSON).content(json(repair)))
                .andExpect(status().isOk()).andReturn();
        JsonNode data = bodyOf(submitted).get("data");
        long orderId = data.get("workOrderId").asLong();
        Long assignee = jdbcTemplate.queryForObject("SELECT assignee_id FROM rp_work_order WHERE id = ?",
                Long.class, orderId);
        if (!java.util.Objects.equals(assignee, tech.getId())) {
            mockMvc.perform(post("/api/work-orders/" + orderId + "/reassign")
                            .header("Authorization", bearer(equip))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("assigneeId", tech.getId(), "remark", "测试转派"))))
                    .andExpect(status().isOk());
        }
        return new OrderFlow(data.get("requestId").asLong(), orderId, data.get("orderNo").asText());
    }

    private long submitSupplement(SysUser applicant, long workOrderId, String desc) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/supplements").header("Authorization", bearer(applicant))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", workOrderId, "supplementDesc", desc))))
                .andExpect(status().isOk()).andReturn();
        return bodyOf(result).get("data").get("id").asLong();
    }

    private List<Map<String, Object>> messagesOf(long receiverId) {
        return jdbcTemplate.queryForList("SELECT * FROM nt_message WHERE receiver_id = ? ORDER BY id ASC",
                receiverId);
    }

    private List<Long> pendingIds(SysUser user) throws Exception {
        JsonNode data = bodyOf(mockMvc.perform(get("/api/supplements/pending").header("Authorization", bearer(user)))
                .andExpect(status().isOk()).andReturn()).get("data");
        List<Long> ids = new java.util.ArrayList<>();
        for (JsonNode item : data) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    @Test
    void submit_createsPendingSupplement_withoutTouchingOrderLockOrWorkOrders_andNotifiesReporter() throws Exception {
        OrderFlow flow = createOrder(eq1, dept1, op01, tech01);
        Timestamp assignedAt = jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id = ?", Timestamp.class, flow.orderId());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("workOrderId", flow.orderId());
        body.put("supplementDesc", "停机时发现联轴器也有裂纹");
        body.put("photos", List.of("/uploads/202612/a1.png"));
        MvcResult result = mockMvc.perform(post("/api/supplements").header("Authorization", bearer(op02))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.data.statusLabel").value("待同意"))
                .andExpect(jsonPath("$.data.isProxy").value(false))
                .andExpect(jsonPath("$.data.applicantId").value(op02.getId()))
                .andExpect(jsonPath("$.data.applicantName").value(op02.getRealName()))
                .andExpect(jsonPath("$.data.orderNo").value(flow.orderNo()))
                .andExpect(jsonPath("$.data.equipmentName").value(eq1.getName()))
                .andExpect(jsonPath("$.data.reporterId").value(op01.getId()))
                .andExpect(jsonPath("$.data.reporterName").value(op01.getRealName()))
                .andExpect(jsonPath("$.data.canApprove").value(false))
                .andExpect(jsonPath("$.data.canWithdraw").value(true))
                .andReturn();
        JsonNode data = bodyOf(result).get("data");
        long supplementId = data.get("id").asLong();
        assertThat(data.get("supplementNo").asText()).matches("BC-\\d{8}-\\d{4}");
        assertThat(data.get("photos").size()).isEqualTo(1);

        // 不创建新工单/新锁，不改原工单状态、assignee 与 assigned_at
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_work_order WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isEqualTo(1);
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("status")).isEqualTo("ASSIGNED");
        assertThat(((Number) order.get("assignee_id")).longValue()).isEqualTo(tech01.getId());
        assertThat(jdbcTemplate.queryForObject("SELECT assigned_at FROM rp_work_order WHERE id = ?",
                Timestamp.class, flow.orderId())).isEqualTo(assignedAt);
        // 提交阶段不写工单日志
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_work_order_log WHERE work_order_id = ? "
                + "AND action = 'SUPPLEMENT_MERGE'", Integer.class, flow.orderId())).isZero();

        // 主报修人收到待确认通知
        List<Map<String, Object>> reporterMsgs = messagesOf(op01.getId()).stream()
                .filter(m -> "SUPPLEMENT_SUBMITTED".equals(m.get("msg_type"))).toList();
        assertThat(reporterMsgs).hasSize(1);
        assertThat(reporterMsgs.get(0).get("title")).isEqualTo("有新的补充报修待您确认");
        assertThat(String.valueOf(reporterMsgs.get(0).get("content")))
                .contains(op02.getRealName()).contains(eq1.getName());
        assertThat(reporterMsgs.get(0).get("ref_type")).isEqualTo("SUPPLEMENT");
        assertThat(((Number) reporterMsgs.get(0).get("ref_id")).longValue()).isEqualTo(supplementId);

        // 同一申请人同一工单不允许重复待处理提交
        MvcResult duplicate = mockMvc.perform(post("/api/supplements").header("Authorization", bearer(op02))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "supplementDesc", "重复提交补充"))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(duplicate).get("message").asText()).isEqualTo("您有一条补充报修正在等待主报修人处理");
    }

    @Test
    void submit_validationRules_coverRoleDeptDescStateAndEquipment() throws Exception {
        OrderFlow flow = createOrder(eq1, dept1, op01, tech01);

        mockMvc.perform(post("/api/supplements").header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "supplementDesc", "技术员提交补充"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/supplements").header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "supplementDesc", "管理员提交补充"))))
                .andExpect(status().isForbidden());
        MvcResult crossDept = mockMvc.perform(post("/api/supplements").header("Authorization", bearer(op03))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "supplementDesc", "跨车间补充"))))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(crossDept).get("message").asText()).isEqualTo("无权为其他车间的设备补充报修");
        mockMvc.perform(post("/api/supplements").header("Authorization", bearer(op02))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "supplementDesc", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请填写补充说明"));
        mockMvc.perform(post("/api/supplements").header("Authorization", bearer(op02))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", 99999999, "supplementDesc", "工单不存在"))))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/supplements"))
                .andExpect(status().isUnauthorized());

        // 停用/报废设备不可补充报修
        jdbcTemplate.update("UPDATE eq_equipment SET status = 'STOPPED' WHERE id = ?", eq1.getId());
        MvcResult stopped = mockMvc.perform(post("/api/supplements").header("Authorization", bearer(op02))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "supplementDesc", "停用设备补充"))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(stopped).get("message").asText()).isEqualTo("该设备已停用/报废，无法补充报修");
        jdbcTemplate.update("UPDATE eq_equipment SET status = 'RUNNING' WHERE id = ?", eq1.getId());

        // 工单关闭后不可补充报修
        jdbcTemplate.update("UPDATE rp_work_order SET status = 'CLOSED', closed_at = NOW() WHERE id = ?",
                flow.orderId());
        MvcResult closed = mockMvc.perform(post("/api/supplements").header("Authorization", bearer(op02))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "supplementDesc", "关闭后补充"))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(closed).get("message").asText()).isEqualTo("工单已关闭，请直接报修");
    }

    @Test
    void approve_byReporter_merges_logs_andNotifiesAssigneeAndApplicant_withoutChangingOrder() throws Exception {
        OrderFlow flow = createOrder(eq1, dept1, op01, tech01);
        long supplementId = submitSupplement(op02, flow.orderId(), "停机时发现联轴器也有裂纹");
        Timestamp assignedAt = jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id = ?", Timestamp.class, flow.orderId());

        MvcResult result = mockMvc.perform(post("/api/supplements/" + supplementId + "/approve")
                        .header("Authorization", bearer(op01)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("MERGED"))
                .andExpect(jsonPath("$.data.isProxy").value(false))
                .andExpect(jsonPath("$.data.approvedBy").value(op01.getId()))
                .andExpect(jsonPath("$.data.approvedByName").value(op01.getRealName()))
                .andReturn();
        assertThat(bodyOf(result).get("data").get("status").asText()).isEqualTo("MERGED");

        Map<String, Object> sup = jdbcTemplate.queryForMap("SELECT * FROM rp_supplement WHERE id = ?",
                supplementId);
        assertThat(sup.get("status")).isEqualTo("MERGED");
        assertThat(((Number) sup.get("approved_by")).longValue()).isEqualTo(op01.getId());
        assertThat(sup.get("approved_at")).isNotNull();
        assertThat(((Number) sup.get("is_proxy")).intValue()).isZero();

        // 工单状态/assignee/assigned_at 不变，不重新派工
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("status")).isEqualTo("ASSIGNED");
        assertThat(((Number) order.get("assignee_id")).longValue()).isEqualTo(tech01.getId());
        assertThat(jdbcTemplate.queryForObject("SELECT assigned_at FROM rp_work_order WHERE id = ?",
                Timestamp.class, flow.orderId())).isEqualTo(assignedAt);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_work_order_log WHERE work_order_id = ? "
                + "AND action = 'ASSIGN'", Integer.class, flow.orderId())).isEqualTo(1);

        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("SUPPLEMENT_MERGE");
        assertThat(log.get("from_status")).isEqualTo("ASSIGNED");
        assertThat(log.get("to_status")).isEqualTo("ASSIGNED");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(op01.getId());
        assertThat(String.valueOf(log.get("remark"))).contains("并入补充报修")
                .contains(String.valueOf(sup.get("supplement_no")));

        // 技术员与申请人收到已并入通知
        List<Map<String, Object>> techMsgs = messagesOf(tech01.getId()).stream()
                .filter(m -> "SUPPLEMENT_MERGED".equals(m.get("msg_type"))).toList();
        assertThat(techMsgs).hasSize(1);
        assertThat(techMsgs.get(0).get("title")).isEqualTo("补充报修已并入");
        assertThat(String.valueOf(techMsgs.get(0).get("content")))
                .contains(eq1.getName()).contains(flow.orderNo());
        assertThat(techMsgs.get(0).get("ref_type")).isEqualTo("SUPPLEMENT");
        List<Map<String, Object>> applicantMsgs = messagesOf(op02.getId()).stream()
                .filter(m -> "SUPPLEMENT_MERGED".equals(m.get("msg_type"))).toList();
        assertThat(applicantMsgs).hasSize(1);
        assertThat(String.valueOf(applicantMsgs.get(0).get("content")))
                .contains(String.valueOf(sup.get("supplement_no")));

        // 已并入不可撤回、不可重复同意
        MvcResult withdrawMerged = mockMvc.perform(post("/api/supplements/" + supplementId + "/withdraw")
                        .header("Authorization", bearer(op02)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(withdrawMerged).get("message").asText()).isEqualTo("当前状态无法撤回");
        MvcResult approveAgain = mockMvc.perform(post("/api/supplements/" + supplementId + "/approve")
                        .header("Authorization", bearer(op01)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(approveAgain).get("message").asText()).isEqualTo("该补充报修已处理");
    }

    @Test
    void reject_andWithdraw_flow_notifyApplicant_andApplicantCannotSelfApprove() throws Exception {
        OrderFlow flow = createOrder(eq1, dept1, op01, tech01);
        long s1 = submitSupplement(op02, flow.orderId(), "第一次补充说明");

        // 申请人不可自行同意（即使其是主管）
        MvcResult selfApprove = mockMvc.perform(post("/api/supplements/" + s1 + "/approve")
                        .header("Authorization", bearer(op02)))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(selfApprove).get("message").asText()).isEqualTo("申请人不能自行同意补充报修");

        long supervisorOwn = submitSupplement(sup01, flow.orderId(), "主管自己提交的补充");
        MvcResult supervisorSelfApprove = mockMvc.perform(post("/api/supplements/" + supervisorOwn + "/approve")
                        .header("Authorization", bearer(sup01)))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(supervisorSelfApprove).get("message").asText()).isEqualTo("申请人不能自行同意补充报修");

        // 拒绝必须填写原因
        MvcResult blankReason = mockMvc.perform(post("/api/supplements/" + s1 + "/reject")
                        .header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("reason", "   "))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(blankReason).get("message").asText()).isEqualTo("请填写驳回原因");

        mockMvc.perform(post("/api/supplements/" + s1 + "/reject")
                        .header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "与故障无关，请勿重复提交"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.isProxy").value(false))
                .andExpect(jsonPath("$.data.approvedByName").value(op01.getRealName()));
        Map<String, Object> sup = jdbcTemplate.queryForMap("SELECT * FROM rp_supplement WHERE id = ?", s1);
        assertThat(sup.get("status")).isEqualTo("REJECTED");
        assertThat(sup.get("reject_reason")).isEqualTo("与故障无关，请勿重复提交");
        assertThat(((Number) sup.get("approved_by")).longValue()).isEqualTo(op01.getId());
        assertThat(sup.get("approved_at")).isNotNull();

        List<Map<String, Object>> rejectMsgs = messagesOf(op02.getId()).stream()
                .filter(m -> "SUPPLEMENT_REJECTED".equals(m.get("msg_type"))).toList();
        assertThat(rejectMsgs).hasSize(1);
        assertThat(rejectMsgs.get(0).get("title")).isEqualTo("补充报修被拒绝");
        assertThat(String.valueOf(rejectMsgs.get(0).get("content")))
                .contains("与故障无关，请勿重复提交").contains(String.valueOf(sup.get("supplement_no")));
        assertThat(messagesOf(tech01.getId()).stream()
                .filter(m -> "SUPPLEMENT_REJECTED".equals(m.get("msg_type"))).count()).isZero();

        // 被拒绝后可重新提交
        long s2 = submitSupplement(op02, flow.orderId(), "补充另一处异响");
        // 非申请人不可撤回
        MvcResult otherWithdraw = mockMvc.perform(post("/api/supplements/" + s2 + "/withdraw")
                        .header("Authorization", bearer(op01)))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(otherWithdraw).get("message").asText()).isEqualTo("只能撤回自己提交的补充报修");
        mockMvc.perform(post("/api/supplements/" + s2 + "/withdraw").header("Authorization", bearer(op02)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("WITHDRAWN"));
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_supplement WHERE id = ?", String.class, s2))
                .isEqualTo("WITHDRAWN");
        // 撤回后可再次提交（不再有未处理记录）
        submitSupplement(op02, flow.orderId(), "撤回后再次提交");
    }

    @Test
    void proxy_requiresTimeoutOrInactiveReporter_andWithDepartmentSupervisorOrEquipManager() throws Exception {
        OrderFlow flow = createOrder(eq1, dept1, op01, tech01);
        long s1 = submitSupplement(op02, flow.orderId(), "停机时发现联轴器也有裂纹");

        // 主报修人在岗且未超 4 小时：主管不可代行、跨车间主管无权、技术员无权
        MvcResult early = mockMvc.perform(post("/api/supplements/" + s1 + "/approve")
                        .header("Authorization", bearer(sup01)))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(early).get("message").asText()).isEqualTo("主报修人未停用且未超过 4 小时，暂不可代行");
        MvcResult crossDept = mockMvc.perform(post("/api/supplements/" + s1 + "/approve")
                        .header("Authorization", bearer(sup2)))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(crossDept).get("message").asText()).isEqualTo("无权处理该补充报修");
        mockMvc.perform(post("/api/supplements/" + s1 + "/approve").header("Authorization", bearer(tech01)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/supplements/" + s1 + "/approve").header("Authorization", bearer(admin)))
                .andExpect(status().isForbidden());

        // 主报修人停用 → 设备管理员可代行同意
        jdbcTemplate.update("UPDATE sys_user SET status = 0 WHERE id = ?", op01.getId());
        MvcResult result = mockMvc.perform(post("/api/supplements/" + s1 + "/approve")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("MERGED"))
                .andExpect(jsonPath("$.data.isProxy").value(true))
                .andExpect(jsonPath("$.data.approvedBy").value(equip.getId()))
                .andExpect(jsonPath("$.data.approvedByName").value(equip.getRealName()))
                .andReturn();
        assertThat(bodyOf(result).get("data").get("isProxy").asBoolean()).isTrue();
        Map<String, Object> sup = jdbcTemplate.queryForMap("SELECT * FROM rp_supplement WHERE id = ?", s1);
        assertThat(((Number) sup.get("is_proxy")).intValue()).isEqualTo(1);
        assertThat(((Number) sup.get("approved_by")).longValue()).isEqualTo(equip.getId());

        // 日志备注「代 张生产 同意」；申请人通知标注代行
        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("SUPPLEMENT_MERGE");
        assertThat(String.valueOf(log.get("remark")))
                .contains("代 " + op01.getRealName() + " 同意")
                .contains(String.valueOf(sup.get("supplement_no")));
        List<Map<String, Object>> applicantMsgs = messagesOf(op02.getId()).stream()
                .filter(m -> "SUPPLEMENT_MERGED".equals(m.get("msg_type"))).toList();
        assertThat(applicantMsgs).hasSize(1);
        assertThat(String.valueOf(applicantMsgs.get(0).get("content")))
                .contains("由 " + equip.getRealName() + " 代行同意");

        // 恢复主报修人，验证超 4 小时由本车间主管代行，跨车间主管仍无权
        jdbcTemplate.update("UPDATE sys_user SET status = 1 WHERE id = ?", op01.getId());
        long s2 = submitSupplement(op02, flow.orderId(), "超过四小时的补充说明");
        jdbcTemplate.update("UPDATE rp_supplement SET created_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusHours(4).minusMinutes(5)), s2);
        mockMvc.perform(post("/api/supplements/" + s2 + "/approve").header("Authorization", bearer(sup2)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/supplements/" + s2 + "/approve").header("Authorization", bearer(sup01)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("MERGED"))
                .andExpect(jsonPath("$.data.isProxy").value(true))
                .andExpect(jsonPath("$.data.approvedByName").value(sup01.getRealName()));
        Map<String, Object> log2 = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(String.valueOf(log2.get("remark"))).contains("代 " + op01.getRealName() + " 同意");
        List<Map<String, Object>> applicantMsgs2 = messagesOf(op02.getId()).stream()
                .filter(m -> "SUPPLEMENT_MERGED".equals(m.get("msg_type"))).toList();
        assertThat(applicantMsgs2).hasSize(2);
        assertThat(String.valueOf(applicantMsgs2.get(1).get("content")))
                .contains("由 " + sup01.getRealName() + " 代行同意");
    }

    @Test
    void pendingList_containsReporterOwn_andProxyEligibleItemsOnly() throws Exception {
        OrderFlow flow = createOrder(eq1, dept1, op01, tech01);
        long s1 = submitSupplement(op02, flow.orderId(), "待我处理测试补充");

        // 主报修人：包含待同意项，可审批
        JsonNode reporterPending = bodyOf(mockMvc.perform(get("/api/supplements/pending")
                        .header("Authorization", bearer(op01)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(reporterPending.size()).isEqualTo(1);
        assertThat(reporterPending.get(0).get("id").asLong()).isEqualTo(s1);
        assertThat(reporterPending.get(0).get("canApprove").asBoolean()).isTrue();
        assertThat(reporterPending.get(0).get("canReject").asBoolean()).isTrue();
        assertThat(reporterPending.get(0).get("canProxy").asBoolean()).isFalse();

        // 主报修人在岗且未超时：主管/设备管理员待办不含该条
        assertThat(pendingIds(sup01)).doesNotContain(s1);
        assertThat(pendingIds(equip)).doesNotContain(s1);
        // 申请人本人不在自己的待办里
        assertThat(pendingIds(op02)).doesNotContain(s1);
        // 无关人员不在待办
        assertThat(pendingIds(op03)).doesNotContain(s1);

        // 超过 4 小时：本车间主管与设备管理员可代行，跨车间主管不可
        jdbcTemplate.update("UPDATE rp_supplement SET created_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusHours(5)), s1);
        JsonNode supPending = bodyOf(mockMvc.perform(get("/api/supplements/pending")
                        .header("Authorization", bearer(sup01)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(supPending.size()).isEqualTo(1);
        assertThat(supPending.get(0).get("id").asLong()).isEqualTo(s1);
        assertThat(supPending.get(0).get("canProxy").asBoolean()).isTrue();
        assertThat(supPending.get(0).get("proxyReason").asText()).isEqualTo("TIMEOUT");
        assertThat(supPending.get(0).get("canApprove").asBoolean()).isTrue();
        JsonNode equipPending = bodyOf(mockMvc.perform(get("/api/supplements/pending")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(equipPending.size()).isEqualTo(1);
        assertThat(equipPending.get(0).get("canProxy").asBoolean()).isTrue();
        assertThat(equipPending.get(0).get("proxyReason").asText()).isEqualTo("TIMEOUT");
        assertThat(pendingIds(sup2)).doesNotContain(s1);

        // 主报修人停用：即使刚提交，也进入本车间主管/设备管理员待办（原因 REPORTER_INACTIVE）
        jdbcTemplate.update("UPDATE rp_supplement SET created_at = NOW() WHERE id = ?", s1);
        jdbcTemplate.update("UPDATE sys_user SET status = 0 WHERE id = ?", op01.getId());
        JsonNode inactiveForSup = bodyOf(mockMvc.perform(get("/api/supplements/pending")
                        .header("Authorization", bearer(sup01)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(inactiveForSup.size()).isEqualTo(1);
        assertThat(inactiveForSup.get(0).get("canProxy").asBoolean()).isTrue();
        assertThat(inactiveForSup.get(0).get("proxyReason").asText()).isEqualTo("REPORTER_INACTIVE");
        assertThat(inactiveForSup.get(0).get("reporterActive").asBoolean()).isFalse();
        assertThat(pendingIds(equip)).contains(s1);
    }

    @Test
    void listAndDetail_enforceDataScope_andSupportFilters() throws Exception {
        OrderFlow flow1 = createOrder(eq1, dept1, op01, tech01);
        OrderFlow flow2 = createOrder(eq2, dept2, op03, tech02);
        long s1 = submitSupplement(op02, flow1.orderId(), "一车间补充：联轴器裂纹");
        long s2 = submitSupplement(op04, flow2.orderId(), "二车间补充：电机异响");

        // 设备管理员/管理员可见全部
        JsonNode all = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(all.get("total").asInt()).isEqualTo(2);
        JsonNode allAdmin = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(admin)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(allAdmin.get("total").asInt()).isEqualTo(2);

        // 操作员仅见本车间
        JsonNode dept1List = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(op01)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(dept1List.get("total").asInt()).isEqualTo(1);
        assertThat(dept1List.get("list").get(0).get("id").asLong()).isEqualTo(s1);
        JsonNode dept2List = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(op03)))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(dept2List.get("total").asInt()).isEqualTo(1);
        assertThat(dept2List.get("list").get(0).get("id").asLong()).isEqualTo(s2);

        // 筛选：状态 / 工单 / 申请人 / 关键字
        JsonNode byStatus = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(equip))
                        .param("status", "MERGED"))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(byStatus.get("total").asInt()).isEqualTo(0);
        JsonNode byOrder = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(equip))
                        .param("workOrderId", String.valueOf(flow2.orderId())))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(byOrder.get("total").asInt()).isEqualTo(1);
        assertThat(byOrder.get("list").get(0).get("id").asLong()).isEqualTo(s2);
        JsonNode byApplicant = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(equip))
                        .param("applicantId", String.valueOf(op02.getId())))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(byApplicant.get("total").asInt()).isEqualTo(1);
        JsonNode byKeyword = bodyOf(mockMvc.perform(get("/api/supplements").header("Authorization", bearer(equip))
                        .param("keyword", "联轴器"))
                .andExpect(status().isOk()).andReturn()).get("data");
        assertThat(byKeyword.get("total").asInt()).isEqualTo(1);
        assertThat(byKeyword.get("list").get(0).get("id").asLong()).isEqualTo(s1);

        // 技术员无权访问列表
        mockMvc.perform(get("/api/supplements").header("Authorization", bearer(tech01)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/supplements"))
                .andExpect(status().isUnauthorized());

        // 详情数据范围：申请人与被派技术员可看，跨车间操作员与未关联技术员不可看
        mockMvc.perform(get("/api/supplements/" + s1).header("Authorization", bearer(op02)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(s1))
                .andExpect(jsonPath("$.data.supplementDesc").value("一车间补充：联轴器裂纹"));
        mockMvc.perform(get("/api/supplements/" + s1).header("Authorization", bearer(tech01)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/supplements/" + s1).header("Authorization", bearer(op03)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/supplements/" + s1).header("Authorization", bearer(tech02)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/supplements/99999999").header("Authorization", bearer(equip)))
                .andExpect(status().isNotFound());
    }
}
