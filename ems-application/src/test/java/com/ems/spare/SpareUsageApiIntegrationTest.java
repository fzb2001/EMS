package com.ems.spare;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T35 备件领用：原子扣减、库存不足拦截、流水、领用记录范围与权限。
 */
class SpareUsageApiIntegrationTest extends IntegrationTestSupport {

    private SysDepartment dept;
    private SysDepartment dept2;
    private SysUser tech;
    private SysUser tech2;
    private SysUser manager;
    private SysUser admin;
    private SysUser op;
    private long equipmentId;

    @BeforeEach
    void setUp() {
        dept = insertDept("一车间", unique("D1"));
        dept2 = insertDept("二车间", unique("D2"));
        tech = insertUser("tech_u", "123456", Role.TECHNICIAN, null, false, 1);
        tech2 = insertUser("tech_u2", "123456", Role.TECHNICIAN, null, false, 1);
        manager = insertUser("equip_u", "123456", Role.EQUIP_MANAGER, null, false, 1);
        admin = insertUser("admin_u", "123456", Role.ADMIN, null, false, 1);
        op = insertUser("op_u", "123456", Role.OPERATOR, dept.getId(), false, 1);
        equipmentId = insertEquipmentRow("EQ-U-" + unique("x"), 1, 1, dept.getId());
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private long createPart(String name, String price, int stock) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("spec", "SKF-6205");
        body.put("unit", "个");
        body.put("price", new BigDecimal(price));
        body.put("stockQty", stock);
        body.put("safetyStock", 1);
        MvcResult result = mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON).content(json(body)))
                .andExpect(status().isOk()).andReturn();
        return data(result).get("id").asLong();
    }

    private long insertWorkOrder(String status, Long assigneeId, long deptId) {
        String orderNo = "GD-U-" + unique("n");
        jdbcTemplate.update("INSERT INTO rp_work_order (order_no, order_type, equipment_id, dept_id, assignee_id, "
                        + "status, priority, version, reject_count, shortage_flag) VALUES (?, 'FAULT', ?, ?, ?, ?, "
                        + "'NORMAL', 0, 0, 0)",
                orderNo, equipmentId, deptId, assigneeId, status);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    private Map<String, Object> usageBody(long workOrderId, long partId, Integer quantity) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("workOrderId", workOrderId);
        body.put("partId", partId);
        body.put("quantity", quantity);
        return body;
    }

    @Test
    void usePart_success_deductsStock_andWritesUsageAndOutLog() throws Exception {
        long partId = createPart("主轴轴承", "380.00", 5);
        long orderId = insertWorkOrder("IN_PROGRESS", tech.getId(), dept.getId());

        MvcResult result = mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(orderId, partId, 2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.stockQtyAfter").value(3))
                .andReturn();
        JsonNode data = data(result);
        long usageId = data.get("usageId").asLong();
        assertThat(usageId).isPositive();
        assertThat(new BigDecimal(data.get("amount").asText())).isEqualByComparingTo("760.00");

        assertThat(jdbcTemplate.queryForObject("SELECT stock_qty FROM sp_part WHERE id = ?", Integer.class, partId))
                .isEqualTo(3);
        Map<String, Object> usage = jdbcTemplate.queryForMap("SELECT * FROM sp_usage WHERE id = ?", usageId);
        assertThat(((Number) usage.get("work_order_id")).longValue()).isEqualTo(orderId);
        assertThat(((Number) usage.get("part_id")).longValue()).isEqualTo(partId);
        assertThat(((Number) usage.get("quantity")).intValue()).isEqualTo(2);
        assertThat(new BigDecimal(usage.get("unit_price").toString())).isEqualByComparingTo("380.00");
        assertThat(new BigDecimal(usage.get("amount").toString())).isEqualByComparingTo("760.00");
        assertThat(((Number) usage.get("used_by")).longValue()).isEqualTo(tech.getId());

        JsonNode logs = data(mockMvc.perform(get("/api/stock-logs").header("Authorization", bearer(manager))
                        .param("partId", String.valueOf(partId)))
                .andExpect(status().isOk()).andReturn());
        assertThat(logs.get("total").asInt()).isEqualTo(2);
        JsonNode out = logs.get("list").get(0);
        assertThat(out.get("changeType").asText()).isEqualTo("OUT");
        assertThat(out.get("changeTypeLabel").asText()).isEqualTo("领用");
        assertThat(out.get("quantity").asInt()).isEqualTo(2);
        assertThat(out.get("beforeQty").asInt()).isEqualTo(5);
        assertThat(out.get("afterQty").asInt()).isEqualTo(3);
        assertThat(out.get("refId").asLong()).isEqualTo(usageId);
        assertThat(out.get("remark").asText()).isEqualTo("领用");
        assertThat(out.get("operatorName").asText()).isEqualTo(tech.getRealName());
    }

    @Test
    void usePart_insufficientStock_returns400WithPartNameCurrentAndRequested_andLeavesStockUnchanged()
            throws Exception {
        long partId = createPart("主轴轴承", "380.00", 1);
        long orderId = insertWorkOrder("IN_PROGRESS", tech.getId(), dept.getId());

        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(orderId, partId, 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("库存不足：主轴轴承 当前库存 1，申请数量 2"));
        assertThat(jdbcTemplate.queryForObject("SELECT stock_qty FROM sp_part WHERE id = ?", Integer.class, partId))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sp_usage WHERE work_order_id = ?",
                Integer.class, orderId)).isEqualTo(0);
        // 初始库存 1 条日志，领用失败不新增流水
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sp_stock_log WHERE part_id = ?",
                Integer.class, partId)).isEqualTo(1);

        // 恰好领完剩余库存成功，再领即 400
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(orderId, partId, 1))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQtyAfter").value(0));
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(orderId, partId, 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("库存不足：主轴轴承 当前库存 0，申请数量 1"));
    }

    @Test
    void usePart_validatesQuantityOrderStatusAssigneeAndPartState() throws Exception {
        long partId = createPart("联轴器", "120.00", 10);
        long inProgress = insertWorkOrder("IN_PROGRESS", tech.getId(), dept.getId());
        long waitingConfirm = insertWorkOrder("WAITING_CONFIRM", tech.getId(), dept.getId());
        long assigned = insertWorkOrder("ASSIGNED", tech.getId(), dept.getId());

        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(inProgress, partId, 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("领用数量必须大于 0"));
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(inProgress, partId, -1))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(assigned, partId, 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("当前工单状态为「已派工」，无法领用备件"));

        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech2))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(inProgress, partId, 1))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("无权为他人工单领用备件"));

        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(99999999, partId, 1))))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(inProgress, 99999999, 1))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("备件不存在"));

        // 待确认状态仍可领用
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(usageBody(waitingConfirm, partId, 1))))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT stock_qty FROM sp_part WHERE id = ?", Integer.class, partId))
                .isEqualTo(9);

        // 非技术员不可领用
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(op))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(inProgress, partId, 1))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(inProgress, partId, 1))))
                .andExpect(status().isForbidden());
    }

    @Test
    void usageList_scopedByRole_andSupportsFilters() throws Exception {
        long partId = createPart("密封圈", "20.00", 10);
        long order1 = insertWorkOrder("IN_PROGRESS", tech.getId(), dept.getId());
        long order2 = insertWorkOrder("IN_PROGRESS", tech2.getId(), dept2.getId());

        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(order1, partId, 1))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/spare-usages").header("Authorization", bearer(tech2))
                        .contentType(MediaType.APPLICATION_JSON).content(json(usageBody(order2, partId, 3))))
                .andExpect(status().isOk());

        JsonNode mine = data(mockMvc.perform(get("/api/spare-usages").header("Authorization", bearer(tech)))
                .andExpect(status().isOk()).andReturn());
        assertThat(mine.get("total").asInt()).isEqualTo(1);
        JsonNode row = mine.get("list").get(0);
        assertThat(row.get("workOrderId").asLong()).isEqualTo(order1);
        assertThat(row.get("orderNo").asText()).startsWith("GD-U-");
        assertThat(row.get("equipmentName").asText()).startsWith("设备-");
        assertThat(row.get("partId").asLong()).isEqualTo(partId);
        assertThat(row.get("partNo").asText()).startsWith("PJ-");
        assertThat(row.get("partName").asText()).isEqualTo("密封圈");
        assertThat(row.get("quantity").asInt()).isEqualTo(1);
        assertThat(new BigDecimal(row.get("unitPrice").asText())).isEqualByComparingTo("20.00");
        assertThat(new BigDecimal(row.get("amount").asText())).isEqualByComparingTo("20.00");
        assertThat(row.get("usedBy").asLong()).isEqualTo(tech.getId());
        assertThat(row.get("usedByName").asText()).isEqualTo(tech.getRealName());

        JsonNode all = data(mockMvc.perform(get("/api/spare-usages").header("Authorization", bearer(manager)))
                .andExpect(status().isOk()).andReturn());
        assertThat(all.get("total").asInt()).isEqualTo(2);

        JsonNode byOrder = data(mockMvc.perform(get("/api/spare-usages").header("Authorization", bearer(manager))
                        .param("workOrderId", String.valueOf(order2)))
                .andExpect(status().isOk()).andReturn());
        assertThat(byOrder.get("total").asInt()).isEqualTo(1);
        assertThat(byOrder.get("list").get(0).get("usedBy").asLong()).isEqualTo(tech2.getId());

        JsonNode byPart = data(mockMvc.perform(get("/api/spare-usages").header("Authorization", bearer(admin))
                        .param("partId", String.valueOf(partId)))
                .andExpect(status().isOk()).andReturn());
        assertThat(byPart.get("total").asInt()).isEqualTo(2);

        JsonNode outOfRange = data(mockMvc.perform(get("/api/spare-usages").header("Authorization", bearer(manager))
                        .param("startDate", "2099-01-01").param("endDate", "2099-01-02"))
                .andExpect(status().isOk()).andReturn());
        assertThat(outOfRange.get("total").asInt()).isEqualTo(0);

        mockMvc.perform(get("/api/spare-usages").header("Authorization", bearer(op)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/spare-usages"))
                .andExpect(status().isUnauthorized());
    }
}
