package com.ems.spare.controller;

import com.ems.common.enums.Role;
import com.ems.common.enums.StockChangeType;
import com.ems.common.security.RequireRole;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.spare.dto.StockLogQuery;
import com.ems.spare.service.PartService;
import com.ems.spare.vo.StockLogVO;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/stock-logs")
public class StockLogController {

    private final PartService partService;

    public StockLogController(PartService partService) {
        this.partService = partService;
    }

    @GetMapping
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN})
    public Result<PageResult<StockLogVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) Long partId,
            @RequestParam(required = false) StockChangeType changeType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(partService.queryLogs(new StockLogQuery(pageNum, pageSize, partId, changeType,
                startDate, endDate)));
    }
}
