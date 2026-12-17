package com.ems.pm.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.pm.dto.PmPlanRequest;
import com.ems.pm.dto.PmPlanStatusRequest;
import com.ems.pm.service.PmGenerationService;
import com.ems.pm.service.PmPlanService;
import com.ems.pm.vo.PmGenerateVO;
import com.ems.pm.vo.PmGenerationLogVO;
import com.ems.pm.vo.PmPlanVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * T60 PM 计划管理接口（《03 接口设计》§12）；计划接口仅设备管理员/系统管理员可用。
 */
@RestController
@RequestMapping("/api/pm")
@RequireRole({Role.EQUIP_MANAGER, Role.ADMIN})
public class PmPlanController {

    private final PmPlanService planService;
    private final PmGenerationService generationService;

    public PmPlanController(PmPlanService planService, PmGenerationService generationService) {
        this.planService = planService;
        this.generationService = generationService;
    }

    @GetMapping("/plans")
    public Result<PageResult<PmPlanVO>> page(@RequestParam(defaultValue = "1") int pageNum,
                                             @RequestParam(defaultValue = "10") int pageSize,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String status,
                                             @RequestParam(required = false) Long equipmentId) {
        return Result.success(planService.page(pageNum, pageSize, keyword, status, equipmentId));
    }

    @PostMapping("/plans")
    public Result<PmPlanVO> create(@Valid @RequestBody PmPlanRequest request) {
        return Result.success(planService.create(request));
    }

    @PutMapping("/plans/{id}")
    public Result<PmPlanVO> update(@PathVariable Long id, @Valid @RequestBody PmPlanRequest request) {
        return Result.success(planService.update(id, request));
    }

    @DeleteMapping("/plans/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        planService.delete(id);
        return Result.success();
    }

    @PutMapping("/plans/{id}/status")
    public Result<PmPlanVO> changeStatus(@PathVariable Long id,
                                         @RequestBody(required = false) PmPlanStatusRequest request) {
        return Result.success(planService.changeStatus(id, request == null ? null : request.status()));
    }

    @PostMapping("/plans/{id}/generate")
    public Result<PmGenerateVO> generate(@PathVariable Long id) {
        return Result.success(generationService.manualGenerate(id, UserContext.get()));
    }

    @GetMapping("/generation-logs")
    public Result<PageResult<PmGenerationLogVO>> logs(@RequestParam(defaultValue = "1") int pageNum,
                                                      @RequestParam(defaultValue = "10") int pageSize,
                                                      @RequestParam(required = false) Long planId,
                                                      @RequestParam(required = false) String result,
                                                      @RequestParam(required = false) String keyword) {
        return Result.success(planService.pageLogs(pageNum, pageSize, planId, result, keyword));
    }

    @GetMapping("/plans/{id}/logs")
    public Result<List<PmGenerationLogVO>> planLogs(@PathVariable Long id,
                                                    @RequestParam(defaultValue = "20") int limit) {
        planService.requirePlan(id);
        return Result.success(planService.recentLogs(id, limit));
    }
}
