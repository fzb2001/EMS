package com.ems.spare;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysUser;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T34 备件台账：CRUD、库存调整（不产生负库存）、库存流水与权限。
 */
class SparePartApiIntegrationTest extends IntegrationTestSupport {

    private SysUser manager;
    private SysUser technician;
    private SysUser admin;

    @BeforeEach
    void setUp() {
        manager = insertUser("equip_sp", "123456", Role.EQUIP_MANAGER, null, false, 1);
        technician = insertUser("tech_sp", "123456", Role.TECHNICIAN, null, false, 1);
        admin = insertUser("admin_sp", "123456", Role.ADMIN, null, false, 1);
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private Map<String, Object> partBody(String name, String spec, String unit, Object price, int stock, int safety) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("spec", spec);
        body.put("unit", unit);
        body.put("price", price);
        body.put("stockQty", stock);
        body.put("safetyStock", safety);
        return body;
    }

    private long createPart(String name, Object price, int stock, int safety) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody(name, "规格A", "个", price, stock, safety))))
                .andExpect(status().isOk())
                .andReturn();
        return data(result).get("id").asLong();
    }

    private int stockOf(long partId) {
        Integer qty = jdbcTemplate.queryForObject("SELECT stock_qty FROM sp_part WHERE id = ?", Integer.class, partId);
        return qty == null ? 0 : qty;
    }

    @Test
    void createPart_generatesPartNo_andWritesInLogWhenInitialStockPositive() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("主轴轴承", "SKF-6205", "个", new BigDecimal("380.00"), 10, 3))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.name").value("主轴轴承"))
                .andExpect(jsonPath("$.data.stockQty").value(10))
                .andExpect(jsonPath("$.data.safetyStock").value(3))
                .andExpect(jsonPath("$.data.unit").value("个"))
                .andReturn();
        JsonNode part = data(result);
        long id = part.get("id").asLong();
        assertThat(part.get("partNo").asText()).matches("PJ-\\d{4}");
        assertThat(new BigDecimal(part.get("price").asText())).isEqualByComparingTo("380.00");

        JsonNode logs = data(mockMvc.perform(get("/api/parts/" + id + "/logs")
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isOk()).andReturn());
        assertThat(logs.get("total").asInt()).isEqualTo(1);
        JsonNode log = logs.get("list").get(0);
        assertThat(log.get("changeType").asText()).isEqualTo("IN");
        assertThat(log.get("changeTypeLabel").asText()).isEqualTo("入库");
        assertThat(log.get("quantity").asInt()).isEqualTo(10);
        assertThat(log.get("beforeQty").asInt()).isEqualTo(0);
        assertThat(log.get("afterQty").asInt()).isEqualTo(10);
        assertThat(log.get("remark").asText()).isEqualTo("初始库存");
        assertThat(log.get("operatorName").asText()).isEqualTo(manager.getRealName());
    }

    @Test
    void createPart_defaultsAndValidationRules() throws Exception {
        // 库存为 0 不写流水；单位默认「个」
        Map<String, Object> minimal = new LinkedHashMap<>();
        minimal.put("name", "密封圈");
        minimal.put("price", 12.5);
        MvcResult result = mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON).content(json(minimal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQty").value(0))
                .andExpect(jsonPath("$.data.safetyStock").value(0))
                .andExpect(jsonPath("$.data.unit").value("个"))
                .andReturn();
        long id = data(result).get("id").asLong();
        mockMvc.perform(get("/api/parts/" + id + "/logs").header("Authorization", bearer(manager)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("", "规格", "个", 1, 0, 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("备件名称不能为空"));
        mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("负价", "规格", "个", -1, 0, 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("单价不能为负"));
        mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("负库存", "规格", "个", 1, -1, 0))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("库存数量不能为负"));
        mockMvc.perform(post("/api/parts").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("负安全库存", "规格", "个", 1, 0, -1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("安全库存不能为负"));
    }

    @Test
    void updatePart_doesNotChangeStock_andMissingPartReturns404() throws Exception {
        long id = createPart("联轴器", new BigDecimal("120.00"), 8, 2);

        Map<String, Object> update = new HashMap<>();
        update.put("name", "弹性联轴器");
        update.put("spec", "XL-45");
        update.put("unit", "套");
        update.put("price", new BigDecimal("150.50"));
        update.put("safetyStock", 4);
        update.put("stockQty", 999);
        mockMvc.perform(put("/api/parts/" + id).header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON).content(json(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("弹性联轴器"))
                .andExpect(jsonPath("$.data.spec").value("XL-45"))
                .andExpect(jsonPath("$.data.unit").value("套"))
                .andExpect(jsonPath("$.data.safetyStock").value(4))
                .andExpect(jsonPath("$.data.stockQty").value(8));
        assertThat(stockOf(id)).isEqualTo(8);

        mockMvc.perform(put("/api/parts/99999999").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON).content(json(update)))
                .andExpect(status().isNotFound());
    }

    @Test
    void stockAdjust_inAndAdjust_updateStock_andWriteAccurateLogs() throws Exception {
        long id = createPart("主轴轴承", new BigDecimal("380.00"), 10, 3);

        mockMvc.perform(post("/api/parts/" + id + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "IN", "quantity", 20, "remark", "采购入库"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQtyAfter").value(30));
        assertThat(stockOf(id)).isEqualTo(30);

        mockMvc.perform(post("/api/parts/" + id + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "ADJUST", "quantity", -5, "remark", "盘亏"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQtyAfter").value(25));

        mockMvc.perform(post("/api/parts/" + id + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "ADJUST", "quantity", 5, "remark", "盘盈"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stockQtyAfter").value(30));

        JsonNode logs = data(mockMvc.perform(get("/api/parts/" + id + "/logs")
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isOk()).andReturn());
        // 初始(1) + 三次调整 = 4 条，按 id 倒序
        assertThat(logs.get("total").asInt()).isEqualTo(4);
        JsonNode latest = logs.get("list").get(0);
        assertThat(latest.get("changeType").asText()).isEqualTo("ADJUST");
        assertThat(latest.get("changeTypeLabel").asText()).isEqualTo("调整");
        assertThat(latest.get("quantity").asInt()).isEqualTo(5);
        assertThat(latest.get("beforeQty").asInt()).isEqualTo(25);
        assertThat(latest.get("afterQty").asInt()).isEqualTo(30);
        assertThat(latest.get("remark").asText()).isEqualTo("盘盈");
        JsonNode adjustOut = logs.get("list").get(1);
        assertThat(adjustOut.get("changeType").asText()).isEqualTo("ADJUST");
        assertThat(adjustOut.get("quantity").asInt()).isEqualTo(5);
        assertThat(adjustOut.get("beforeQty").asInt()).isEqualTo(30);
        assertThat(adjustOut.get("afterQty").asInt()).isEqualTo(25);
        JsonNode inLog = logs.get("list").get(2);
        assertThat(inLog.get("changeType").asText()).isEqualTo("IN");
        assertThat(inLog.get("quantity").asInt()).isEqualTo(20);
        assertThat(inLog.get("beforeQty").asInt()).isEqualTo(10);
        assertThat(inLog.get("afterQty").asInt()).isEqualTo(30);
        assertThat(inLog.get("remark").asText()).isEqualTo("采购入库");

        // 调整结果为负被拒绝，库存与流水不变
        mockMvc.perform(post("/api/parts/" + id + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "ADJUST", "quantity", -31, "remark", "盘亏"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("库存不足：主轴轴承 当前库存 30，调整数量 -31"));
        assertThat(stockOf(id)).isEqualTo(30);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sp_stock_log WHERE part_id = ?",
                Integer.class, id)).isEqualTo(4);

        // 参数校验
        mockMvc.perform(post("/api/parts/" + id + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "IN", "quantity", 0, "remark", "非法"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/parts/" + id + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "OUT", "quantity", 1, "remark", "非法"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/parts/" + id + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "IN", "quantity", 1, "remark", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请填写调整备注"));
    }

    @Test
    void deletePart_isLogical_andRejectedWhenUsageExists() throws Exception {
        long unused = createPart("无领用备件", new BigDecimal("10.00"), 1, 0);
        mockMvc.perform(delete("/api/parts/" + unused).header("Authorization", bearer(manager)))
                .andExpect(status().isOk());
        JsonNode list = data(mockMvc.perform(get("/api/parts").header("Authorization", bearer(manager))
                        .param("keyword", "无领用备件"))
                .andExpect(status().isOk()).andReturn());
        assertThat(list.get("total").asInt()).isEqualTo(0);
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sp_part WHERE id = ?", Integer.class, unused))
                .isEqualTo(1);

        long used = createPart("已领用备件", new BigDecimal("20.00"), 5, 0);
        jdbcTemplate.update("INSERT INTO sp_usage (work_order_id, part_id, quantity, unit_price, amount, used_by) "
                + "VALUES (1, ?, 1, 20.00, 20.00, ?)", used, technician.getId());
        mockMvc.perform(delete("/api/parts/" + used).header("Authorization", bearer(manager)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该备件存在领用记录，无法删除"));
        assertThat(stockOf(used)).isEqualTo(5);
    }

    @Test
    void list_supportsKeywordLowStockPagination_andRolePermissions() throws Exception {
        long a = createPart("充足备件", new BigDecimal("10.00"), 10, 3);
        long b = createPart("低库存备件", new BigDecimal("10.00"), 2, 3);
        long c = createPart("零库存备件", new BigDecimal("10.00"), 0, 0);

        String lowBody = mockMvc.perform(get("/api/parts").header("Authorization", bearer(manager))
                        .param("lowStock", "true").param("pageSize", "50"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(lowBody).contains("低库存备件").contains("零库存备件").doesNotContain("充足备件");

        JsonNode byKeyword = data(mockMvc.perform(get("/api/parts").header("Authorization", bearer(manager))
                        .param("keyword", "低库存"))
                .andExpect(status().isOk()).andReturn());
        assertThat(byKeyword.get("total").asInt()).isEqualTo(1);
        assertThat(byKeyword.get("list").get(0).get("id").asLong()).isEqualTo(b);

        String partNoA = jdbcTemplate.queryForObject("SELECT part_no FROM sp_part WHERE id = ?", String.class, a);
        JsonNode byNo = data(mockMvc.perform(get("/api/parts").header("Authorization", bearer(manager))
                        .param("keyword", partNoA))
                .andExpect(status().isOk()).andReturn());
        assertThat(byNo.get("total").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(byNo.get("list").get(0).get("id").asLong()).isEqualTo(a);

        // 技术员只读：可查列表，不可维护
        mockMvc.perform(get("/api/parts").header("Authorization", bearer(technician)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/parts").header("Authorization", bearer(technician))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("技术员建", "规格", "个", 1, 0, 0))))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/parts/" + a).header("Authorization", bearer(technician))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("改名", "规格", "个", 1, 0, 0))))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/parts/" + a).header("Authorization", bearer(technician)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/parts/" + a + "/stock-adjust").header("Authorization", bearer(technician))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "IN", "quantity", 1, "remark", "越权"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/parts/" + a + "/logs").header("Authorization", bearer(technician)))
                .andExpect(status().isForbidden());

        // 管理员只读台账与流水，不能维护备件
        mockMvc.perform(get("/api/parts").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/parts").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(partBody("管理员建", "规格", "个", 1, 0, 0))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/parts").param("pageNum", "1"))
                .andExpect(status().isUnauthorized());
        assertThat(c).isPositive();
    }

    @Test
    void stockLogsEndpoint_listsAllLogsWithFilters_andOnlyForManagerOrAdmin() throws Exception {
        long partId = createPart("筛选备件", new BigDecimal("5.00"), 3, 0);
        mockMvc.perform(post("/api/parts/" + partId + "/stock-adjust").header("Authorization", bearer(manager))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("changeType", "IN", "quantity", 7, "remark", "补货"))))
                .andExpect(status().isOk());

        JsonNode all = data(mockMvc.perform(get("/api/stock-logs").header("Authorization", bearer(manager))
                        .param("partId", String.valueOf(partId)).param("pageNum", "1").param("pageSize", "10"))
                .andExpect(status().isOk()).andReturn());
        assertThat(all.get("total").asInt()).isEqualTo(2);
        JsonNode row = all.get("list").get(0);
        assertThat(row.get("partId").asLong()).isEqualTo(partId);
        assertThat(row.get("partNo").asText()).startsWith("PJ-");
        assertThat(row.get("partName").asText()).isEqualTo("筛选备件");
        assertThat(row.get("changeType").asText()).isEqualTo("IN");
        assertThat(row.get("quantity").asInt()).isEqualTo(7);
        assertThat(row.get("beforeQty").asInt()).isEqualTo(3);
        assertThat(row.get("afterQty").asInt()).isEqualTo(10);

        JsonNode adjustOnly = data(mockMvc.perform(get("/api/stock-logs").header("Authorization", bearer(manager))
                        .param("changeType", "ADJUST"))
                .andExpect(status().isOk()).andReturn());
        assertThat(adjustOnly.get("total").asInt()).isEqualTo(0);

        mockMvc.perform(get("/api/stock-logs").header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/stock-logs").header("Authorization", bearer(technician)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/stock-logs"))
                .andExpect(status().isUnauthorized());
    }
}
