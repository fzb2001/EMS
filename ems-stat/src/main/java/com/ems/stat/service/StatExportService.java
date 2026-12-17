package com.ems.stat.service;

import com.ems.common.enums.Role;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.mapper.EqCategoryMapper;
import com.ems.stat.dto.StatQuery;
import com.ems.stat.vo.FaultReportVO;
import com.ems.stat.vo.FaultRowVO;
import com.ems.stat.vo.PartsReportVO;
import com.ems.stat.vo.PartsRowVO;
import com.ems.stat.vo.WorkloadReportVO;
import com.ems.stat.vo.WorkloadRowVO;
import com.ems.system.service.DepartmentService;
import com.ems.system.vo.DepartmentVO;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * T64 统计报表 Excel 导出（AC-21）：导出内容与页面接口同源（复用 StatService 聚合结果），
 * 除零指标写「—」，比率/工时/金额保留与页面一致的小数位。
 */
@Service
public class StatExportService {

    private final StatService statService;
    private final DepartmentService departmentService;
    private final EqCategoryMapper categoryMapper;

    public StatExportService(StatService statService, DepartmentService departmentService,
                             EqCategoryMapper categoryMapper) {
        this.statService = statService;
        this.departmentService = departmentService;
        this.categoryMapper = categoryMapper;
    }

    public byte[] export(String report, StatQuery query, Long userId, UserContext user) {
        String type = report == null ? "" : report.trim().toLowerCase();
        if (user != null && user.getRole() == Role.TECHNICIAN && !"workload".equals(type)) {
            throw BizException.forbidden("无权限导出该报表");
        }
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Styles styles = new Styles(workbook);
            switch (type) {
                case "fault" -> writeFaultSheet(workbook, styles, query);
                case "workload" -> writeWorkloadSheet(workbook, styles, query, userId, user);
                case "parts" -> writePartsSheet(workbook, styles, query);
                default -> throw BizException.badRequest("不支持的导出报表类型");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("生成 Excel 报表失败", ex);
        }
    }

    // ------------------------------------------------------------------ sheets

    private void writeFaultSheet(Workbook workbook, Styles styles, StatQuery query) {
        FaultReportVO report = statService.fault(query);
        Sheet sheet = workbook.createSheet("故障分析");
        int rowIdx = 0;
        writeTitle(sheet, rowIdx++, "故障分析报表", styles);
        writeConditions(sheet, rowIdx++, query, "维度：" + dimensionLabel(query.dimension()), styles);
        rowIdx++;

        String[] headers = {"维度", "编码", "设备台数", "故障次数", "故障率", "停机分钟",
                "MTBF（小时）", "MTTR（小时）", "响应时长（小时）"};
        writeHeader(sheet, rowIdx++, headers, styles);
        for (FaultRowVO row : report.rows()) {
            Row excelRow = sheet.createRow(rowIdx++);
            setText(excelRow, 0, row.dimensionName(), styles);
            setText(excelRow, 1, row.dimensionCode() == null ? "" : row.dimensionCode(), styles);
            setNumber(excelRow, 2, (double) row.equipmentCount(), styles, 0);
            setNumber(excelRow, 3, (double) row.faultCount(), styles, 0);
            setRate(excelRow, 4, row.faultRate(), styles);
            setNumber(excelRow, 5, (double) row.downtimeMinutes(), styles, 0);
            setHours(excelRow, 6, row.mtbfHours(), styles);
            setHours(excelRow, 7, row.mttrHours(), styles);
            setHours(excelRow, 8, row.responseHours(), styles);
        }
        // 合计行
        Row summary = sheet.createRow(rowIdx++);
        setText(summary, 0, "合计", styles);
        setText(summary, 1, "", styles);
        setNumber(summary, 2, (double) report.summary().equipmentCount(), styles, 0);
        setNumber(summary, 3, (double) report.summary().faultCount(), styles, 0);
        setRate(summary, 4, report.summary().faultRate(), styles);
        setNumber(summary, 5, (double) report.summary().totalDowntimeMinutes(), styles, 0);
        setHours(summary, 6, report.summary().mtbfHours(), styles);
        setHours(summary, 7, report.summary().mttrHours(), styles);
        setHours(summary, 8, report.summary().responseHours(), styles);
        rowIdx++;

        // 及时率指标（与页面汇总卡片口径一致：分母为统计期内已关闭紧急工单数，2 小时内关闭计为及时）
        Row timelyRateRow = sheet.createRow(rowIdx++);
        setText(timelyRateRow, 0, "工单及时率", styles);
        setRate(timelyRateRow, 1, report.summary().timelyRate(), styles);
        Row urgentRow = sheet.createRow(rowIdx++);
        setText(urgentRow, 0, "紧急已关闭工单数", styles);
        setNumber(urgentRow, 1, (double) report.summary().urgentOrderCount(), styles, 0);
        Row timelyRow = sheet.createRow(rowIdx);
        setText(timelyRow, 0, "2 小时内关闭工单数", styles);
        setNumber(timelyRow, 1, (double) report.summary().timelyOrderCount(), styles, 0);
        for (int i = 0; i < headers.length; i++) {
            sheet.setColumnWidth(i, 18 * 256);
        }
    }

    private void writeWorkloadSheet(Workbook workbook, Styles styles, StatQuery query, Long userId, UserContext user) {
        WorkloadReportVO report = statService.workload(query, userId, user);
        Sheet sheet = workbook.createSheet("人员工作量");
        int rowIdx = 0;
        writeTitle(sheet, rowIdx++, "人员工作量报表", styles);
        writeConditions(sheet, rowIdx++, query, null, styles);
        rowIdx++;
        String[] headers = {"技术员", "接单数", "完成数", "关闭数", "驳回次数", "维修工时合计（小时）"};
        writeHeader(sheet, rowIdx++, headers, styles);
        for (WorkloadRowVO row : report.rows()) {
            Row excelRow = sheet.createRow(rowIdx++);
            setText(excelRow, 0, row.userName(), styles);
            setNumber(excelRow, 1, (double) row.acceptedCount(), styles, 0);
            setNumber(excelRow, 2, (double) row.completedCount(), styles, 0);
            setNumber(excelRow, 3, (double) row.closedCount(), styles, 0);
            setNumber(excelRow, 4, (double) row.rejectCount(), styles, 0);
            setHours(excelRow, 5, row.workHours(), styles);
        }
        for (int i = 0; i < headers.length; i++) {
            sheet.setColumnWidth(i, 20 * 256);
        }
    }

    private void writePartsSheet(Workbook workbook, Styles styles, StatQuery query) {
        PartsReportVO report = statService.parts(query);
        Sheet sheet = workbook.createSheet("备件消耗");
        int rowIdx = 0;
        writeTitle(sheet, rowIdx++, "备件消耗报表", styles);
        writeConditions(sheet, rowIdx++, query, null, styles);
        Row summary = sheet.createRow(rowIdx++);
        setText(summary, 0, "消耗总数量", styles);
        setNumber(summary, 1, (double) report.summary().totalQuantity(), styles, 0);
        setText(summary, 2, "消耗总金额（元）", styles);
        setMoney(summary, 3, report.summary().totalAmount(), styles);
        setText(summary, 4, "缺件关闭工单数", styles);
        setNumber(summary, 5, (double) report.summary().shortageOrderCount(), styles, 0);
        rowIdx++;

        String[] headers = {"备件编号", "备件名称", "规格型号", "单位", "消耗数量", "消耗金额（元）"};
        writeHeader(sheet, rowIdx++, headers, styles);
        for (PartsRowVO row : report.rows()) {
            Row excelRow = sheet.createRow(rowIdx++);
            setText(excelRow, 0, row.partNo(), styles);
            setText(excelRow, 1, row.partName(), styles);
            setText(excelRow, 2, row.spec() == null ? "" : row.spec(), styles);
            setText(excelRow, 3, row.unit(), styles);
            setNumber(excelRow, 4, (double) row.quantity(), styles, 0);
            setMoney(excelRow, 5, row.amount(), styles);
        }
        for (int i = 0; i < headers.length; i++) {
            sheet.setColumnWidth(i, 20 * 256);
        }
    }

    // ------------------------------------------------------------------ cells

    private void writeTitle(Sheet sheet, int rowIdx, String title, Styles styles) {
        Row row = sheet.createRow(rowIdx);
        Cell cell = row.createCell(0);
        cell.setCellValue(title);
        cell.setCellStyle(styles.title);
    }

    private void writeConditions(Sheet sheet, int rowIdx, StatQuery query, String extra, Styles styles) {
        String deptName = "全部";
        if (query.deptId() != null) {
            deptName = departmentService.list().stream()
                    .filter(dept -> Objects.equals(dept.id(), query.deptId()))
                    .map(DepartmentVO::name).findFirst().orElse("ID#" + query.deptId());
        }
        String categoryName = "全部";
        if (query.categoryId() != null) {
            EqCategory category = categoryMapper.selectById(query.categoryId());
            categoryName = category == null ? "ID#" + query.categoryId() : category.getName();
        }
        LocalDate end = query.endDate() != null ? query.endDate() : LocalDate.now();
        LocalDate start = query.startDate() != null ? query.startDate() : end.minusDays(29);
        StringBuilder sb = new StringBuilder();
        sb.append("统计期：").append(start).append(" 至 ").append(end)
                .append(" ｜ 车间：").append(deptName)
                .append(" ｜ 分类：").append(categoryName);
        if (extra != null) {
            sb.append(" ｜ ").append(extra);
        }
        Row row = sheet.createRow(rowIdx);
        row.createCell(0).setCellValue(sb.toString());
    }

    private void writeHeader(Sheet sheet, int rowIdx, String[] headers, Styles styles) {
        Row row = sheet.createRow(rowIdx);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(styles.header);
        }
    }

    private void setText(Row row, int col, String value, Styles styles) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(styles.text);
    }

    private void setNumber(Row row, int col, Double value, Styles styles, int scale) {
        Cell cell = row.createCell(col);
        if (value == null) {
            cell.setCellValue("—");
            cell.setCellStyle(styles.text);
            return;
        }
        cell.setCellValue(value);
        cell.setCellStyle(scale == 0 ? styles.integer : styles.number);
    }

    private void setRate(Row row, int col, BigDecimal value, Styles styles) {
        Cell cell = row.createCell(col);
        if (value == null) {
            cell.setCellValue("—");
            cell.setCellStyle(styles.text);
            return;
        }
        cell.setCellValue(value.doubleValue());
        cell.setCellStyle(styles.rate);
    }

    private void setHours(Row row, int col, BigDecimal value, Styles styles) {
        Cell cell = row.createCell(col);
        if (value == null) {
            cell.setCellValue("—");
            cell.setCellStyle(styles.text);
            return;
        }
        cell.setCellValue(value.doubleValue());
        cell.setCellStyle(styles.hours);
    }

    private void setMoney(Row row, int col, BigDecimal value, Styles styles) {
        Cell cell = row.createCell(col);
        if (value == null) {
            cell.setCellValue("—");
            cell.setCellStyle(styles.text);
            return;
        }
        cell.setCellValue(value.doubleValue());
        cell.setCellStyle(styles.money);
    }

    private String dimensionLabel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "设备";
        }
        return switch (raw.trim().toUpperCase()) {
            case "CATEGORY" -> "分类";
            case "DEPT" -> "车间";
            default -> "设备";
        };
    }

    /** 单元格样式集合 */
    private static final class Styles {
        private final CellStyle title;
        private final CellStyle header;
        private final CellStyle text;
        private final CellStyle integer;
        private final CellStyle number;
        private final CellStyle rate;
        private final CellStyle hours;
        private final CellStyle money;

        private Styles(Workbook workbook) {
            Font boldFont = workbook.createFont();
            boldFont.setBold(true);

            this.title = workbook.createCellStyle();
            this.title.setFont(boldFont);

            this.header = workbook.createCellStyle();
            this.header.setFont(boldFont);
            this.header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            this.header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            this.header.setAlignment(HorizontalAlignment.CENTER);
            this.header.setBorderBottom(BorderStyle.THIN);

            this.text = workbook.createCellStyle();
            this.text.setBorderBottom(BorderStyle.THIN);

            this.integer = workbook.createCellStyle();
            this.integer.setDataFormat(workbook.createDataFormat().getFormat("0"));
            this.integer.setBorderBottom(BorderStyle.THIN);

            this.number = workbook.createCellStyle();
            this.number.setDataFormat(workbook.createDataFormat().getFormat("0.00"));
            this.number.setBorderBottom(BorderStyle.THIN);

            this.rate = workbook.createCellStyle();
            this.rate.setDataFormat(workbook.createDataFormat().getFormat("0.00"));
            this.rate.setBorderBottom(BorderStyle.THIN);

            this.hours = workbook.createCellStyle();
            this.hours.setDataFormat(workbook.createDataFormat().getFormat("0.0"));
            this.hours.setBorderBottom(BorderStyle.THIN);

            this.money = workbook.createCellStyle();
            this.money.setDataFormat(workbook.createDataFormat().getFormat("#,##0.00"));
            this.money.setBorderBottom(BorderStyle.THIN);
        }
    }
}
