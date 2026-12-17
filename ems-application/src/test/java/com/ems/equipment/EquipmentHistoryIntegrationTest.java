package com.ems.equipment;

import com.ems.common.enums.Role;
import com.ems.system.entity.SysUser;
import com.ems.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T65 设备维修历史（AC-22）：设备详情页可查看该设备全部历史工单时间线（故障 + PM，含终态）。
 */
class EquipmentHistoryIntegrationTest extends IntegrationTestSupport {

    private SysUser equip;
    private SysUser opSameDept;
    private SysUser opOtherDept;
    private SysUser tech;
    private long deptId;
    private long otherDeptId;
    private long equipmentId;

    @BeforeEach
    void setUp() {
        String suffix = unique("HS");
        deptId = insertDept("历史车间" + suffix, "HSD" + suffix.substring(suffix.length() - 6)).getId();
        otherDeptId = insertDept("历史他车间" + suffix, "HSO" + suffix.substring(suffix.length() - 6)).getId();
        long categoryId = insertCategoryRow("历史分类" + suffix,
                "HSC" + suffix.substring(suffix.length() - 4).toUpperCase());
        long locationId = insertLocationRow(0, 1, "历史位置" + suffix, "HSL" + suffix);
        equipmentId = insertEquipmentRow("EQ-HS-" + suffix, categoryId, locationId, deptId);

        equip = insertUser("hs_equip_" + suffix, "123456", Role.EQUIP_MANAGER, null, false, 1);
        opSameDept = insertUser("hs_op_" + suffix, "123456", Role.OPERATOR, deptId, false, 1);
        opOtherDept = insertUser("hs_op2_" + suffix, "123456", Role.OPERATOR, otherDeptId, false, 1);
        tech = insertUser("hs_tech_" + suffix, "123456", Role.TECHNICIAN, deptId, false, 1);
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private long insertRequest(String no, String faultDesc, LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, fault_desc, "
                        + "priority, is_downtime, status, created_at) VALUES (?, ?, ?, ?, ?, 'NORMAL', 0, 'SUBMITTED', ?)",
                no, equipmentId, deptId, opSameDept.getId(), faultDesc, Timestamp.valueOf(createdAt));
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    private void insertOrder(String orderNo, String orderType, Long requestId, String status, Long assigneeId,
                             LocalDateTime createdAt, LocalDateTime closedAt, String workHours) {
        jdbcTemplate.update("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, dept_id, "
                        + "assignee_id, status, priority, created_at, closed_at, work_hours, reject_count, version) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'NORMAL', ?, ?, ?, 0, 0)",
                orderNo, orderType, requestId, equipmentId, deptId, assigneeId, status,
                Timestamp.valueOf(createdAt), closedAt == null ? null : Timestamp.valueOf(closedAt), workHours);
    }

    @Test
    void history_returnsAllOrdersIncludingPmAndTerminalOrdersDesc() throws Exception {
        LocalDateTime base = LocalDateTime.now().minusDays(10);
        long req1 = insertRequest(unique("BX-HS"), "主轴异响", base);
        insertOrder("GD-HS-0001", "FAULT", req1, "CLOSED", tech.getId(), base, base.plusHours(2), "1.5");
        insertOrder("PM-HS-0002", "PM", null, "CLOSED", tech.getId(), base.plusDays(1), base.plusDays(1).plusHours(1),
                "1.0");
        insertOrder("GD-HS-0003", "FAULT", req1, "CANCELLED", null, base.plusDays(2), null, null);

        JsonNode history = data(mockMvc.perform(get("/api/equipments/" + equipmentId + "/history")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(history.size()).isEqualTo(3);
        // 按创建时间倒序：最新在前
        assertThat(history.get(0).get("orderNo").asText()).isEqualTo("GD-HS-0003");
        assertThat(history.get(0).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(history.get(0).get("statusLabel").asText()).isEqualTo("已取消");

        JsonNode pmRow = history.get(1);
        assertThat(pmRow.get("orderNo").asText()).isEqualTo("PM-HS-0002");
        assertThat(pmRow.get("orderType").asText()).isEqualTo("PM");
        assertThat(pmRow.get("orderTypeLabel").asText()).isEqualTo("预防性维护工单");
        assertThat(pmRow.get("status").asText()).isEqualTo("CLOSED");
        assertThat(pmRow.get("assigneeName").asText()).isEqualTo(tech.getRealName());
        assertThat(pmRow.get("faultDesc").isNull()).isTrue();
        assertThat(pmRow.get("workHours").decimalValue()).isEqualByComparingTo("1.0");

        JsonNode faultRow = history.get(2);
        assertThat(faultRow.get("orderNo").asText()).isEqualTo("GD-HS-0001");
        assertThat(faultRow.get("orderType").asText()).isEqualTo("FAULT");
        assertThat(faultRow.get("faultDesc").asText()).isEqualTo("主轴异响");
        assertThat(faultRow.get("assigneeName").asText()).isEqualTo(tech.getRealName());
        assertThat(faultRow.get("workHours").decimalValue()).isEqualByComparingTo("1.5");
        assertThat(faultRow.get("closedAt").asText()).isNotBlank();
    }

    @Test
    void history_respectsScopeAndReturns404ForMissingEquipment() throws Exception {
        // 同车间操作员可查看
        mockMvc.perform(get("/api/equipments/" + equipmentId + "/history")
                        .header("Authorization", bearer(opSameDept)))
                .andExpect(status().isOk());
        // 跨车间操作员 403
        mockMvc.perform(get("/api/equipments/" + equipmentId + "/history")
                        .header("Authorization", bearer(opOtherDept)))
                .andExpect(status().isForbidden());
        // 技术员可查看设备维修历史
        mockMvc.perform(get("/api/equipments/" + equipmentId + "/history")
                        .header("Authorization", bearer(tech)))
                .andExpect(status().isOk());
        // 未登录 401
        mockMvc.perform(get("/api/equipments/" + equipmentId + "/history"))
                .andExpect(status().isUnauthorized());
        // 设备不存在 404
        mockMvc.perform(get("/api/equipments/99999999/history").header("Authorization", bearer(equip)))
                .andExpect(status().isNotFound());
    }
}
