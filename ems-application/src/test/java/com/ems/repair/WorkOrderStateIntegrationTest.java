package com.ems.repair;

import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.service.WorkOrderStateService;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T24 工单状态机（派工 / 转派 / 接单 / 撤销）与报修撤销集成测试。
 */
class WorkOrderStateIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private RpWorkOrderMapper workOrderMapper;

    @Autowired
    private WorkOrderStateService stateService;

    private long wsA;
    private long wsB;
    private long category;
    private long eqA1;
    private long eqB1;
    private SysUser equip;
    private SysUser tech01;
    private SysUser tech02;
    private SysUser techDisabled;
    private SysUser op01;
    private SysUser op02;
    private SysUser sup01;
    private SysUser admin;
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
        eqA1 = insertEquipmentRow(unique("EQ-A1"), category, lineA, wsA);
        eqB1 = insertEquipmentRow(unique("EQ-B1"), category, lineB, wsB);
        equip = insertUser(unique("equip"), "123456", Role.EQUIP_MANAGER, null, false, 1);
        tech01 = insertUser(unique("tech01"), "123456", Role.TECHNICIAN, repairDept, false, 1);
        tech02 = insertUser(unique("tech02"), "123456", Role.TECHNICIAN, repairDept, false, 1);
        techDisabled = insertUser(unique("techOff"), "123456", Role.TECHNICIAN, repairDept, false, 0);
        op01 = insertUser(unique("op01"), "123456", Role.OPERATOR, wsA, false, 1);
        op02 = insertUser(unique("op02"), "123456", Role.OPERATOR, wsB, false, 1);
        sup01 = insertUser(unique("sup"), "123456", Role.OPERATOR, wsA, true, 1);
        admin = insertUser(unique("admin"), "123456", Role.ADMIN, null, false, 1);
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", LocalDate.now());
    }

    private long insertRequest(long equipmentId, long deptId, long reporterId, int downtime) {
        jdbcTemplate.update("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, fault_desc, "
                        + "priority, is_downtime, downtime_start, status, created_at) "
                        + "VALUES (?, ?, ?, ?, '测试故障描述', 'NORMAL', ?, ?, 'SUBMITTED', NOW())",
                "BX-T-" + unique("N"), equipmentId, deptId, reporterId, downtime, downtime == 1 ? java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusHours(1)) : null);
        return lastId();
    }

    private long insertOrder(String status, Long assigneeId, long equipmentId, long deptId, Long requestId,
                             String priority, Integer assignedHoursAgo) {
        jdbcTemplate.update("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, dept_id, "
                        + "assignee_id, status, priority, assigned_at, version, reject_count, shortage_flag, created_at) "
                        + "VALUES (?, 'FAULT', ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, NOW())",
                "GD-T-" + unique("N"), requestId, equipmentId, deptId, assigneeId, status, priority,
                assignedHoursAgo == null ? null : java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusHours(assignedHoursAgo)));
        return lastId();
    }

    private void insertLock(long equipmentId, long workOrderId, long lockedBy) {
        jdbcTemplate.update("INSERT INTO rp_equipment_lock (equipment_id, work_order_id, locked_at, locked_by) "
                + "VALUES (?, ?, NOW(), ?)", equipmentId, workOrderId, lockedBy);
    }

    private long lastId() {
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0 : id;
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private MvcResult postAction(SysUser user, String path, Map<String, Object> payload,
                                 org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        var request = post(path).header("Authorization", bearer(user));
        if (payload != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(json(payload));
        }
        return mockMvc.perform(request).andExpect(expected).andReturn();
    }

    @Test
    void assign_pendingOrder_transitsToAssigned_andDoesNotTouchCursor() throws Exception {
        long requestId = insertRequest(eqA1, wsA, op01.getId(), 1);
        long orderId = insertOrder("PENDING", null, eqA1, wsA, requestId, "NORMAL", null);
        insertLock(eqA1, orderId, op01.getId());
        jdbcTemplate.update("UPDATE eq_equipment SET status='MAINTENANCE' WHERE id=?", eqA1);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("assigneeId", tech01.getId());
        payload.put("remark", "人工派工");
        MvcResult result = postAction(equip, "/api/work-orders/" + orderId + "/assign", payload, status().isOk());
        JsonNode data = body(result).get("data");
        assertThat(data.get("id").asLong()).isEqualTo(orderId);
        assertThat(data.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(data.get("statusLabel").asText()).isEqualTo("已派工");
        assertThat(data.get("version").asInt()).isEqualTo(1);
        assertThat(data.get("orderNo").asText()).startsWith("GD-T-");

        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id=?", orderId);
        assertThat(((Number) order.get("assignee_id")).longValue()).isEqualTo(tech01.getId());
        assertThat(order.get("assigned_at")).isNotNull();
        assertThat(((Number) order.get("version")).intValue()).isEqualTo(1);
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM rp_work_order_log WHERE work_order_id=? ORDER BY id ASC", orderId);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("action")).isEqualTo("ASSIGN");
        assertThat(logs.get(0).get("from_status")).isEqualTo("PENDING");
        assertThat(logs.get(0).get("to_status")).isEqualTo("ASSIGNED");
        assertThat(((Number) logs.get(0).get("operator_id")).longValue()).isEqualTo(equip.getId());
        assertThat(logs.get(0).get("remark")).isEqualTo("人工派工");
        // 人工派工不推进游标
        Integer cursorCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sch_dispatch_cursor WHERE duty_date=?", Integer.class, LocalDate.now());
        assertThat(cursorCount).isZero();
    }

    @Test
    void assign_rejectsInvalidStatusAssigneeAndRole() throws Exception {
        long reqAssigned = insertRequest(eqA1, wsA, op01.getId(), 0);
        long assignedOrder = insertOrder("ASSIGNED", tech01.getId(), eqA1, wsA, reqAssigned, "NORMAL", 1);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("assigneeId", tech02.getId());
        MvcResult wrongState = postAction(equip, "/api/work-orders/" + assignedOrder + "/assign", payload,
                status().isBadRequest());
        assertThat(body(wrongState).get("message").asText())
                .isEqualTo("当前工单状态为「已派工」，无法执行「派工」");

        long reqPending = insertRequest(eqA1, wsA, op01.getId(), 0);
        long pendingOrder = insertOrder("PENDING", null, eqA1, wsA, reqPending, "NORMAL", null);
        payload.put("assigneeId", op01.getId());
        MvcResult notTech = postAction(equip, "/api/work-orders/" + pendingOrder + "/assign", payload,
                status().isBadRequest());
        assertThat(body(notTech).get("message").asText()).contains("维修技术员");
        payload.put("assigneeId", techDisabled.getId());
        postAction(equip, "/api/work-orders/" + pendingOrder + "/assign", payload, status().isBadRequest());
        payload.put("assigneeId", 99999999L);
        postAction(equip, "/api/work-orders/" + pendingOrder + "/assign", payload, status().isBadRequest());
        payload.remove("assigneeId");
        postAction(equip, "/api/work-orders/" + pendingOrder + "/assign", payload, status().isBadRequest());
        payload.put("assigneeId", tech01.getId());
        // 非设备管理员不可派工
        postAction(op01, "/api/work-orders/" + pendingOrder + "/assign", payload, status().isForbidden());
        postAction(admin, "/api/work-orders/" + pendingOrder + "/assign", payload, status().isForbidden());
        postAction(equip, "/api/work-orders/99999999/assign", payload, status().isNotFound());
    }

    @Test
    void reassign_changesAssignee_keepsAssignedAt_andValidates() throws Exception {
        long requestId = insertRequest(eqA1, wsA, op01.getId(), 0);
        long orderId = insertOrder("ASSIGNED", tech01.getId(), eqA1, wsA, requestId, "NORMAL", 3);
        Timestamp assignedAtBefore = jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id=?", Timestamp.class, orderId);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("assigneeId", tech02.getId());
        payload.put("remark", "原技术员请假");
        MvcResult result = postAction(equip, "/api/work-orders/" + orderId + "/reassign", payload, status().isOk());
        assertThat(body(result).get("data").get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(body(result).get("data").get("version").asInt()).isEqualTo(1);

        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id=?", orderId);
        assertThat(((Number) order.get("assignee_id")).longValue()).isEqualTo(tech02.getId());
        Timestamp assignedAtAfter = jdbcTemplate.queryForObject(
                "SELECT assigned_at FROM rp_work_order WHERE id=?", Timestamp.class, orderId);
        assertThat(assignedAtAfter).isEqualTo(assignedAtBefore);
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM rp_work_order_log WHERE work_order_id=? ORDER BY id ASC", orderId);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("action")).isEqualTo("REASSIGN");
        assertThat(logs.get(0).get("from_status")).isEqualTo("ASSIGNED");
        assertThat(logs.get(0).get("to_status")).isEqualTo("ASSIGNED");
        assertThat(logs.get(0).get("remark")).isEqualTo("原技术员请假");

        // 同一技术员不可转派
        MvcResult same = postAction(equip, "/api/work-orders/" + orderId + "/reassign", payload,
                status().isBadRequest());
        assertThat(body(same).get("message").asText()).contains("不同");

        // PENDING 不可转派：状态机错误提示当前状态
        long reqPending = insertRequest(eqA1, wsA, op01.getId(), 0);
        long pendingOrder = insertOrder("PENDING", null, eqA1, wsA, reqPending, "NORMAL", null);
        MvcResult wrongState = postAction(equip, "/api/work-orders/" + pendingOrder + "/reassign", payload,
                status().isBadRequest());
        assertThat(body(wrongState).get("message").asText())
                .isEqualTo("当前工单状态为「待派工」，无法执行「转派」");
        postAction(op01, "/api/work-orders/" + orderId + "/reassign", payload, status().isForbidden());
    }

    @Test
    void accept_byAssignee_transitsToInProgress_andOwnershipChecked() throws Exception {
        long requestId = insertRequest(eqA1, wsA, op01.getId(), 0);
        long orderId = insertOrder("ASSIGNED", tech01.getId(), eqA1, wsA, requestId, "NORMAL", 1);

        // 非本人技术员 403
        MvcResult other = postAction(tech02, "/api/work-orders/" + orderId + "/accept", null,
                status().isForbidden());
        assertThat(body(other).get("message").asText()).isEqualTo("无权操作他人的工单");

        MvcResult result = postAction(tech01, "/api/work-orders/" + orderId + "/accept", null, status().isOk());
        assertThat(body(result).get("data").get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(body(result).get("data").get("statusLabel").asText()).isEqualTo("维修中");
        assertThat(body(result).get("data").get("version").asInt()).isEqualTo(1);
        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id=?", orderId);
        assertThat(order.get("accepted_at")).isNotNull();
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM rp_work_order_log WHERE work_order_id=? ORDER BY id ASC", orderId);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("action")).isEqualTo("ACCEPT");
        assertThat(((Number) logs.get(0).get("operator_id")).longValue()).isEqualTo(tech01.getId());

        // 重复接单：当前状态不允许
        MvcResult again = postAction(tech01, "/api/work-orders/" + orderId + "/accept", null,
                status().isBadRequest());
        assertThat(body(again).get("message").asText())
                .isEqualTo("当前工单状态为「维修中」，无法执行「接单」");

        // PENDING 工单接单：状态错误（400）
        long reqPending = insertRequest(eqA1, wsA, op01.getId(), 0);
        long pendingOrder = insertOrder("PENDING", null, eqA1, wsA, reqPending, "NORMAL", null);
        MvcResult pendingAccept = postAction(tech01, "/api/work-orders/" + pendingOrder + "/accept", null,
                status().isBadRequest());
        assertThat(body(pendingAccept).get("message").asText())
                .isEqualTo("当前工单状态为「待派工」，无法执行「接单」");
        // 设备管理员/运维不可接单
        postAction(equip, "/api/work-orders/" + orderId + "/accept", null, status().isForbidden());
    }

    @Test
    void cancel_byReporterOrManager_releasesLockRecalcsDevice_andMarksRequestCancelled() throws Exception {
        long requestId = insertRequest(eqA1, wsA, op01.getId(), 1);
        long orderId = insertOrder("ASSIGNED", tech01.getId(), eqA1, wsA, requestId, "NORMAL", 1);
        insertLock(eqA1, orderId, op01.getId());
        jdbcTemplate.update("UPDATE eq_equipment SET status='MAINTENANCE' WHERE id=?", eqA1);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reason", "设备误报，实际正常");

        // 非报修人且非设备管理员 403
        postAction(op02, "/api/work-orders/" + orderId + "/cancel", payload, status().isForbidden());
        postAction(tech01, "/api/work-orders/" + orderId + "/cancel", payload, status().isForbidden());
        postAction(admin, "/api/work-orders/" + orderId + "/cancel", payload, status().isForbidden());

        // 缺少取消原因 400
        MvcResult noReason = postAction(op01, "/api/work-orders/" + orderId + "/cancel", Map.of(),
                status().isBadRequest());
        assertThat(body(noReason).get("message").asText()).isEqualTo("请填写取消原因");

        MvcResult result = postAction(op01, "/api/work-orders/" + orderId + "/cancel", payload, status().isOk());
        assertThat(body(result).get("data").get("status").asText()).isEqualTo("CANCELLED");
        assertThat(body(result).get("data").get("statusLabel").asText()).isEqualTo("已取消");

        Map<String, Object> order = jdbcTemplate.queryForMap("SELECT * FROM rp_work_order WHERE id=?", orderId);
        assertThat(order.get("cancelled_at")).isNotNull();
        assertThat(order.get("cancel_reason")).isEqualTo("设备误报，实际正常");
        assertThat(((Number) order.get("equipment_restored")).intValue()).isEqualTo(1);
        Integer lockCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id=?", Integer.class, eqA1);
        assertThat(lockCount).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id=?", String.class, eqA1))
                .isEqualTo("RUNNING");
        Map<String, Object> request = jdbcTemplate.queryForMap("SELECT * FROM rp_request WHERE id=?", requestId);
        assertThat(request.get("status")).isEqualTo("CANCELLED");
        assertThat(request.get("cancel_reason")).isEqualTo("设备误报，实际正常");
        assertThat(request.get("cancelled_at")).isNotNull();
        List<Map<String, Object>> logs = jdbcTemplate.queryForList(
                "SELECT * FROM rp_work_order_log WHERE work_order_id=? ORDER BY id ASC", orderId);
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).get("action")).isEqualTo("CANCEL");
        assertThat(logs.get(0).get("from_status")).isEqualTo("ASSIGNED");
        assertThat(logs.get(0).get("to_status")).isEqualTo("CANCELLED");

        // 终态不可再取消
        MvcResult again = postAction(equip, "/api/work-orders/" + orderId + "/cancel", payload,
                status().isBadRequest());
        assertThat(body(again).get("message").asText()).contains("当前工单状态为「已取消」，无法执行「取消」");
    }

    @Test
    void cancel_managerOnPending_allowed_andInProgressRequiresEquipmentRestoredInM3() throws Exception {
        long reqPending = insertRequest(eqA1, wsA, op01.getId(), 0);
        long pendingOrder = insertOrder("PENDING", null, eqA1, wsA, reqPending, "NORMAL", null);
        insertLock(eqA1, pendingOrder, op01.getId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reason", "重复报修");
        postAction(equip, "/api/work-orders/" + pendingOrder + "/cancel", payload, status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_work_order WHERE id=?", String.class,
                pendingOrder)).isEqualTo("CANCELLED");

        // M3：维修中且停机的工单取消必须选择设备是否已恢复
        long reqProgress = insertRequest(eqA1, wsA, op01.getId(), 1);
        long progressOrder = insertOrder("IN_PROGRESS", tech01.getId(), eqA1, wsA, reqProgress, "NORMAL", 1);
        insertLock(eqA1, progressOrder, op01.getId());
        jdbcTemplate.update("UPDATE eq_equipment SET status='MAINTENANCE' WHERE id=?", eqA1);
        MvcResult missing = postAction(equip, "/api/work-orders/" + progressOrder + "/cancel", payload,
                status().isBadRequest());
        assertThat(body(missing).get("message").asText()).isEqualTo("请选择设备是否已恢复运行");

        payload.put("equipmentRestored", false);
        postAction(equip, "/api/work-orders/" + progressOrder + "/cancel", payload, status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_work_order WHERE id=?", String.class,
                progressOrder)).isEqualTo("CANCELLED");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id=?", String.class, eqA1))
                .isEqualTo("MAINTENANCE");
        assertThat(jdbcTemplate.queryForObject("SELECT manual_maintenance FROM eq_equipment WHERE id=?",
                Integer.class, eqA1)).isEqualTo(1);
    }

    @Test
    void repairCancel_endpointPermissionAndState() throws Exception {
        long requestId = insertRequest(eqA1, wsA, op01.getId(), 1);
        long orderId = insertOrder("ASSIGNED", tech01.getId(), eqA1, wsA, requestId, "NORMAL", 1);
        insertLock(eqA1, orderId, op01.getId());
        jdbcTemplate.update("UPDATE eq_equipment SET status='MAINTENANCE' WHERE id=?", eqA1);

        // 非本人操作员不可撤销
        postAction(op02, "/api/repairs/" + requestId + "/cancel", Map.of(), status().isForbidden());
        postAction(tech01, "/api/repairs/" + requestId + "/cancel", Map.of(), status().isForbidden());

        MvcResult result = postAction(op01, "/api/repairs/" + requestId + "/cancel", Map.of(), status().isOk());
        assertThat(body(result).get("data").get("status").asText()).isEqualTo("CANCELLED");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_request WHERE id=?", String.class, requestId))
                .isEqualTo("CANCELLED");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM eq_equipment WHERE id=?", String.class, eqA1))
                .isEqualTo("RUNNING");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rp_equipment_lock WHERE equipment_id=?", Integer.class, eqA1)).isZero();

        // 已开工工单报修人不可撤销（403）；设备管理员可取消（未停机无需 equipmentRestored）
        long reqProgress = insertRequest(eqA1, wsA, op01.getId(), 0);
        long progressOrder = insertOrder("IN_PROGRESS", tech01.getId(), eqA1, wsA, reqProgress, "NORMAL", 1);
        insertLock(eqA1, progressOrder, op01.getId());
        MvcResult rejected = postAction(op01, "/api/repairs/" + reqProgress + "/cancel", Map.of(),
                status().isForbidden());
        assertThat(body(rejected).get("message").asText()).isEqualTo("仅设备管理员可取消已开工工单");
        postAction(equip, "/api/repairs/" + reqProgress + "/cancel", Map.of("reason", "管理员取消"),
                status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM rp_request WHERE id=?", String.class,
                reqProgress)).isEqualTo("CANCELLED");
        // 设备管理员可撤销待派工报修（换一台设备构造，避免与进行中工单的设备锁冲突）
        long reqPending = insertRequest(eqB1, wsB, op02.getId(), 0);
        long pendingOrder = insertOrder("PENDING", null, eqB1, wsB, reqPending, "NORMAL", null);
        insertLock(eqB1, pendingOrder, op02.getId());
        postAction(equip, "/api/repairs/" + reqPending + "/cancel", Map.of(), status().isOk());
        postAction(op01, "/api/repairs/99999999/cancel", Map.of(), status().isNotFound());
    }

    @Test
    void optimisticVersionConflict_returns409() {
        long requestId = insertRequest(eqA1, wsA, op01.getId(), 0);
        long orderId = insertOrder("ASSIGNED", tech01.getId(), eqA1, wsA, requestId, "NORMAL", 1);
        RpWorkOrder stale = workOrderMapper.selectById(orderId);
        // 模拟并发：另一事务已先更新版本
        jdbcTemplate.update("UPDATE rp_work_order SET version = version + 1 WHERE id=?", orderId);
        UserContext techContext = new UserContext(tech01.getId(), Role.TECHNICIAN, repairDept, false);
        assertThatThrownBy(() -> stateService.applyTransition(stale, WorkOrderAction.ACCEPT, techContext, null,
                WorkOrderStatus.IN_PROGRESS, null))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> {
                    BizException biz = (BizException) ex;
                    assertThat(biz.getCode()).isEqualTo(409);
                    assertThat(biz.getMessage()).isEqualTo("工单已被他人更新，请刷新后重试");
                });
    }

    @Test
    void assign_rejectedByNonManagerRole_andUnknownOrder404() throws Exception {
        Map<String, Object> payload = Map.of("assigneeId", tech01.getId());
        postAction(sup01, "/api/work-orders/1/assign", payload, status().isForbidden());
        postAction(equip, "/api/work-orders/99999999/accept", null, status().isForbidden());
        mockMvc.perform(post("/api/work-orders/99999999/accept").header("Authorization", bearer(tech01)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/work-orders/" + insertOrder("PENDING", null, eqB1, wsB,
                        insertRequest(eqB1, wsB, op02.getId(), 0), "NORMAL", null) + "/assign")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }
}
