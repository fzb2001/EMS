package com.ems.repair.controller;

import com.ems.common.enums.Priority;
import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.repair.dto.WorkOrderAssignRequest;
import com.ems.repair.dto.WorkOrderCancelRequest;
import com.ems.repair.dto.WorkOrderQuery;
import com.ems.repair.service.WorkOrderQueryService;
import com.ems.repair.service.WorkOrderService;
import com.ems.repair.vo.WorkOrderBriefVO;
import com.ems.repair.vo.WorkOrderDetailVO;
import com.ems.repair.vo.WorkOrderVO;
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
@RequestMapping("/api/work-orders")
public class WorkOrderController {

    private final WorkOrderQueryService queryService;
    private final WorkOrderService workOrderService;

    public WorkOrderController(WorkOrderQueryService queryService, WorkOrderService workOrderService) {
        this.queryService = queryService;
        this.workOrderService = workOrderService;
    }

    @GetMapping
    public Result<PageResult<WorkOrderVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) String equipmentKeyword,
            @RequestParam(required = false) List<WorkOrderStatus> status,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Boolean overdueOnly,
            @RequestParam(required = false) String sort) {
        WorkOrderQuery query = new WorkOrderQuery(pageNum, pageSize, orderNo, equipmentKeyword, status, priority,
                assigneeId, deptId, startDate, endDate, overdueOnly, sort);
        return Result.success(queryService.page(query, UserContext.get()));
    }

    @GetMapping("/my")
    @RequireRole(Role.TECHNICIAN)
    public Result<PageResult<WorkOrderVO>> my(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) List<WorkOrderStatus> status,
            @RequestParam(required = false) String sort) {
        WorkOrderQuery query = new WorkOrderQuery(pageNum, pageSize, null, null, status, null, null, null,
                null, null, null, sort);
        return Result.success(queryService.my(query, UserContext.get()));
    }

    @GetMapping("/{id}")
    public Result<WorkOrderDetailVO> detail(@PathVariable Long id) {
        return Result.success(queryService.detail(id, UserContext.get()));
    }

    @PostMapping("/{id}/assign")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<WorkOrderBriefVO> assign(@PathVariable Long id,
                                           @Valid @RequestBody WorkOrderAssignRequest request) {
        return Result.success(workOrderService.assign(id, request.assigneeId(), request.remark(), UserContext.get()));
    }

    @PostMapping("/{id}/reassign")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<WorkOrderBriefVO> reassign(@PathVariable Long id,
                                             @Valid @RequestBody WorkOrderAssignRequest request) {
        return Result.success(workOrderService.reassign(id, request.assigneeId(), request.remark(),
                UserContext.get()));
    }

    @PostMapping("/{id}/accept")
    @RequireRole(Role.TECHNICIAN)
    public Result<WorkOrderBriefVO> accept(@PathVariable Long id) {
        return Result.success(workOrderService.accept(id, UserContext.get()));
    }

    @PostMapping("/{id}/cancel")
    @RequireRole({Role.EQUIP_MANAGER, Role.OPERATOR})
    public Result<WorkOrderBriefVO> cancel(@PathVariable Long id,
                                           @Valid @RequestBody WorkOrderCancelRequest request) {
        return Result.success(workOrderService.cancelOrder(id, request.reason(), request.equipmentRestored(),
                UserContext.get()));
    }
}
