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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T38/T39 已开工取消（设备恢复选项）、缺件标记、优先级调整与工单详情聚合（补充说明 + 领用备件）。
 */
class WorkOrderCancelAndFlagsIntegrationTest extends CommitTestSupport {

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
        dept1 = createDept("取消防护一车间");
        dept2 = createDept("取消防护二车间");
        EqLocation plant = createLocation(0, 1, "取消防护厂区");
        EqLocation ws = createLocation(plant.getId(), 2, "取消防护车间");
        EqLocation line = createLocation(ws.getId(), 3, "取消防护产线");
        EqCategory category = createCategory("取消防护分类", unique("C"));
        equip = createUser("equip_cf", Role.EQUIP_MANAGER, null, false);
        sup01 = createUser("sup01_cf", Role.OPERATOR, dept1.getId(), true);
        sup2 = createUser("sup02_cf", Role.OPERATOR, dept2.getId(), true);
        op01 = createUser("op01_cf", Role.OPERATOR, dept1.getId(), false);
        tech01 = createUser("tech01_cf", Role.TECHNICIAN, dept1.getId(), false);
        tech02 = createUser("tech02_cf", Role.TECHNICIAN, dept2.getId(), false);
        eq1 = createEquipment("取消防护设备一", category.getId(), line.getId(), dept1.getId());
        eq2 = createEquipment("取消防护设备二", category.getId(), line.getId(), dept2.getId());
    }

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private record Flow(long requestId, long orderId, String orderNo) {
    }

    private Flow createOrder(EqEquipment equipment, SysUser reporter, SysUser tech, boolean downtime,
                             boolean accept) throws Exception {
        jdbcTemplate.update("INSERT IGNORE INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, NULL, ?, NOW())", LocalDate.now(), tech.getId(), equip.getId());
        Map<String, Object> repair = new LinkedHashMap<>();
        repair.put("equipmentId", equipment.getId());
        repair.put("faultDesc", "取消防护测试故障");
        repair.put("priority", "NORMAL");
        repair.put("isDowntime", downtime);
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
        if (accept) {
            mockMvc.perform(post("/api/work-orders/" + orderId + "/accept").header("Authorization", bearer(tech)))
                    .andExpect(status().isOk());
        }
        return new Flow(data.get("requestId").asLong(), orderId, data.get("orderNo").asText());
    }

    private List<Map<String, Object>> messagesOf(long receiverId) {
        return jdbcTemplate.queryForList("SELECT * FROM nt_message WHERE receiver_id = ? ORDER BY id ASC",
                receiverId);
    }

    @Test
    void cancel_inProgressDowntime_requiresEquipmentRestoredTrue_restoresEquipmentAndNotifiesReporter()
            throws Exception {
        Flow flow = createOrder(eq1, op01, tech01, true, true);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id = ?", String.class,
                eq1.getId())).isEqualTo("MAINTENANCE");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isEqualTo(1);

        // 缺 equipmentRestored → 400，且不产生任何变更
        MvcResult missing = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/cancel")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("reason", "设备误报"))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(missing).get("message").asText()).isEqualTo("请选择设备是否已恢复运行");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_work_order WHERE id = ?", String.class,
                flow.orderId())).isEqualTo("IN_PROGRESS");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isEqualTo(1);

        // 报修人不能取消已开工工单（工单接口与报修撤销接口均 403）
        MvcResult byReporter = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/cancel")
                        .header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content(json(Map.of("reason", "自己撤销"))))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(byReporter).get("message").asText()).isEqualTo("仅设备管理员可取消已开工工单");
        mockMvc.perform(post("/api/repairs/" + flow.requestId() + "/cancel")
                        .header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        // 设备管理员选择「已恢复运行」
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/cancel")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "设备误报，实际正常", "equipmentRestored", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.statusLabel").value("已取消"));

        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("status")).isEqualTo("CANCELLED");
        assertThat(order.get("cancel_reason")).isEqualTo("设备误报，实际正常");
        assertThat(order.get("cancelled_at")).isNotNull();
        assertThat(((Number) order.get("equipment_restored")).intValue()).isEqualTo(1);

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isZero();
        Map<String, Object> equipment = jdbcTemplate.queryForMap("SELECT * FROM eq_equipment WHERE id = ?",
                eq1.getId());
        assertThat(equipment.get("status")).isEqualTo("RUNNING");
        assertThat(((Number) equipment.get("manual_maintenance")).intValue()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_request WHERE id = ?", String.class,
                flow.requestId())).isEqualTo("CANCELLED");

        // 管理员取消 → 通知报修人
        List<Map<String, Object>> reporterMsgs = messagesOf(op01.getId()).stream()
                .filter(m -> "工单已取消".equals(m.get("title"))).toList();
        assertThat(reporterMsgs).hasSize(1);
        assertThat(String.valueOf(reporterMsgs.get(0).get("content")))
                .contains("设备误报，实际正常").contains(flow.orderNo());

        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("CANCEL");
        assertThat(log.get("from_status")).isEqualTo("IN_PROGRESS");
        assertThat(log.get("to_status")).isEqualTo("CANCELLED");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(equip.getId());

        // 已取消后任意流转接口返回 400
        MvcResult afterCancel = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/accept")
                        .header("Authorization", bearer(tech01)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(afterCancel).get("message").asText()).isEqualTo("当前工单状态为「已取消」，无法执行「接单」");
    }

    @Test
    void cancel_inProgressDowntime_restoredFalse_keepsMaintenance_flagManual_andInvalidatesSupplements()
            throws Exception {
        Flow flow = createOrder(eq1, op01, tech01, true, true);
        String supNo = "BC-CF-" + unique("s");
        jdbcTemplate.update("INSERT INTO rp_supplement (supplement_no, request_id, work_order_id, equipment_id, "
                        + "dept_id, applicant_id, supplement_desc, status, is_proxy, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, '补充发现联轴器裂纹', 'PENDING_APPROVAL', 0, NOW())",
                supNo, flow.requestId(), flow.orderId(), eq1.getId(), dept1.getId(), op01.getId());
        Long supplementId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/cancel")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "设备需返厂维修", "equipmentRestored", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(((Number) order.get("equipment_restored")).intValue()).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isZero();
        Map<String, Object> equipment = jdbcTemplate.queryForMap("SELECT * FROM eq_equipment WHERE id = ?",
                eq1.getId());
        assertThat(equipment.get("status")).isEqualTo("MAINTENANCE");
        assertThat(((Number) equipment.get("manual_maintenance")).intValue()).isEqualTo(1);

        // 补充报修置为已失效并通知申请人
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_supplement WHERE id = ?", String.class,
                supplementId)).isEqualTo("INVALID");
        List<Map<String, Object>> invalidMsgs = messagesOf(op01.getId()).stream()
                .filter(m -> "SUPPLEMENT".equals(m.get("ref_type"))
                        && ((Number) m.get("ref_id")).longValue() == supplementId).toList();
        assertThat(invalidMsgs).hasSize(1);
        assertThat(invalidMsgs.get(0).get("title")).isEqualTo("补充报修已失效");
        assertThat(String.valueOf(invalidMsgs.get(0).get("content"))).contains("原工单已取消").contains(supNo);

        // 锁已释放，该设备可再次报修（新活动停机工单使设备继续保持维修中）
        Map<String, Object> repair = new LinkedHashMap<>();
        repair.put("equipmentId", eq1.getId());
        repair.put("faultDesc", "返厂前再次报修");
        repair.put("priority", "NORMAL");
        repair.put("isDowntime", true);
        repair.put("photos", List.of());
        mockMvc.perform(post("/api/repairs").header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content(json(repair)))
                .andExpect(status().isOk());
        Map<String, Object> afterAgain = jdbcTemplate.queryForMap("SELECT * FROM eq_equipment WHERE id = ?",
                eq1.getId());
        assertThat(afterAgain.get("status")).isEqualTo("MAINTENANCE");
        assertThat(((Number) afterAgain.get("manual_maintenance")).intValue()).isEqualTo(1);
    }

    @Test
    void cancel_notStartedOrder_doesNotRequireEquipmentRestored_andNonDowntimeStartedNeverBlocks()
            throws Exception {
        // 未开工（已派工）且勾选停机：报修人撤销即可，无需 equipmentRestored
        Flow assigned = createOrder(eq1, op01, tech01, true, false);
        MvcResult result = mockMvc.perform(post("/api/repairs/" + assigned.requestId() + "/cancel")
                        .header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andReturn();
        assertThat(bodyOf(result).get("data").get("status").asText()).isEqualTo("CANCELLED");
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                assigned.orderId());
        assertThat(((Number) order.get("equipment_restored")).intValue()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id = ?", String.class,
                eq1.getId())).isEqualTo("RUNNING");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id = ?",
                Integer.class, eq1.getId())).isZero();

        // 维修中但未勾选停机：取消不需要 equipmentRestored，设备保持 RUNNING
        Flow notDowntime = createOrder(eq2, sup2, tech02, false, true);
        mockMvc.perform(post("/api/work-orders/" + notDowntime.orderId() + "/cancel")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "未停机误报"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id = ?", String.class,
                eq2.getId())).isEqualTo("RUNNING");
    }

    @Test
    void shortage_markTrueAndFalse_logsAndNotifiesEquipManagers() throws Exception {
        Flow flow = createOrder(eq1, op01, tech01, true, true);

        // 非本人技术员 403
        MvcResult otherTech = mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/shortage")
                        .header("Authorization", bearer(tech02))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("flag", true, "remark", "缺件"))))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(bodyOf(otherTech).get("message").asText()).isEqualTo("无权操作他人的工单");

        // 缺少 flag → 400
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/shortage")
                        .header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请指定是否标记缺件"));

        // 标记缺件
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/shortage")
                        .header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("flag", true, "remark", "缺少主轴轴承"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"));
        assertThat(jdbcTemplate.queryForObject("SELECT shortage_flag FROM rp_work_order WHERE id = ?",
                Integer.class, flow.orderId())).isEqualTo(1);
        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("SHORTAGE");
        assertThat(log.get("from_status")).isEqualTo("IN_PROGRESS");
        assertThat(log.get("to_status")).isEqualTo("IN_PROGRESS");
        assertThat(log.get("remark")).isEqualTo("缺少主轴轴承");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(tech01.getId());

        List<Map<String, Object>> equipMsgs = messagesOf(equip.getId()).stream()
                .filter(m -> "SHORTAGE_MARKED".equals(m.get("msg_type"))).toList();
        assertThat(equipMsgs).hasSize(1);
        assertThat(equipMsgs.get(0).get("title")).isEqualTo("工单缺件待补");
        assertThat(String.valueOf(equipMsgs.get(0).get("content")))
                .contains(flow.orderNo()).contains("缺少主轴轴承").contains(eq1.getName());
        assertThat(equipMsgs.get(0).get("ref_type")).isEqualTo("WORK_ORDER");

        // 取消缺件标记：不再发通知
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/shortage")
                        .header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("flag", false, "remark", "备件已到"))))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT shortage_flag FROM rp_work_order WHERE id = ?",
                Integer.class, flow.orderId())).isZero();
        assertThat(messagesOf(equip.getId()).stream()
                .filter(m -> "SHORTAGE_MARKED".equals(m.get("msg_type"))).count()).isEqualTo(1);
        Map<String, Object> lastLog = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(lastLog.get("action")).isEqualTo("SHORTAGE");
        assertThat(lastLog.get("remark")).isEqualTo("备件已到");

        // 未开工工单不可标记缺件
        Flow assigned = createOrder(eq2, sup2, tech02, false, false);
        MvcResult wrongState = mockMvc.perform(post("/api/work-orders/" + assigned.orderId() + "/shortage")
                        .header("Authorization", bearer(tech02))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("flag", true, "remark", "缺件"))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(wrongState).get("message").asText()).isEqualTo("当前工单状态为「已派工」，无法标记缺件");
    }

    @Test
    void priorityChange_updatesPriority_logsReason_andValidates() throws Exception {
        Flow flow = createOrder(eq1, op01, tech01, true, true);

        mockMvc.perform(put("/api/work-orders/" + flow.orderId() + "/priority")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("priority", "URGENT", "reason", "影响整线生产"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderNo").value(flow.orderNo()));
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id = ?",
                flow.orderId());
        assertThat(order.get("priority")).isEqualTo("URGENT");
        assertThat(order.get("status")).isEqualTo("IN_PROGRESS");
        Map<String, Object> log = jdbcTemplate.queryForMap(
                "SELECT * FROM rp_work_order_log WHERE work_order_id = ? ORDER BY id DESC LIMIT 1",
                flow.orderId());
        assertThat(log.get("action")).isEqualTo("PRIORITY_CHANGE");
        assertThat(log.get("from_status")).isEqualTo("IN_PROGRESS");
        assertThat(log.get("to_status")).isEqualTo("IN_PROGRESS");
        assertThat(log.get("remark")).isEqualTo("优先级由「一般」调整为「紧急」：影响整线生产");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(equip.getId());

        MvcResult noReason = mockMvc.perform(put("/api/work-orders/" + flow.orderId() + "/priority")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("priority", "LOW", "reason", " "))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(noReason).get("message").asText()).isEqualTo("请填写调整原因");
        mockMvc.perform(put("/api/work-orders/" + flow.orderId() + "/priority")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("reason", "缺优先级"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请选择优先级"));
        mockMvc.perform(put("/api/work-orders/" + flow.orderId() + "/priority")
                        .header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("priority", "LOW", "reason", "技术员越权"))))
                .andExpect(status().isForbidden());

        // 关闭工单不可调整优先级
        jdbcTemplate.update("UPDATE rp_request SET downtime_start = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now().minusHours(1).withNano(0)), flow.requestId());
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/complete")
                        .header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("faultCause", "主轴轴承磨损导致异响", "repairAction", "更换主轴轴承并试运行",
                                "workHours", 1.5, "recoveryTime",
                                FMT.format(LocalDateTime.now().minusMinutes(30))))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/" + flow.orderId() + "/confirm")
                        .header("Authorization", bearer(sup01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        MvcResult closed = mockMvc.perform(put("/api/work-orders/" + flow.orderId() + "/priority")
                        .header("Authorization", bearer(equip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("priority", "LOW", "reason", "关闭后调整"))))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(bodyOf(closed).get("message").asText()).isEqualTo("当前工单状态为「已关闭」，无法调整优先级");
    }

    @Test
    void detail_includesSupplementsAndUsages_withNamesAndAmounts() throws Exception {
        Flow flow = createOrder(eq1, op01, tech01, true, true);
        long partId = createPart("主轴轴承", "380.00", 5);
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech01))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("workOrderId", flow.orderId(), "partId", partId, "quantity", 2))))
                .andExpect(status().isOk());

        String supNo = "BC-DT-" + unique("s");
        jdbcTemplate.update("INSERT INTO rp_supplement (supplement_no, request_id, work_order_id, equipment_id, "
                        + "dept_id, applicant_id, supplement_desc, status, approved_by, approved_at, is_proxy, "
                        + "created_at) VALUES (?, ?, ?, ?, ?, ?, '停机时发现联轴器也有裂纹', 'MERGED', ?, NOW(), 0, NOW())",
                supNo, flow.requestId(), flow.orderId(), eq1.getId(), dept1.getId(), sup2.getId(), op01.getId());

        JsonNode detail = bodyOf(mockMvc.perform(get("/api/work-orders/" + flow.orderId())
                        .header("Authorization", bearer(tech01)))
                .andExpect(status().isOk()).andReturn()).get("data");

        assertThat(detail.get("shortageFlag").asBoolean()).isFalse();
        JsonNode supplements = detail.get("supplements");
        assertThat(supplements.size()).isEqualTo(1);
        JsonNode sup = supplements.get(0);
        assertThat(sup.get("supplementNo").asText()).isEqualTo(supNo);
        assertThat(sup.get("applicantName").asText()).isEqualTo(sup2.getRealName());
        assertThat(sup.get("supplementDesc").asText()).isEqualTo("停机时发现联轴器也有裂纹");
        assertThat(sup.get("status").asText()).isEqualTo("MERGED");
        assertThat(sup.get("isProxy").asBoolean()).isFalse();
        assertThat(sup.get("approvedByName").asText()).isEqualTo(op01.getRealName());

        JsonNode usages = detail.get("usages");
        assertThat(usages.size()).isEqualTo(1);
        JsonNode usage = usages.get(0);
        assertThat(usage.get("partId").asLong()).isEqualTo(partId);
        assertThat(usage.get("partName").asText()).isEqualTo("主轴轴承");
        assertThat(usage.get("quantity").asInt()).isEqualTo(2);
        assertThat(new BigDecimal(usage.get("unitPrice").asText())).isEqualByComparingTo("380.00");
        assertThat(new BigDecimal(usage.get("amount").asText())).isEqualByComparingTo("760.00");
        assertThat(usage.get("usedAt").asText()).isNotBlank();
    }
}
