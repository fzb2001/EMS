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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T24/T25/T26 工单查询与报修查询、扫码摘要、SPI 集成测试（对应 AC-02 / AC-05 / AC-08）。
 */
class WorkOrderQueryIntegrationTest extends IntegrationTestSupport {

    private long wsA;
    private long wsB;
    private long category;
    private long eqA1;
    private long eqA2;
    private long eqB1;
    private SysUser equip;
    private SysUser tech01;
    private SysUser tech02;
    private SysUser op01;
    private SysUser op02;
    private SysUser sup01;
    private SysUser admin;
    private long repairDept;

    private long o1;
    private long o2;
    private long o3;
    private long o4;
    private long o5;
    private long o6;
    private long r1;
    private long r2;
    private long r3;
    private long r4;
    private long r5;
    private long r6;
    private String o1No;
    private String o1Desc = "主轴异响明显并伴随振动";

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
        eqA1 = insertEquipmentWithName("CNC 加工中心一", "EQ-A1-" + unique("C"), category, lineA, wsA);
        eqA2 = insertEquipmentWithName("数控车床二", "EQ-A2-" + unique("C"), category, lineA, wsA);
        eqB1 = insertEquipmentWithName("六轴焊接机器人", "EQ-B1-" + unique("C"), category, lineB, wsB);
        equip = insertUser(unique("equip"), "123456", Role.EQUIP_MANAGER, null, false, 1);
        tech01 = insertUser(unique("tech01"), "123456", Role.TECHNICIAN, repairDept, false, 1);
        tech02 = insertUser(unique("tech02"), "123456", Role.TECHNICIAN, repairDept, false, 1);
        op01 = insertUser(unique("op01"), "123456", Role.OPERATOR, wsA, false, 1);
        op02 = insertUser(unique("op02"), "123456", Role.OPERATOR, wsB, false, 1);
        sup01 = insertUser(unique("sup"), "123456", Role.OPERATOR, wsA, true, 1);
        admin = insertUser(unique("admin"), "123456", Role.ADMIN, null, false, 1);
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", LocalDate.now());
    }

    private long insertEquipmentWithName(String name, String code, long categoryId, long locationId, long deptId) {
        jdbcTemplate.update("INSERT INTO eq_equipment (code, name, category_id, location_id, dept_id, status) "
                + "VALUES (?, ?, ?, ?, ?, 'RUNNING')", code, name, categoryId, locationId, deptId);
        return lastId();
    }

    private long lastId() {
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0 : id;
    }

    private long insertRequest(long equipmentId, long deptId, long reporterId, String priority, int downtime,
                               LocalDateTime createdAt, String faultDesc, String photosJson) {
        jdbcTemplate.update("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, fault_desc, "
                        + "priority, is_downtime, downtime_start, photos, status, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?)",
                unique("BX-T"), equipmentId, deptId, reporterId, faultDesc, priority, downtime,
                downtime == 1 ? java.sql.Timestamp.valueOf(createdAt) : null,
                photosJson, java.sql.Timestamp.valueOf(createdAt));
        return lastId();
    }

    private long insertOrder(long requestId, long equipmentId, long deptId, Long assigneeId, String status,
                             String priority, LocalDateTime assignedAt, LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, dept_id, "
                        + "assignee_id, status, priority, assigned_at, accepted_at, version, reject_count, "
                        + "shortage_flag, created_at) VALUES (?, 'FAULT', ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, ?)",
                unique("GD-T"), requestId, equipmentId, deptId, assigneeId, status, priority,
                assignedAt == null ? null : java.sql.Timestamp.valueOf(assignedAt),
                "IN_PROGRESS".equals(status) || "WAITING_CONFIRM".equals(status)
                        ? java.sql.Timestamp.valueOf(assignedAt == null ? createdAt : assignedAt.plusMinutes(10)) : null,
                java.sql.Timestamp.valueOf(createdAt));
        return lastId();
    }

    private void insertLog(long orderId, String action, String from, String to, long operatorId, String remark,
                           LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO rp_work_order_log (work_order_id, action, from_status, to_status, "
                        + "operator_id, remark, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                orderId, action, from, to, operatorId, remark, java.sql.Timestamp.valueOf(createdAt));
    }

    /** 构造 6 张工单：o1/o6 及 o5 超时，o2 未超时（1h），o3 非紧急，o4 维修中；o5 属于二车间 */
    private void seedSixOrders() {
        LocalDateTime now = LocalDateTime.now();
        r1 = insertRequest(eqA1, wsA, op01.getId(), "URGENT", 1, now.minusHours(5), o1Desc,
                "[\"/uploads/a.jpg\",\"/uploads/b.jpg\"]");
        o1 = insertOrder(r1, eqA1, wsA, tech01.getId(), "ASSIGNED", "URGENT", now.minusHours(3), now.minusHours(5));
        o1No = jdbcTemplate.queryForObject("SELECT order_no FROM rp_work_order WHERE id=?", String.class, o1);

        r2 = insertRequest(eqA2, wsA, op01.getId(), "NORMAL", 0, now.minusHours(3), "一般故障描述二", null);
        o2 = insertOrder(r2, eqA2, wsA, tech02.getId(), "ASSIGNED", "NORMAL", now.minusHours(1), now.minusHours(3));

        r3 = insertRequest(eqA1, wsA, sup01.getId(), "LOW", 0, now.minusHours(2), "低级故障描述三", null);
        o3 = insertOrder(r3, eqA1, wsA, tech01.getId(), "ASSIGNED", "LOW", now.minusHours(5), now.minusHours(2));

        r4 = insertRequest(eqA1, wsA, op01.getId(), "URGENT", 1, now.minusHours(1), "维修中的紧急单四", null);
        o4 = insertOrder(r4, eqA1, wsA, tech01.getId(), "IN_PROGRESS", "URGENT", now.minusHours(4), now.minusHours(1));

        r5 = insertRequest(eqB1, wsB, op02.getId(), "URGENT", 1, now.minusHours(6), "二车间紧急单五", null);
        o5 = insertOrder(r5, eqB1, wsB, tech02.getId(), "ASSIGNED", "URGENT", now.minusHours(3), now.minusHours(6));

        r6 = insertRequest(eqA2, wsA, sup01.getId(), "URGENT", 0, now.minusHours(4), "超时紧急单六", null);
        o6 = insertOrder(r6, eqA2, wsA, tech02.getId(), "ASSIGNED", "URGENT", now.minusHours(3), now.minusHours(4));
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private List<Long> ids(JsonNode page) {
        List<Long> list = new ArrayList<>();
        for (JsonNode item : page.get("list")) {
            list.add(item.get("id").asLong());
        }
        return list;
    }

    private List<Long> arrayIds(JsonNode array) {
        List<Long> list = new ArrayList<>();
        for (JsonNode item : array) {
            list.add(item.get("id").asLong());
        }
        return list;
    }

    @Test
    void workOrderList_dataScopeByRole_andItemFields() throws Exception {
        seedSixOrders();
        JsonNode equipPage = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .header("Authorization", bearer(equip))).andExpect(status().isOk()).andReturn());
        assertThat(equipPage.get("total").asLong()).isEqualTo(6);
        assertThat(data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .header("Authorization", bearer(admin))).andExpect(status().isOk()).andReturn())
                .get("total").asLong()).isEqualTo(6);

        JsonNode op01Page = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .header("Authorization", bearer(op01))).andExpect(status().isOk()).andReturn());
        assertThat(op01Page.get("total").asLong()).isEqualTo(5);
        assertThat(ids(op01Page)).doesNotContain(o5);
        mockMvc.perform(get("/api/work-orders/" + o5).header("Authorization", bearer(op01)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/work-orders/" + o1).header("Authorization", bearer(op01)))
                .andExpect(status().isOk());

        JsonNode op02Page = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .header("Authorization", bearer(op02))).andExpect(status().isOk()).andReturn());
        assertThat(ids(op02Page)).containsExactly(o5);

        JsonNode tech01Page = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .header("Authorization", bearer(tech01))).andExpect(status().isOk()).andReturn());
        assertThat(tech01Page.get("total").asLong()).isEqualTo(3);
        assertThat(ids(tech01Page)).containsExactlyInAnyOrder(o1, o3, o4);
        mockMvc.perform(get("/api/work-orders/" + o2).header("Authorization", bearer(tech01)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/work-orders/" + o1).header("Authorization", bearer(tech01)))
                .andExpect(status().isOk());

        // 列表项字段
        JsonNode item1 = null;
        for (JsonNode item : equipPage.get("list")) {
            if (item.get("id").asLong() == o1) {
                item1 = item;
            }
        }
        assertThat(item1).isNotNull();
        assertThat(item1.get("orderNo").asText()).isEqualTo(o1No);
        assertThat(item1.get("orderType").asText()).isEqualTo("FAULT");
        assertThat(item1.get("equipmentName").asText()).isEqualTo("CNC 加工中心一");
        assertThat(item1.get("equipmentCode").asText()).startsWith("EQ-A1-");
        assertThat(item1.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(item1.get("statusLabel").asText()).isEqualTo("已派工");
        assertThat(item1.get("priority").asText()).isEqualTo("URGENT");
        assertThat(item1.get("priorityLabel").asText()).isEqualTo("紧急");
        assertThat(item1.get("assigneeId").asLong()).isEqualTo(tech01.getId());
        assertThat(item1.get("assigneeName").asText()).isEqualTo(tech01.getRealName());
        assertThat(item1.get("downtime").asBoolean()).isTrue();
        assertThat(item1.get("overdue").asBoolean()).isTrue();
        assertThat(item1.get("faultDesc").asText()).isEqualTo(o1Desc);
    }

    @Test
    void workOrderList_overdueComputation_orderAndFilters() throws Exception {
        seedSixOrders();
        JsonNode page = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .header("Authorization", bearer(equip))).andExpect(status().isOk()).andReturn());
        // 超时置顶（createdAt 倒序）：o6, o1, o5；非超时按 createdAt 倒序：o4, o3, o2
        assertThat(ids(page)).containsExactly(o6, o1, o5, o4, o3, o2);

        JsonNode overdueOnly = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .param("overdueOnly", "true").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(ids(overdueOnly)).containsExactly(o6, o1, o5);

        JsonNode asc = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                        .param("sort", "createdAt,asc").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        // 超时组在前（createdAt 升序）：o5, o1, o6；其余升序：o2, o3, o4
        assertThat(ids(asc)).containsExactly(o5, o1, o6, o2, o3, o4);

        // 过滤
        assertThat(data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("status", "ASSIGNED").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(5);
        assertThat(data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("status", "ASSIGNED,IN_PROGRESS").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(6);
        assertThat(data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("priority", "URGENT").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(4);
        assertThat(data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("orderNo", o1No.substring(4)).header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(1);
        String eqA1Code = jdbcTemplate.queryForObject("SELECT code FROM eq_equipment WHERE id=?", String.class, eqA1);
        JsonNode byEquipment = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("equipmentKeyword", eqA1Code).header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(ids(byEquipment)).containsExactlyInAnyOrder(o1, o3, o4);
        assertThat(data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("assigneeId", String.valueOf(tech01.getId())).header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(3);
        assertThat(data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("deptId", String.valueOf(wsB)).header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(1);

        // 日期区间过滤（用固定历史日期数据，避免跨零点抖动）
        LocalDate oldDate = LocalDate.now().minusDays(10);
        long oldReq = insertRequest(eqA2, wsA, op01.getId(), "NORMAL", 0, oldDate.atTime(10, 0), "历史工单", null);
        long oldOrder = insertOrder(oldReq, eqA2, wsA, tech01.getId(), "CLOSED", "NORMAL",
                oldDate.atTime(10, 30), oldDate.atTime(10, 0));
        JsonNode byDate = data(mockMvc.perform(get("/api/work-orders").param("pageSize", "20")
                .param("startDate", oldDate.toString()).param("endDate", oldDate.toString())
                .header("Authorization", bearer(equip))).andExpect(status().isOk()).andReturn());
        assertThat(ids(byDate)).containsExactly(oldOrder);

        // 非法排序字段
        mockMvc.perform(get("/api/work-orders").param("sort", "drop table,asc")
                .header("Authorization", bearer(equip))).andExpect(status().isBadRequest());
    }

    @Test
    void myOrders_onlyOwnOrders_andRequiresTechnician() throws Exception {
        seedSixOrders();
        JsonNode all = data(mockMvc.perform(get("/api/work-orders/my").param("pageSize", "20")
                        .header("Authorization", bearer(tech01))).andExpect(status().isOk()).andReturn());
        assertThat(all.get("total").asLong()).isEqualTo(3);
        assertThat(ids(all)).containsExactlyInAnyOrder(o1, o3, o4);
        JsonNode assigned = data(mockMvc.perform(get("/api/work-orders/my").param("pageSize", "20")
                        .param("status", "ASSIGNED").header("Authorization", bearer(tech01)))
                .andExpect(status().isOk()).andReturn());
        assertThat(ids(assigned)).containsExactlyInAnyOrder(o1, o3);
        mockMvc.perform(get("/api/work-orders/my").header("Authorization", bearer(equip)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/work-orders/my").header("Authorization", bearer(op01)))
                .andExpect(status().isForbidden());
    }

    @Test
    void detail_aggregatesOrderRequestEquipmentLogs_andScopes() throws Exception {
        seedSixOrders();
        LocalDateTime now = LocalDateTime.now();
        insertLog(o1, "CREATE", null, "PENDING", op01.getId(), null, now.minusHours(5));
        insertLog(o1, "ASSIGN", "PENDING", "ASSIGNED", 0L, "自动派工", now.minusHours(5));
        insertLog(o1, "REASSIGN", "ASSIGNED", "ASSIGNED", equip.getId(), "原技术员请假", now.minusHours(4));

        JsonNode detail = data(mockMvc.perform(get("/api/work-orders/" + o1)
                        .header("Authorization", bearer(op01))).andExpect(status().isOk()).andReturn());
        assertThat(detail.get("id").asLong()).isEqualTo(o1);
        assertThat(detail.get("orderNo").asText()).isEqualTo(o1No);
        assertThat(detail.get("orderType").asText()).isEqualTo("FAULT");
        assertThat(detail.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(detail.get("statusLabel").asText()).isEqualTo("已派工");
        assertThat(detail.get("priority").asText()).isEqualTo("URGENT");
        assertThat(detail.get("priorityLabel").asText()).isEqualTo("紧急");
        assertThat(detail.get("assigneeId").asLong()).isEqualTo(tech01.getId());
        assertThat(detail.get("assigneeName").asText()).isEqualTo(tech01.getRealName());
        assertThat(detail.get("deptId").asLong()).isEqualTo(wsA);
        assertThat(detail.get("deptName").asText()).isEqualTo("一车间");
        assertThat(detail.get("overdue").asBoolean()).isTrue();
        assertThat(detail.get("equipment").get("id").asLong()).isEqualTo(eqA1);
        assertThat(detail.get("equipment").get("code").asText()).startsWith("EQ-A1-");
        assertThat(detail.get("equipment").get("name").asText()).isEqualTo("CNC 加工中心一");
        assertThat(detail.get("request").get("reporterId").asLong()).isEqualTo(op01.getId());
        assertThat(detail.get("request").get("reporterName").asText()).isEqualTo(op01.getRealName());
        assertThat(detail.get("request").get("faultDesc").asText()).isEqualTo(o1Desc);
        assertThat(detail.get("request").get("isDowntime").asBoolean()).isTrue();
        assertThat(detail.get("request").get("downtimeStart").isNull()).isFalse();
        assertThat(detail.get("request").get("photos").size()).isEqualTo(2);
        assertThat(detail.get("supplements")).isEmpty();
        assertThat(detail.get("usages")).isEmpty();

        JsonNode logs = detail.get("logs");
        assertThat(logs.size()).isEqualTo(3);
        assertThat(logs.get(0).get("action").asText()).isEqualTo("CREATE");
        assertThat(logs.get(0).get("actionLabel").asText()).isEqualTo("提交报修");
        assertThat(logs.get(0).get("operatorName").asText()).isEqualTo(op01.getRealName());
        assertThat(logs.get(1).get("action").asText()).isEqualTo("ASSIGN");
        assertThat(logs.get(1).get("actionLabel").asText()).isEqualTo("派工");
        assertThat(logs.get(1).get("operatorName").asText()).isEqualTo("系统");
        assertThat(logs.get(1).get("remark").asText()).isEqualTo("自动派工");
        assertThat(logs.get(2).get("action").asText()).isEqualTo("REASSIGN");
        assertThat(logs.get(2).get("operatorName").asText()).isEqualTo(equip.getRealName());

        // 跨车间操作员 403；非本人工单技术员 403；管理员可看
        mockMvc.perform(get("/api/work-orders/" + o1).header("Authorization", bearer(op02)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/work-orders/" + o2).header("Authorization", bearer(tech01)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/work-orders/" + o5).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/work-orders/99999999").header("Authorization", bearer(equip)))
                .andExpect(status().isNotFound());
    }

    @Test
    void repairList_dataScopeFiltersAndFields() throws Exception {
        seedSixOrders();
        JsonNode equipPage = data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .header("Authorization", bearer(equip))).andExpect(status().isOk()).andReturn());
        assertThat(equipPage.get("total").asLong()).isEqualTo(6);
        JsonNode op01Page = data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .header("Authorization", bearer(op01))).andExpect(status().isOk()).andReturn());
        assertThat(op01Page.get("total").asLong()).isEqualTo(5);
        assertThat(ids(op01Page)).doesNotContain(r5);
        JsonNode op02Page = data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .header("Authorization", bearer(op02))).andExpect(status().isOk()).andReturn());
        assertThat(ids(op02Page)).containsExactly(r5);
        // 技术员不可访问报修单列表
        mockMvc.perform(get("/api/repairs").header("Authorization", bearer(tech01)))
                .andExpect(status().isForbidden());

        // 过滤
        String eqA1Code = jdbcTemplate.queryForObject("SELECT code FROM eq_equipment WHERE id=?", String.class, eqA1);
        JsonNode byKeyword = data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .param("keyword", eqA1Code).header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(ids(byKeyword)).containsExactlyInAnyOrder(r1, r3, r4);
        assertThat(data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .param("equipmentId", String.valueOf(eqA1)).header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(3);
        assertThat(data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .param("priority", "URGENT").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(4);
        assertThat(data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .param("deptId", String.valueOf(wsB)).header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(1);
        assertThat(data(mockMvc.perform(get("/api/repairs").param("pageSize", "20")
                        .param("status", "SUBMITTED").header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn()).get("total").asLong()).isEqualTo(6);
        JsonNode paged = data(mockMvc.perform(get("/api/repairs").param("pageNum", "1").param("pageSize", "2")
                        .header("Authorization", bearer(equip))).andExpect(status().isOk()).andReturn());
        assertThat(paged.get("total").asLong()).isEqualTo(6);
        assertThat(paged.get("list").size()).isEqualTo(2);

        // 行字段与撤销可用性
        JsonNode item1 = null;
        JsonNode item4 = null;
        for (JsonNode item : equipPage.get("list")) {
            long id = item.get("id").asLong();
            if (id == r1) {
                item1 = item;
            }
            if (id == r4) {
                item4 = item;
            }
        }
        assertThat(item1).isNotNull();
        assertThat(item1.get("equipmentCode").asText()).startsWith("EQ-A1-");
        assertThat(item1.get("equipmentName").asText()).isEqualTo("CNC 加工中心一");
        assertThat(item1.get("reporterId").asLong()).isEqualTo(op01.getId());
        assertThat(item1.get("reporterName").asText()).isEqualTo(op01.getRealName());
        assertThat(item1.get("priorityLabel").asText()).isEqualTo("紧急");
        assertThat(item1.get("isDowntime").asBoolean()).isTrue();
        assertThat(item1.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(item1.get("statusLabel").asText()).isEqualTo("已提交");
        assertThat(item1.get("workOrderId").asLong()).isEqualTo(o1);
        assertThat(item1.get("orderNo").asText()).isEqualTo(o1No);
        assertThat(item1.get("orderStatus").asText()).isEqualTo("ASSIGNED");
        assertThat(item1.get("orderStatusLabel").asText()).isEqualTo("已派工");
        assertThat(item1.get("assigneeName").asText()).isEqualTo(tech01.getRealName());
        assertThat(item1.get("canCancel").asBoolean()).isTrue();
        assertThat(item4.get("orderStatus").asText()).isEqualTo("IN_PROGRESS");
        assertThat(item4.get("canCancel").asBoolean()).isFalse();
    }

    @Test
    void myRepairs_returnsOwnRequestsOrderedDesc() throws Exception {
        seedSixOrders();
        JsonNode mine = data(mockMvc.perform(get("/api/repairs/my").header("Authorization", bearer(op01)))
                .andExpect(status().isOk()).andReturn());
        assertThat(arrayIds(mine)).containsExactly(r4, r2, r1);
        assertThat(mine.get(0).get("workOrderId").asLong()).isEqualTo(o4);
        assertThat(mine.get(0).get("orderStatus").asText()).isEqualTo("IN_PROGRESS");
        assertThat(mine.get(0).get("canCancel").asBoolean()).isFalse();
        assertThat(mine.get(2).get("canCancel").asBoolean()).isTrue();
        JsonNode op02Mine = data(mockMvc.perform(get("/api/repairs/my").header("Authorization", bearer(op02)))
                .andExpect(status().isOk()).andReturn());
        assertThat(arrayIds(op02Mine)).containsExactly(r5);
        JsonNode techMine = data(mockMvc.perform(get("/api/repairs/my").header("Authorization", bearer(tech01)))
                .andExpect(status().isOk()).andReturn());
        assertThat(techMine.size()).isZero();
    }

    @Test
    void repairDetail_scopeAndContent() throws Exception {
        seedSixOrders();
        LocalDateTime now = LocalDateTime.now();
        insertLog(o1, "CREATE", null, "PENDING", op01.getId(), null, now.minusHours(5));
        insertLog(o1, "ASSIGN", "PENDING", "ASSIGNED", 0L, "自动派工", now.minusHours(5));

        JsonNode detail = data(mockMvc.perform(get("/api/repairs/" + r1).header("Authorization", bearer(op01)))
                .andExpect(status().isOk()).andReturn());
        assertThat(detail.get("id").asLong()).isEqualTo(r1);
        assertThat(detail.get("equipmentId").asLong()).isEqualTo(eqA1);
        assertThat(detail.get("equipmentCode").asText()).startsWith("EQ-A1-");
        assertThat(detail.get("reporterName").asText()).isEqualTo(op01.getRealName());
        assertThat(detail.get("faultDesc").asText()).isEqualTo(o1Desc);
        assertThat(detail.get("photos").size()).isEqualTo(2);
        assertThat(detail.get("isDowntime").asBoolean()).isTrue();
        assertThat(detail.get("canCancel").asBoolean()).isTrue();
        assertThat(detail.get("workOrder").get("id").asLong()).isEqualTo(o1);
        assertThat(detail.get("workOrder").get("orderNo").asText()).isEqualTo(o1No);
        assertThat(detail.get("workOrder").get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(detail.get("workOrder").get("assigneeName").asText()).isEqualTo(tech01.getRealName());
        assertThat(detail.get("workOrder").get("logs").size()).isEqualTo(2);

        mockMvc.perform(get("/api/repairs/" + r5).header("Authorization", bearer(op01)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/repairs/" + r1).header("Authorization", bearer(op02)))
                .andExpect(status().isForbidden());
        // 工单被指派技术员可查看对应报修详情；其他技术员 403
        mockMvc.perform(get("/api/repairs/" + r1).header("Authorization", bearer(tech01)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/repairs/" + r1).header("Authorization", bearer(tech02)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/repairs/" + r5).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/repairs/99999999").header("Authorization", bearer(equip)))
                .andExpect(status().isNotFound());
    }

    @Test
    void scanSummary_equipmentActiveOrder_andSpiProtection_updatesAfterCancel() throws Exception {
        // 当天排班 tech01
        jdbcTemplate.update("INSERT INTO sch_duty (duty_date, technician_id, remark, created_by, created_at) "
                + "VALUES (?, ?, NULL, ?, NOW())", LocalDate.now(), tech01.getId(), equip.getId());

        Map<String, Object> submit = new LinkedHashMap<>();
        submit.put("equipmentId", eqA1);
        submit.put("faultDesc", "扫码报修测试：主轴异响");
        submit.put("priority", "URGENT");
        submit.put("isDowntime", true);
        submit.put("photos", List.of("/uploads/p1.jpg"));
        MvcResult submitResult = mockMvc.perform(post("/api/repairs").header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content(json(submit)))
                .andExpect(status().isOk()).andReturn();
        JsonNode submitted = data(submitResult);
        long requestId = submitted.get("requestId").asLong();
        long orderId = submitted.get("workOrderId").asLong();
        String orderNo = submitted.get("orderNo").asText();
        assertThat(submitted.get("status").asText()).isEqualTo("ASSIGNED");

        String eqCode = jdbcTemplate.queryForObject("SELECT code FROM eq_equipment WHERE id=?", String.class, eqA1);
        JsonNode scan = data(mockMvc.perform(get("/api/equipments/scan").param("code", eqCode)
                        .header("Authorization", bearer(op01))).andExpect(status().isOk()).andReturn());
        assertThat(scan.get("equipment").get("status").asText()).isEqualTo("MAINTENANCE");
        JsonNode active = scan.get("activeOrder");
        assertThat(active).isNotNull();
        assertThat(active.get("id").asLong()).isEqualTo(orderId);
        assertThat(active.get("orderNo").asText()).isEqualTo(orderNo);
        assertThat(active.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(active.get("statusLabel").asText()).isEqualTo("已派工");
        assertThat(active.get("priority").asText()).isEqualTo("URGENT");
        assertThat(active.get("reporterName").asText()).isEqualTo(op01.getRealName());
        assertThat(active.get("faultDesc").asText()).isEqualTo("扫码报修测试：主轴异响");
        assertThat(active.get("assigneeName").asText()).isEqualTo(tech01.getRealName());

        // 设备详情 activeOrder 与 SPI 生效
        JsonNode eqDetail = data(mockMvc.perform(get("/api/equipments/" + eqA1)
                        .header("Authorization", bearer(op01))).andExpect(status().isOk()).andReturn());
        assertThat(eqDetail.get("activeOrder").get("orderNo").asText()).isEqualTo(orderNo);

        // 我的报修（H5）包含工单状态与撤销可用
        JsonNode mine = data(mockMvc.perform(get("/api/repairs/my").header("Authorization", bearer(op01)))
                .andExpect(status().isOk()).andReturn());
        assertThat(mine.size()).isEqualTo(1);
        assertThat(mine.get(0).get("workOrderId").asLong()).isEqualTo(orderId);
        assertThat(mine.get(0).get("orderStatus").asText()).isEqualTo("ASSIGNED");
        assertThat(mine.get(0).get("canCancel").asBoolean()).isTrue();

        // 撤销后：锁释放、设备恢复 RUNNING、扫码无活动工单、可再次报修
        mockMvc.perform(post("/api/repairs/" + requestId + "/cancel").header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        JsonNode scanAfter = data(mockMvc.perform(get("/api/equipments/scan").param("code", eqCode)
                        .header("Authorization", bearer(op01))).andExpect(status().isOk()).andReturn());
        assertThat(scanAfter.get("activeOrder").isNull()).isTrue();
        assertThat(scanAfter.get("equipment").get("status").asText()).isEqualTo("RUNNING");
        MvcResult resubmit = mockMvc.perform(post("/api/repairs").header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content(json(submit)))
                .andExpect(status().isOk()).andReturn();
        long newRequestId = data(resubmit).get("requestId").asLong();
        String newOrderNo = data(resubmit).get("orderNo").asText();
        assertThat(data(resubmit).get("status").asText()).isEqualTo("ASSIGNED");

        // 有活动工单：删除用户/删除设备均被拒绝（放在成功链路之后，避免 400 使 Spring 测试事务标记 rollback-only 影响后续嵌套事务）
        MvcResult delUser = mockMvc.perform(delete("/api/system/users/" + tech01.getId())
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(objectMapper.readTree(delUser.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("message").asText()).isEqualTo("该用户存在未完成工单，无法删除");
        MvcResult delReporter = mockMvc.perform(delete("/api/system/users/" + op01.getId())
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(objectMapper.readTree(delReporter.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("message").asText()).isEqualTo("该用户存在未完成工单，无法删除");
        MvcResult delEq = mockMvc.perform(delete("/api/equipments/" + eqA1).header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(objectMapper.readTree(delEq.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("message").asText()).contains(newOrderNo);

        // 再次撤销后可删除技术员（无活动工单）
        mockMvc.perform(post("/api/repairs/" + newRequestId + "/cancel").header("Authorization", bearer(op01))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/system/users/" + tech01.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
    }
}
