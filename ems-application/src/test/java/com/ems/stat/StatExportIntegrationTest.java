package com.ems.stat;

import com.ems.common.enums.Role;
import com.ems.system.entity.SysUser;
import com.ems.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T64 工单及时率与 Excel 导出（AC-21）：
 * 及时率分母为统计期内已关闭紧急工单数，分子为其中 closed_at - assigned_at ≤ 2 小时 的工单数，除零返回 null；
 * 导出 Excel 内容与页面接口一致。
 */
class StatExportIntegrationTest extends IntegrationTestSupport {

    private SysUser equip;
    private SysUser techA;
    private SysUser techB;
    private SysUser op;
    private SysUser opOther;
    private long deptId;
    private long otherDeptId;
    private long categoryId;
    private long locationId;
    private long equipmentId;

    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void setUp() {
        String suffix = unique("ST");
        deptId = insertDept("统计车间" + suffix, "STD" + suffix.substring(suffix.length() - 6)).getId();
        otherDeptId = insertDept("统计他车间" + suffix, "STO" + suffix.substring(suffix.length() - 6)).getId();
        categoryId = insertCategoryRow("统计分类" + suffix, "STC" + suffix.substring(suffix.length() - 4).toUpperCase());
        locationId = insertLocationRow(0, 1, "统计位置" + suffix, "STL" + suffix);
        equipmentId = insertEquipmentRow("EQ-ST-" + suffix, categoryId, locationId, deptId);

        equip = insertUser("st_equip_" + suffix, "123456", Role.EQUIP_MANAGER, null, false, 1);
        techA = insertUser("st_techA_" + suffix, "123456", Role.TECHNICIAN, deptId, false, 1);
        techB = insertUser("st_techB_" + suffix, "123456", Role.TECHNICIAN, deptId, false, 1);
        op = insertUser("st_op_" + suffix, "123456", Role.OPERATOR, deptId, false, 1);
        opOther = insertUser("st_op2_" + suffix, "123456", Role.OPERATOR, otherDeptId, false, 1);

        // 1) 紧急、已关闭、1 小时内关闭（及时）
        long order1 = insertOrder("FAULT", "URGENT", "CLOSED", techA.getId(),
                today.minusDays(5).atTime(10, 0), 15, 40, 60, "1.0", 30, 0);
        // 2) 紧急、已关闭、3 小时关闭（不及时）
        insertOrder("FAULT", "URGENT", "CLOSED", techA.getId(),
                today.minusDays(4).atTime(10, 0), 10, 150, 180, "2.0", 60, 0);
        // 3) 紧急、未关闭（不计入及时率与故障次数）
        insertOrder("FAULT", "URGENT", "ASSIGNED", techA.getId(),
                today.minusDays(1).atTime(9, 0), null, null, null, null, null, 0);
        // 4) 一般、已关闭、缺件关闭
        insertOrder("FAULT", "NORMAL", "CLOSED", techB.getId(),
                today.minusDays(3).atTime(8, 0), 10, 20, 30, "0.5", null, 1);
        // 5) 已取消（不计入任何指标）
        insertOrder("FAULT", "URGENT", "CANCELLED", techA.getId(),
                today.minusDays(2).atTime(9, 0), null, null, null, null, null, 0);
        // 6) PM 已关闭（不计入故障次数与及时率）
        insertOrder("PM", "NORMAL", "CLOSED", techB.getId(),
                today.minusDays(2).atTime(9, 0), 10, 30, 40, "1.0", null, 0);

        // 备件与领用记录
        jdbcTemplate.update("INSERT INTO sp_part (part_no, name, spec, unit, price, stock_qty, safety_stock, deleted) "
                + "VALUES (?, '轴承', '6205', '个', 100.00, 20, 0, 0)", unique("PJ-ST"));
        Long partId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbcTemplate.update("INSERT INTO sp_usage (part_id, work_order_id, quantity, unit_price, amount, "
                        + "used_by, used_at) VALUES (?, ?, 2, 100.00, 200.00, ?, ?)",
                partId, order1, techA.getId(), today.minusDays(5).atTime(12, 0));
        jdbcTemplate.update("INSERT INTO sp_usage (part_id, work_order_id, quantity, unit_price, amount, "
                        + "used_by, used_at) VALUES (?, ?, 1, 50.00, 50.00, ?, ?)",
                partId, order1, techA.getId(), today.minusDays(4).atTime(12, 0));
    }

    private long insertOrder(String orderType, String priority, String status, Long assigneeId,
                             LocalDateTime assignedAt, Integer acceptMinutes, Integer completeMinutes,
                             Integer closeMinutes, String workHours, Integer downtimeMinutes, int shortage) {
        LocalDateTime acceptedAt = acceptMinutes == null ? null : assignedAt.plusMinutes(acceptMinutes);
        LocalDateTime completedAt = completeMinutes == null ? null : assignedAt.plusMinutes(completeMinutes);
        LocalDateTime closedAt = closeMinutes == null ? null : assignedAt.plusMinutes(closeMinutes);
        jdbcTemplate.update("INSERT INTO rp_work_order (order_no, order_type, equipment_id, dept_id, assignee_id, "
                        + "status, priority, assigned_at, accepted_at, completed_at, closed_at, work_hours, "
                        + "downtime_minutes, shortage_flag, reject_count, version, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?)",
                unique("GD-ST"), orderType, equipmentId, deptId, assigneeId, status, priority,
                assignedAt == null ? null : Timestamp.valueOf(assignedAt),
                acceptedAt == null ? null : Timestamp.valueOf(acceptedAt),
                completedAt == null ? null : Timestamp.valueOf(completedAt),
                closedAt == null ? null : Timestamp.valueOf(closedAt),
                workHours == null ? null : new BigDecimal(workHours),
                downtimeMinutes, shortage, Timestamp.valueOf(assignedAt.minusMinutes(5)));
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    private String rangeParams() {
        return "?startDate=" + today.minusDays(10) + "&endDate=" + today;
    }

    private Cell findCell(Sheet sheet, String text) {
        for (Row row : sheet) {
            for (Cell cell : row) {
                if (cell.getCellType() == CellType.STRING && text.equals(cell.getStringCellValue())) {
                    return cell;
                }
            }
        }
        throw new AssertionError("未找到单元格：" + text);
    }

    private double numeric(Cell cell) {
        assertThat(cell.getCellType()).as("单元格应可转为数值").isIn(CellType.NUMERIC, CellType.STRING);
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        return Double.parseDouble(cell.getStringCellValue());
    }

    @Test
    void overviewAndFaultReport_exposeTimelyRate_andNullWhenNoUrgentOrders() throws Exception {
        JsonNode overview = data(mockMvc.perform(get("/api/stat/overview" + rangeParams())
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(overview.get("urgentOrderCount").asInt()).isEqualTo(2);
        assertThat(overview.get("timelyOrderCount").asInt()).isEqualTo(1);
        assertThat(overview.get("timelyRate").decimalValue()).isEqualByComparingTo("0.50");
        assertThat(overview.get("faultCount").asInt()).isEqualTo(3);

        JsonNode fault = data(mockMvc.perform(get("/api/stat/fault" + rangeParams() + "&dimension=EQUIPMENT")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(fault.get("summary").get("urgentOrderCount").asInt()).isEqualTo(2);
        assertThat(fault.get("summary").get("timelyOrderCount").asInt()).isEqualTo(1);
        assertThat(fault.get("summary").get("timelyRate").decimalValue()).isEqualByComparingTo("0.50");

        // 统计期内无紧急已关闭工单 → 及时率为 null（除零）
        JsonNode empty = data(mockMvc.perform(get("/api/stat/overview")
                        .param("startDate", "2020-01-01").param("endDate", "2020-01-31")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(empty.get("urgentOrderCount").asInt()).isZero();
        assertThat(empty.get("timelyOrderCount").asInt()).isZero();
        assertThat(empty.get("timelyRate").isNull()).isTrue();
    }

    @Test
    void exportFault_excelContentMatchesPageReport() throws Exception {
        JsonNode report = data(mockMvc.perform(get("/api/stat/fault" + rangeParams() + "&dimension=EQUIPMENT")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());

        MvcResult result = mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=fault&dimension=EQUIPMENT")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString(".xlsx")))
                .andReturn();
        byte[] bytes = result.getResponse().getContentAsByteArray();
        assertThat(bytes.length).isGreaterThan(0);
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheet("故障分析");
            assertThat(sheet).isNotNull();
            Cell headerCell = findCell(sheet, "故障次数");
            Row headerRow = headerCell.getRow();
            int dataStart = headerRow.getRowNum() + 1;
            JsonNode rows = report.get("rows");
            for (int i = 0; i < rows.size(); i++) {
                Row row = sheet.getRow(dataStart + i);
                JsonNode expected = rows.get(i);
                assertThat(row.getCell(0).getStringCellValue()).isEqualTo(expected.get("dimensionName").asText());
                assertThat(numeric(row.getCell(2))).isEqualTo(expected.get("equipmentCount").asInt(), within(1e-6));
                assertThat(numeric(row.getCell(3))).isEqualTo(expected.get("faultCount").asInt(), within(1e-6));
                if (!expected.get("faultRate").isNull()) {
                    assertThat(numeric(row.getCell(4)))
                            .isCloseTo(expected.get("faultRate").doubleValue(), within(1e-6));
                }
                assertThat(numeric(row.getCell(5))).isCloseTo(expected.get("downtimeMinutes").doubleValue(),
                        within(1e-6));
            }
            // 合计行与汇总一致
            Row summaryRow = sheet.getRow(dataStart + rows.size());
            assertThat(summaryRow.getCell(0).getStringCellValue()).isEqualTo("合计");
            assertThat(numeric(summaryRow.getCell(2)))
                    .isEqualTo(report.get("summary").get("equipmentCount").asInt(), within(1e-6));
            assertThat(numeric(summaryRow.getCell(3)))
                    .isEqualTo(report.get("summary").get("faultCount").asInt(), within(1e-6));
            assertThat(numeric(summaryRow.getCell(4)))
                    .isCloseTo(report.get("summary").get("faultRate").doubleValue(), within(1e-6));

            // 及时率与页面一致
            Cell timelyLabel = findCell(sheet, "工单及时率");
            assertThat(numeric(timelyLabel.getRow().getCell(timelyLabel.getColumnIndex() + 1)))
                    .isCloseTo(0.50, within(1e-6));
            Cell urgentLabel = findCell(sheet, "紧急已关闭工单数");
            assertThat(numeric(urgentLabel.getRow().getCell(urgentLabel.getColumnIndex() + 1)))
                    .isCloseTo(2, within(1e-6));
            Cell onTimeLabel = findCell(sheet, "2 小时内关闭工单数");
            assertThat(numeric(onTimeLabel.getRow().getCell(onTimeLabel.getColumnIndex() + 1)))
                    .isCloseTo(1, within(1e-6));
        }
    }

    @Test
    void exportWorkload_matchesPage_andTechnicianOnlyExportsOwnData() throws Exception {
        JsonNode report = data(mockMvc.perform(get("/api/stat/workload" + rangeParams())
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(report.get("rows").size()).isEqualTo(2);

        MvcResult result = mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=workload")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn();
        try (XSSFWorkbook workbook = new XSSFWorkbook(
                new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            Sheet sheet = workbook.getSheet("人员工作量");
            assertThat(sheet).isNotNull();
            Cell header = findCell(sheet, "接单数");
            int dataStart = header.getRow().getRowNum() + 1;
            JsonNode rows = report.get("rows");
            for (int i = 0; i < rows.size(); i++) {
                Row row = sheet.getRow(dataStart + i);
                JsonNode expected = rows.get(i);
                assertThat(row.getCell(0).getStringCellValue()).isEqualTo(expected.get("userName").asText());
                assertThat(numeric(row.getCell(1))).isEqualTo(expected.get("acceptedCount").asInt(), within(1e-6));
                assertThat(numeric(row.getCell(2))).isEqualTo(expected.get("completedCount").asInt(), within(1e-6));
                assertThat(numeric(row.getCell(3))).isEqualTo(expected.get("closedCount").asInt(), within(1e-6));
                assertThat(numeric(row.getCell(4))).isEqualTo(expected.get("rejectCount").asInt(), within(1e-6));
                assertThat(numeric(row.getCell(5))).isCloseTo(expected.get("workHours").doubleValue(), within(1e-6));
            }
        }

        // 技术员仅能导出本人工作量
        MvcResult own = mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=workload")
                        .header("Authorization", bearer(techA)))
                .andExpect(status().isOk()).andReturn();
        try (XSSFWorkbook workbook = new XSSFWorkbook(
                new ByteArrayInputStream(own.getResponse().getContentAsByteArray()))) {
            Sheet sheet = workbook.getSheet("人员工作量");
            Cell header = findCell(sheet, "接单数");
            Row first = sheet.getRow(header.getRow().getRowNum() + 1);
            assertThat(first.getCell(0).getStringCellValue()).isEqualTo(techA.getRealName());
            assertThat(sheet.getRow(header.getRow().getRowNum() + 2)).isNull();
        }
    }

    @Test
    void exportParts_matchesPageSummaryAndRows() throws Exception {
        JsonNode report = data(mockMvc.perform(get("/api/stat/parts" + rangeParams())
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn());
        assertThat(report.get("summary").get("totalQuantity").asInt()).isEqualTo(3);
        assertThat(report.get("summary").get("totalAmount").decimalValue()).isEqualByComparingTo("250.00");
        assertThat(report.get("summary").get("shortageOrderCount").asInt()).isEqualTo(1);

        MvcResult result = mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=parts")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isOk()).andReturn();
        try (XSSFWorkbook workbook = new XSSFWorkbook(
                new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            Sheet sheet = workbook.getSheet("备件消耗");
            assertThat(sheet).isNotNull();
            Cell totalQtyLabel = findCell(sheet, "消耗总数量");
            assertThat(numeric(totalQtyLabel.getRow().getCell(totalQtyLabel.getColumnIndex() + 1)))
                    .isCloseTo(3, within(1e-6));
            Cell totalAmountLabel = findCell(sheet, "消耗总金额（元）");
            assertThat(numeric(totalAmountLabel.getRow().getCell(totalAmountLabel.getColumnIndex() + 1)))
                    .isCloseTo(250.00, within(1e-6));
            Cell header = findCell(sheet, "消耗数量");
            JsonNode rows = report.get("rows");
            Row first = sheet.getRow(header.getRow().getRowNum() + 1);
            assertThat(first.getCell(0).getStringCellValue()).isEqualTo(rows.get(0).get("partNo").asText());
            assertThat(first.getCell(1).getStringCellValue()).isEqualTo(rows.get(0).get("partName").asText());
            assertThat(numeric(first.getCell(4))).isCloseTo(rows.get(0).get("quantity").doubleValue(), within(1e-6));
            assertThat(numeric(first.getCell(5))).isCloseTo(rows.get(0).get("amount").doubleValue(), within(1e-6));
        }
    }

    @Test
    void exportPermission_andValidation() throws Exception {
        // 未登录 401
        mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=fault"))
                .andExpect(status().isUnauthorized());
        // 操作员无权导出
        mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=fault")
                        .header("Authorization", bearer(op)))
                .andExpect(status().isForbidden());
        // 技术员不能导出故障报表与备件报表，但可导出本人工作量
        mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=fault")
                        .header("Authorization", bearer(techA)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=parts")
                        .header("Authorization", bearer(techA)))
                .andExpect(status().isForbidden());
        // 不支持的报表类型
        mockMvc.perform(get("/api/stat/export" + rangeParams() + "&report=unknown")
                        .header("Authorization", bearer(equip)))
                .andExpect(status().isBadRequest());
    }
}
