package com.ems.stat.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.Result;
import com.ems.stat.dto.StatQuery;
import com.ems.stat.service.StatExportService;
import com.ems.stat.service.StatService;
import com.ems.stat.vo.FaultReportVO;
import com.ems.stat.vo.OverviewVO;
import com.ems.stat.vo.PartsReportVO;
import com.ems.stat.vo.WorkloadReportVO;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/**
 * T51 统计报表接口（《03 接口设计》§10）。日期默认近 30 天；除零指标返回 null。
 */
@RestController
@RequestMapping("/api/stat")
public class StatController {

    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final StatService statService;
    private final StatExportService exportService;

    public StatController(StatService statService, StatExportService exportService) {
        this.statService = statService;
        this.exportService = exportService;
    }

    @GetMapping("/overview")
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN})
    public Result<OverviewVO> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long categoryId) {
        return Result.success(statService.overview(new StatQuery(startDate, endDate, deptId, categoryId, null)));
    }

    @GetMapping("/fault")
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN})
    public Result<FaultReportVO> fault(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String dimension) {
        return Result.success(statService.fault(new StatQuery(startDate, endDate, deptId, categoryId, dimension)));
    }

    @GetMapping("/workload")
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN, Role.TECHNICIAN})
    public Result<WorkloadReportVO> workload(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long userId) {
        return Result.success(statService.workload(new StatQuery(startDate, endDate, deptId, categoryId, null),
                userId, UserContext.get()));
    }

    /** T64 报表 Excel 导出：report=fault|workload|parts，内容与对应页面接口一致 */
    @GetMapping("/export")
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN, Role.TECHNICIAN})
    public ResponseEntity<byte[]> export(
            @RequestParam String report,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String dimension,
            @RequestParam(required = false) Long userId) {
        byte[] bytes = exportService.export(report, new StatQuery(startDate, endDate, deptId, categoryId, dimension),
                userId, UserContext.get());
        String filename = "stat-" + report.trim().toLowerCase() + "-" + LocalDate.now() + ".xlsx";
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(filename, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(bytes);
    }

    @GetMapping("/parts")
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN})
    public Result<PartsReportVO> parts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long categoryId) {
        return Result.success(statService.parts(new StatQuery(startDate, endDate, deptId, categoryId, null)));
    }
}
