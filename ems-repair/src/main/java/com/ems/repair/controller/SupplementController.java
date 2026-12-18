package com.ems.repair.controller;

import com.ems.common.enums.Role;
import com.ems.common.enums.SupplementStatus;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.repair.dto.SupplementCreateRequest;
import com.ems.repair.dto.SupplementQuery;
import com.ems.repair.dto.SupplementRejectRequest;
import com.ems.repair.service.SupplementService;
import com.ems.repair.vo.SupplementActionVO;
import com.ems.repair.vo.SupplementVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/supplements")
public class SupplementController {

    private final SupplementService supplementService;

    public SupplementController(SupplementService supplementService) {
        this.supplementService = supplementService;
    }

    @PostMapping
    @RequireRole({Role.OPERATOR, Role.PRODUCTION_SUPERVISOR})
    public Result<SupplementVO> submit(@Valid @RequestBody SupplementCreateRequest request) {
        return Result.success(supplementService.submit(request, UserContext.get()));
    }

    @GetMapping
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN, Role.OPERATOR, Role.PRODUCTION_SUPERVISOR})
    public Result<PageResult<SupplementVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) SupplementStatus status,
            @RequestParam(required = false) Long workOrderId,
            @RequestParam(required = false) Long applicantId,
            @RequestParam(required = false) String keyword) {
        return Result.success(supplementService.page(new SupplementQuery(pageNum, pageSize, status, workOrderId,
                applicantId, keyword), UserContext.get()));
    }

    @GetMapping("/pending")
    public Result<List<SupplementVO>> pending() {
        return Result.success(supplementService.pending(UserContext.get()));
    }

    @GetMapping("/{id}")
    public Result<SupplementVO> detail(@PathVariable Long id) {
        return Result.success(supplementService.detail(id, UserContext.get()));
    }

    @PostMapping("/{id}/approve")
    @RequireRole({Role.OPERATOR, Role.EQUIP_MANAGER, Role.PRODUCTION_SUPERVISOR})
    public Result<SupplementActionVO> approve(@PathVariable Long id) {
        return Result.success(supplementService.approve(id, UserContext.get()));
    }

    @PostMapping("/{id}/reject")
    @RequireRole({Role.OPERATOR, Role.EQUIP_MANAGER, Role.PRODUCTION_SUPERVISOR})
    public Result<SupplementActionVO> reject(@PathVariable Long id,
                                             @RequestBody(required = false) SupplementRejectRequest request) {
        return Result.success(supplementService.reject(id, request == null ? null : request.reason(),
                UserContext.get()));
    }

    @PostMapping("/{id}/withdraw")
    @RequireRole({Role.OPERATOR, Role.PRODUCTION_SUPERVISOR})
    public Result<SupplementActionVO> withdraw(@PathVariable Long id) {
        return Result.success(supplementService.withdraw(id, UserContext.get()));
    }
}
