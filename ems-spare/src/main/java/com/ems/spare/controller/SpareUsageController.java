package com.ems.spare.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.spare.dto.UsageCreateRequest;
import com.ems.spare.dto.UsageQuery;
import com.ems.spare.service.SpareUsageService;
import com.ems.spare.vo.UsageResultVO;
import com.ems.spare.vo.UsageVO;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/spare-usages")
public class SpareUsageController {

    private final SpareUsageService usageService;

    public SpareUsageController(SpareUsageService usageService) {
        this.usageService = usageService;
    }

    @PostMapping
    @RequireRole(Role.TECHNICIAN)
    public Result<UsageResultVO> use(@Valid @RequestBody UsageCreateRequest request) {
        return Result.success(usageService.use(request, UserContext.get()));
    }

    @GetMapping
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN, Role.TECHNICIAN})
    public Result<PageResult<UsageVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) Long workOrderId,
            @RequestParam(required = false) Long partId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(usageService.page(new UsageQuery(pageNum, pageSize, workOrderId, partId, startDate,
                endDate), UserContext.get()));
    }
}
