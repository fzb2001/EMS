package com.ems.stat;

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
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T51 统计报表接口集成测试：
 * 数据集为 2 车间 × 2 分类 × 4 台设备，统计期 2026-01-01 ~ 2026-01-10（240h），
 * 按《开发文档》6.15 / 《04 核心业务模块设计》§11 公式逐项核对，并覆盖筛选、维度、权限与除零 null。
 */
class StatApiIntegrationTest extends IntegrationTestSupport {

    private static final String START = "2026-01-01";
    private static final String END = "2026-01-10";

    private SysDepartment deptA;
    private SysDepartment deptB;
    private SysUser admin;
    private SysUser equip;
    private SysUser techA;
    private SysUser techB;
    private SysUser op;
    private long catX;
    private long catY;
    private long eq1;
    private long eq2;
    private long eq3;
    private long eq4;
    private long part1;
    private long part2;

    @BeforeEach
    void setUp() {
        deptA = insertDept("统计一车间-" + unique("A"), unique("SA"));
        deptB = insertDept("统计二车间-" + unique("A"), unique("SB"));
        admin = insertUser(unique("sadmin"), "123456", Role.ADMIN, null, false, 1);
        equip = insertUser(unique("sequip"), "123456", Role.EQUIP_MANAGER, null, false, 1);
        techA = insertUser(unique("stechA"), "123456", Role.TECHNICIAN, deptA.getId(), false, 1);
        techB = insertUser(unique("stechB"), "123456", Role.TECHNICIAN, deptA.getId(), false, 1);
        op = insertUser(unique("sop"), "123456", Role.OPERATOR, deptA.getId(), false, 1);

        catX = insertCategoryRow("统计数控-" + unique("C"), unique("CX"));
        catY = insertCategoryRow("统计冲压-" + unique("C"), unique("CY"));
        eq1 = insertEquipmentRow(unique("EQ-ST1"), catX, 0, deptA.getId());
        eq2 = insertEquipmentRow(unique("EQ-ST2"), catY, 0, deptA.getId());
        eq3 = insertEquipmentRow(unique("EQ-ST3"), catX, 0, deptB.getId());
        eq4 = insertEquipmentRow(unique("EQ-ST4"), catY, 0, deptB.getId());

        // o1 / o2：eq1 的两次已关闭故障（停机 120 + 60 分钟，修复 2h + 1h，响应 1h + 0.5h）
        long o1 = insertOrder(eq1, deptA.getId(), techA.getId(), "CLOSED", "FAULT",
                LocalDateTime.of(2026, 1, 2, 8, 0), LocalDateTime.of(2026, 1, 2, 9, 0),
                LocalDateTime.of(2026, 1,2, 11, 0), LocalDateTime.of(2026, 1, 2, 12, 0),
                120, "2.0", 1, 1);
        long o2 = insertOrder(eq1, deptA.getId(), techA.getId(), "CLOSED", "FAULT",
                LocalDateTime.of(2026, 1, 5, 8, 0), LocalDateTime.of(2026, 1, 5, 8, 30),
                LocalDateTime.of(2026, 1, 5, 9, 30), LocalDateTime.of(2026, 1, 5, 10, 0),
                60, "1.0", 0, 0);
        // o3：统计期外已关闭故障（不计入）
        insertOrder(eq1, deptA.getId(), techA.getId(), "CLOSED", "FAULT",
                LocalDateTime.of(2025, 12, 28, 8, 0), LocalDateTime.of(2025, 12, 28, 9, 0),
                LocalDateTime.of(2025, 12, 30, 9, 0), LocalDateTime.of(2025, 12, 31, 12, 0),
                300, "5.0", 0, 0);
        // o4：期内已取消（不计入任何指标）
        insertOrder(eq1, deptA.getId(), null, "CANCELLED", "FAULT",
                null, null, null, null, 30, null, 0, 0);
        // o5：期内已关闭 PM 工单（不计入故障类；无负责人避免干扰工作量）
        insertOrder(eq1, deptA.getId(), null, "CLOSED", "PM",
                LocalDateTime.of(2026, 1, 6, 8, 0), LocalDateTime.of(2026, 1, 6, 9, 0),
                LocalDateTime.of(2026, 1, 6, 10, 0), LocalDateTime.of(2026, 1, 6, 11, 0),
                50, null, 0, 0);
        // o6：eq2 待确认（未关闭不计入故障；工作量接单/完成/工时计入）
        insertOrder(eq2, deptA.getId(), techA.getId(), "WAITING_CONFIRM", "FAULT",
                LocalDateTime.of(2026, 1, 4, 8, 0), LocalDateTime.of(2026, 1, 4, 9, 0),
                LocalDateTime.of(2026, 1, 4, 10, 0), null, null, "1.5", 0, 0);
        // o7：eq3 一次已关闭故障（未停机，修复 0.5h，响应 0.25h）
        long o7 = insertOrder(eq3, deptB.getId(), techB.getId(), "CLOSED", "FAULT",
                LocalDateTime.of(2026, 1, 7, 10, 0), LocalDateTime.of(2026, 1, 7, 10, 15),
                LocalDateTime.of(2026, 1, 7, 10, 45), LocalDateTime.of(2026, 1, 7, 11, 0),
                null, "0.5", 2, 0);
        // o8：eq3 已取消且缺件（缺件工单数只统计已关闭）
        insertOrder(eq3, deptB.getId(), null, "CANCELLED", "FAULT",
                null, null, null, null, null, null, 0, 1);

        part1 = insertPart("统计主轴轴承-" + unique("P"), "100.00");
        part2 = insertPart("统计密封圈-" + unique("P"), "50.00");
        // 期内领用：p1 两次共 3 个 300 元；p2 3 个 150 元；另有期外领用不计入
        insertUsage(part1, o1, 2, "100.00", "200.00", LocalDateTime.of(2026, 1, 2, 12, 30));
        insertUsage(part1, o2, 1, "100.00", "100.00", LocalDateTime.of(2026, 1, 5, 10, 30));
        insertUsage(part2, o7, 3, "50.00", "150.00", LocalDateTime.of(2026, 1, 7, 11, 30));
        insertUsage(part1, o1, 5, "100.00", "500.00", LocalDateTime.of(2025, 12, 20, 12, 0));
    }

    @Test
    void fault_byEquipment_matches615Formulas_andZeroFaultDevicesHaveNullMetrics() throws Exception {
        JsonNode data = getOk("/api/stat/fault", equip, "startDate", START, "endDate", END,
                "dimension", "EQUIPMENT");

        JsonNode summary = data.get("summary");
        assertThat(summary.get("faultCount").asInt()).isEqualTo(3);
        assertThat(summary.get("equipmentCount").asInt()).isEqualTo(4);
        assertDecimal(summary.get("faultRate"), "0.75");
        assertThat(summary.get("totalDowntimeMinutes").asInt()).isEqualTo(180);
        // 运行时长 = 4×240 - 3 = 957；MTBF = 957/3 = 319.0；MTTR = 3.5/3 = 1.2；响应 = 1.75/3 = 0.6
        assertDecimal(summary.get("mtbfHours"), "319.0");
        assertDecimal(summary.get("mttrHours"), "1.2");
        assertDecimal(summary.get("responseHours"), "0.6");

        JsonNode rows = data.get("rows");
        assertThat(rows.size()).isEqualTo(4);
        JsonNode r1 = findRow(rows, eq1);
        assertThat(r1.get("faultCount").asInt()).isEqualTo(2);
        assertThat(r1.get("equipmentCount").asInt()).isEqualTo(1);
        assertDecimal(r1.get("faultRate"), "2.0");
        assertThat(r1.get("downtimeMinutes").asInt()).isEqualTo(180);
        assertDecimal(r1.get("mtbfHours"), "118.5");   // (240 - 3) / 2
        assertDecimal(r1.get("mttrHours"), "1.5");     // 3h / 2
        assertDecimal(r1.get("responseHours"), "0.8"); // 1.5h / 2 = 0.75 -> 0.8

        JsonNode r2 = findRow(rows, eq2);
        assertThat(r2.get("faultCount").asInt()).isZero();
        assertDecimal(r2.get("faultRate"), "0.0");
        assertThat(r2.get("downtimeMinutes").asInt()).isZero();
        assertThat(r2.get("mtbfHours").isNull()).isTrue();
        assertThat(r2.get("mttrHours").isNull()).isTrue();
        assertThat(r2.get("responseHours").isNull()).isTrue();

        JsonNode r3 = findRow(rows, eq3);
        assertThat(r3.get("faultCount").asInt()).isEqualTo(1);
        assertDecimal(r3.get("faultRate"), "1.0");
        assertThat(r3.get("downtimeMinutes").asInt()).isZero();
        assertDecimal(r3.get("mtbfHours"), "240.0");
        assertDecimal(r3.get("mttrHours"), "0.5");
        assertDecimal(r3.get("responseHours"), "0.3"); // 0.25 -> 0.3

        JsonNode r4 = findRow(rows, eq4);
        assertThat(r4.get("faultCount").asInt()).isZero();
        assertThat(r4.get("mtbfHours").isNull()).isTrue();
    }

    @Test
    void fault_supportsCategoryAndDeptDimensions_andScopeFilters() throws Exception {
        // 分类维度：catX = eq1(2 次/180 分钟) + eq3(1 次/0 分钟) → 3 次、故障率 1.5、MTBF=(480-3)/3=159.0
        JsonNode byCategory = getOk("/api/stat/fault", equip, "startDate", START, "endDate", END,
                "dimension", "CATEGORY");
        JsonNode catXRow = findRow(byCategory.get("rows"), catX);
        assertThat(catXRow.get("faultCount").asInt()).isEqualTo(3);
        assertThat(catXRow.get("equipmentCount").asInt()).isEqualTo(2);
        assertDecimal(catXRow.get("faultRate"), "1.5");
        assertThat(catXRow.get("downtimeMinutes").asInt()).isEqualTo(180);
        assertDecimal(catXRow.get("mtbfHours"), "159.0");
        assertDecimal(catXRow.get("mttrHours"), "1.2");     // 3.5h / 3 = 1.166..
        assertDecimal(catXRow.get("responseHours"), "0.6"); // 1.75h / 3 = 0.583..
        JsonNode catYRow = findRow(byCategory.get("rows"), catY);
        assertThat(catYRow.get("faultCount").asInt()).isZero();
        assertDecimal(catYRow.get("faultRate"), "0.0");
        assertThat(catYRow.get("mtbfHours").isNull()).isTrue();

        // 车间维度：deptA = eq1 + eq2；deptB = eq3 + eq4
        JsonNode byDept = getOk("/api/stat/fault", equip, "startDate", START, "endDate", END,
                "dimension", "DEPT");
        JsonNode deptARow = findRow(byDept.get("rows"), deptA.getId());
        assertThat(deptARow.get("faultCount").asInt()).isEqualTo(2);
        assertThat(deptARow.get("equipmentCount").asInt()).isEqualTo(2);
        assertDecimal(deptARow.get("faultRate"), "1.0");
        assertDecimal(deptARow.get("mtbfHours"), "238.5");  // (2×240 - 3) / 2
        assertDecimal(deptARow.get("mttrHours"), "1.5");
        assertDecimal(deptARow.get("responseHours"), "0.8");
        JsonNode deptBRow = findRow(byDept.get("rows"), deptB.getId());
        assertThat(deptBRow.get("faultCount").asInt()).isEqualTo(1);
        assertThat(deptBRow.get("equipmentCount").asInt()).isEqualTo(2);
        assertDecimal(deptBRow.get("faultRate"), "0.5");
        assertDecimal(deptBRow.get("mtbfHours"), "480.0");
        assertDecimal(deptBRow.get("mttrHours"), "0.5");
        assertDecimal(deptBRow.get("responseHours"), "0.3");

        // 车间筛选：仅 deptA
        JsonNode deptFiltered = getOk("/api/stat/fault", equip, "startDate", START, "endDate", END,
                "deptId", String.valueOf(deptA.getId()), "dimension", "EQUIPMENT");
        assertThat(deptFiltered.get("rows").size()).isEqualTo(2);
        assertThat(deptFiltered.get("summary").get("equipmentCount").asInt()).isEqualTo(2);
        assertThat(deptFiltered.get("summary").get("faultCount").asInt()).isEqualTo(2);
        assertDecimal(deptFiltered.get("summary").get("faultRate"), "1.0");
        assertDecimal(deptFiltered.get("summary").get("mtbfHours"), "238.5");
        assertThat(findRow(deptFiltered.get("rows"), eq3)).isNull();

        // 分类筛选：仅 catX（eq1 + eq3）
        JsonNode catFiltered = getOk("/api/stat/fault", equip, "startDate", START, "endDate", END,
                "categoryId", String.valueOf(catX), "dimension", "EQUIPMENT");
        assertThat(catFiltered.get("rows").size()).isEqualTo(2);
        assertThat(catFiltered.get("summary").get("equipmentCount").asInt()).isEqualTo(2);
        assertThat(catFiltered.get("summary").get("faultCount").asInt()).isEqualTo(3);
        assertDecimal(catFiltered.get("summary").get("faultRate"), "1.5");
        assertDecimal(catFiltered.get("summary").get("mtbfHours"), "159.0");

        // 车间 + 分类组合筛选：仅 eq2（0 故障 → 故障率 0.0，MTBF/MTTR 为 null）
        JsonNode combined = getOk("/api/stat/fault", equip, "startDate", START, "endDate", END,
                "deptId", String.valueOf(deptA.getId()), "categoryId", String.valueOf(catY),
                "dimension", "EQUIPMENT");
        assertThat(combined.get("rows").size()).isEqualTo(1);
        JsonNode zeroScope = combined.get("summary");
        assertThat(zeroScope.get("equipmentCount").asInt()).isEqualTo(1);
        assertThat(zeroScope.get("faultCount").asInt()).isZero();
        assertDecimal(zeroScope.get("faultRate"), "0.0");
        assertThat(zeroScope.get("mtbfHours").isNull()).isTrue();
        assertThat(zeroScope.get("mttrHours").isNull()).isTrue();
        assertThat(zeroScope.get("responseHours").isNull()).isTrue();
    }

    @Test
    void workload_aggregatesByAssignee_andTechnicianOnlySeesSelf() throws Exception {
        JsonNode data = getOk("/api/stat/workload", equip, "startDate", START, "endDate", END);
        JsonNode rows = data.get("rows");
        JsonNode a = findRow(rows, techA.getId());
        // o1/o2/o6 落在期内；o3 期外不计入；驳回次数 Σ reject_count；工时 2.0+1.0+1.5=4.5
        assertThat(a.get("userName").asText()).isEqualTo(techA.getRealName());
        assertThat(a.get("acceptedCount").asInt()).isEqualTo(3);
        assertThat(a.get("completedCount").asInt()).isEqualTo(3);
        assertThat(a.get("closedCount").asInt()).isEqualTo(2);
        assertThat(a.get("rejectCount").asInt()).isEqualTo(1);
        assertDecimal(a.get("workHours"), "4.5");

        JsonNode b = findRow(rows, techB.getId());
        assertThat(b.get("acceptedCount").asInt()).isEqualTo(1);
        assertThat(b.get("completedCount").asInt()).isEqualTo(1);
        assertThat(b.get("closedCount").asInt()).isEqualTo(1);
        assertThat(b.get("rejectCount").asInt()).isEqualTo(2);
        assertDecimal(b.get("workHours"), "0.5");

        // TECHNICIAN 仅本人：即使传 userId 指向他人也只返回自己
        JsonNode self = getOk("/api/stat/workload", techA, "startDate", START, "endDate", END,
                "userId", String.valueOf(techB.getId()));
        assertThat(self.get("rows").size()).isEqualTo(1);
        assertThat(self.get("rows").get(0).get("userId").asLong()).isEqualTo(techA.getId());

        // 车间筛选：techB 为 deptA，但工单 o7 deptB → deptB 过滤后不含 techA（其工单均在 deptA）
        JsonNode deptBOnly = getOk("/api/stat/workload", equip, "startDate", START, "endDate", END,
                "deptId", String.valueOf(deptB.getId()));
        assertThat(findRow(deptBOnly.get("rows"), techB.getId())).isNotNull();
        assertThat(findRow(deptBOnly.get("rows"), techA.getId())).isNull();
    }

    @Test
    void parts_aggregatesConsumptionCostAndShortageClosedOrders() throws Exception {
        JsonNode data = getOk("/api/stat/parts", equip, "startDate", START, "endDate", END);
        JsonNode rows = data.get("rows");
        assertThat(rows.size()).isEqualTo(2);
        // 按金额倒序：p1 300 元在前
        assertThat(rows.get(0).get("partId").asLong()).isEqualTo(part1);
        assertThat(rows.get(0).get("quantity").asInt()).isEqualTo(3);
        assertDecimal(rows.get(0).get("amount"), "300.00");
        assertThat(rows.get(1).get("partId").asLong()).isEqualTo(part2);
        assertThat(rows.get(1).get("quantity").asInt()).isEqualTo(3);
        assertDecimal(rows.get(1).get("amount"), "150.00");

        JsonNode summary = data.get("summary");
        assertThat(summary.get("totalQuantity").asInt()).isEqualTo(6);
        assertDecimal(summary.get("totalAmount"), "450.00");
        // o1 缺件且已关闭计入；o8 缺件但已取消不计入
        assertThat(summary.get("shortageOrderCount").asInt()).isEqualTo(1);

        JsonNode deptAFiltered = getOk("/api/stat/parts", equip, "startDate", START, "endDate", END,
                "deptId", String.valueOf(deptA.getId()));
        assertThat(deptAFiltered.get("rows").size()).isEqualTo(1);
        assertThat(deptAFiltered.get("rows").get(0).get("partId").asLong()).isEqualTo(part1);
        assertThat(deptAFiltered.get("summary").get("totalQuantity").asInt()).isEqualTo(3);
        assertDecimal(deptAFiltered.get("summary").get("totalAmount"), "300.00");
        assertThat(deptAFiltered.get("summary").get("shortageOrderCount").asInt()).isEqualTo(1);

        JsonNode deptBFiltered = getOk("/api/stat/parts", equip, "startDate", START, "endDate", END,
                "deptId", String.valueOf(deptB.getId()));
        assertThat(deptBFiltered.get("rows").size()).isEqualTo(1);
        assertThat(deptBFiltered.get("rows").get(0).get("partId").asLong()).isEqualTo(part2);
        assertThat(deptBFiltered.get("summary").get("shortageOrderCount").asInt()).isZero();
    }

    @Test
    void overview_combinesPeriodFaultWorkHoursAndParts() throws Exception {
        JsonNode data = getOk("/api/stat/overview", equip, "startDate", START, "endDate", END);
        assertThat(data.get("equipmentCount").asInt()).isEqualTo(4);
        assertThat(data.get("faultCount").asInt()).isEqualTo(3);
        assertDecimal(data.get("faultRate"), "0.75");
        assertThat(data.get("totalDowntimeMinutes").asInt()).isEqualTo(180);
        assertDecimal(data.get("mtbfHours"), "319.0");
        assertDecimal(data.get("mttrHours"), "1.2");
        assertDecimal(data.get("responseHours"), "0.6");
        // 期内 completed_at 落在期内的工时合计：2.0 + 1.0 + 1.5 + 0.5
        assertDecimal(data.get("totalWorkHours"), "5.0");
        assertDecimal(data.get("totalPartsAmount"), "450.00");
        assertThat(data.get("shortageOrderCount").asInt()).isEqualTo(1);

        // 无任何已关闭故障的范围 → 除零指标为 null
        JsonNode empty = getOk("/api/stat/overview", equip, "startDate", "2025-01-01", "endDate", "2025-01-05",
                "deptId", String.valueOf(deptA.getId()), "categoryId", String.valueOf(catY));
        assertThat(empty.get("faultCount").asInt()).isZero();
        assertDecimal(empty.get("faultRate"), "0.0");
        assertThat(empty.get("mtbfHours").isNull()).isTrue();
        assertThat(empty.get("mttrHours").isNull()).isTrue();
    }

    @Test
    void permissions_validationAndDefaultRange() throws Exception {
        // 未登录 401
        mockMvc.perform(get("/api/stat/fault")).andExpect(status().isUnauthorized());
        // 操作员/技术员不可访问故障、备件、概览
        for (SysUser user : new SysUser[]{op, techA}) {
            mockMvc.perform(get("/api/stat/fault").header("Authorization", bearer(user)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/stat/parts").header("Authorization", bearer(user)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/stat/overview").header("Authorization", bearer(user)))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/api/stat/workload").header("Authorization", bearer(op)))
                .andExpect(status().isForbidden());
        // ADMIN 可访问
        getOk("/api/stat/fault", admin, "startDate", START, "endDate", END);
        getOk("/api/stat/overview", admin, "startDate", START, "endDate", END);
        getOk("/api/stat/parts", admin, "startDate", START, "endDate", END);

        // 日期倒挂 → 400
        MvcResult badRange = mockMvc.perform(get("/api/stat/fault")
                        .header("Authorization", bearer(equip))
                        .param("startDate", "2026-01-10").param("endDate", "2026-01-01"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(readTree(badRange).get("message").asText()).isEqualTo("开始日期不能晚于结束日期");

        // 非法维度 → 400
        MvcResult badDimension = mockMvc.perform(get("/api/stat/fault")
                        .header("Authorization", bearer(equip))
                        .param("startDate", START).param("endDate", END).param("dimension", "FOO"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(readTree(badDimension).get("message").asText()).isEqualTo("不支持的统计维度");

        // 默认近 30 天：不传日期也可访问
        JsonNode defaultRange = getOk("/api/stat/fault", equip);
        assertThat(defaultRange.get("summary").get("faultCount").asInt()).isZero();
        assertThat(defaultRange.get("summary").get("mtbfHours").isNull()).isTrue();
    }

    // ------------------------------------------------------------------

    private JsonNode getOk(String url, SysUser user, String... params) throws Exception {
        var request = get(url).header("Authorization", bearer(user)).accept(MediaType.APPLICATION_JSON);
        for (int i = 0; i + 1 < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        JsonNode root = readTree(result);
        assertThat(root.get("code").asInt()).isZero();
        return root.get("data");
    }

    private JsonNode readTree(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode findRow(JsonNode rows, long id) {
        for (JsonNode row : rows) {
            if (row.has("dimensionId") && row.get("dimensionId").asLong() == id) {
                return row;
            }
            if (row.has("userId") && row.get("userId").asLong() == id) {
                return row;
            }
            if (row.has("partId") && row.get("partId").asLong() == id) {
                return row;
            }
        }
        return null;
    }

    private void assertDecimal(JsonNode node, String expected) {
        assertThat(node).isNotNull();
        assertThat(node.isNull()).as("expected decimal %s but was null", expected).isFalse();
        assertThat(node.decimalValue()).isEqualByComparingTo(new BigDecimal(expected));
    }

    private long insertOrder(long equipmentId, long deptId, Long assigneeId, String status, String orderType,
                             LocalDateTime assignedAt, LocalDateTime acceptedAt, LocalDateTime completedAt,
                             LocalDateTime closedAt, Integer downtimeMinutes, String workHours,
                             int rejectCount, int shortageFlag) {
        LocalDateTime base = assignedAt != null ? assignedAt.minusHours(1)
                : (closedAt != null ? closedAt.minusHours(1) : LocalDateTime.of(2026, 1, 3, 8, 0));
        jdbcTemplate.update("INSERT INTO rp_work_order (order_no, order_type, equipment_id, dept_id, assignee_id, "
                        + "status, priority, assigned_at, accepted_at, completed_at, closed_at, cancelled_at, "
                        + "downtime_minutes, work_hours, reject_count, shortage_flag, version, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 'NORMAL', ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)",
                unique("GD-ST"), orderType, equipmentId, deptId, assigneeId, status,
                assignedAt, acceptedAt, completedAt, closedAt,
                "CANCELLED".equals(status) ? base.plusMinutes(30) : null,
                downtimeMinutes, workHours == null ? null : new BigDecimal(workHours),
                rejectCount, shortageFlag, base);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    private long insertPart(String name, String price) {
        jdbcTemplate.update("INSERT INTO sp_part (part_no, name, spec, unit, price, stock_qty, safety_stock, deleted, "
                        + "created_at) VALUES (?, ?, '统计规格', '个', ?, 100, 0, 0, NOW())",
                unique("PJ-ST"), name, new BigDecimal(price));
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    private void insertUsage(long partId, long workOrderId, int quantity, String unitPrice, String amount,
                             LocalDateTime usedAt) {
        jdbcTemplate.update("INSERT INTO sp_usage (part_id, work_order_id, quantity, unit_price, amount, "
                        + "used_by, used_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                partId, workOrderId, quantity, new BigDecimal(unitPrice), new BigDecimal(amount),
                techA.getId(), usedAt);
    }
}
