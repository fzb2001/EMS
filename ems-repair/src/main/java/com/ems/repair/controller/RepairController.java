package com.ems.repair.controller;

import com.ems.common.enums.Priority;
import com.ems.common.enums.RequestStatus;
import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.repair.dto.RepairCancelRequest;
import com.ems.repair.dto.RepairQuery;
import com.ems.repair.dto.SubmitRepairRequest;
import com.ems.repair.service.RepairQueryService;
import com.ems.repair.service.RepairService;
import com.ems.repair.service.WorkOrderService;
import com.ems.repair.vo.RepairDetailVO;
import com.ems.repair.vo.RepairVO;
import com.ems.repair.vo.SubmitRepairVO;
import com.ems.repair.vo.WorkOrderBriefVO;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/repairs")
public class RepairController {

    private final RepairService repairService;
    private final RepairQueryService repairQueryService;
    private final WorkOrderService workOrderService;

    public RepairController(RepairService repairService, RepairQueryService repairQueryService,
                            WorkOrderService workOrderService) {
        this.repairService = repairService;
        this.repairQueryService = repairQueryService;
        this.workOrderService = workOrderService;
    }

    @PostMapping
    @RequireRole({Role.OPERATOR, Role.PRODUCTION_SUPERVISOR})
    public Result<SubmitRepairVO> submit(@Valid @RequestBody SubmitRepairRequest request) {
        return Result.success(repairService.submit(request, UserContext.get()));
    }

    @GetMapping
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN, Role.OPERATOR, Role.PRODUCTION_SUPERVISOR})
    public Result<PageResult<RepairVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) RequestStatus status,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long equipmentId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        RepairQuery query = new RepairQuery(pageNum, pageSize, status, deptId, equipmentId, keyword, priority,
                startDate, endDate);
        return Result.success(repairQueryService.page(query, UserContext.get()));
    }

    @GetMapping("/my")
    public Result<List<RepairVO>> my() {
        return Result.success(repairQueryService.my(UserContext.get()));
    }

    @GetMapping("/{id}")
    public Result<RepairDetailVO> detail(@PathVariable Long id) {
        return Result.success(repairQueryService.detail(id, UserContext.get()));
    }

    @PostMapping("/{id}/cancel")
    @RequireRole({Role.OPERATOR, Role.EQUIP_MANAGER, Role.PRODUCTION_SUPERVISOR})
    public Result<WorkOrderBriefVO> cancel(@PathVariable Long id,
                                           @RequestBody(required = false) RepairCancelRequest request) {
        String reason = request == null ? null : request.reason();
        return Result.success(workOrderService.cancelRepair(id, reason, UserContext.get()));
    }
}
