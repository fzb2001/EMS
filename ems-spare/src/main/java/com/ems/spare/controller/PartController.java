package com.ems.spare.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.spare.dto.PartCreateRequest;
import com.ems.spare.dto.PartQuery;
import com.ems.spare.dto.PartUpdateRequest;
import com.ems.spare.dto.StockAdjustRequest;
import com.ems.spare.service.PartService;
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

@RestController
@RequestMapping("/api/parts")
public class PartController {

    private final PartService partService;

    public PartController(PartService partService) {
        this.partService = partService;
    }

    @GetMapping
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN, Role.TECHNICIAN})
    public Result<PageResult<com.ems.spare.vo.PartVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "false") Boolean lowStock) {
        return Result.success(partService.page(new PartQuery(pageNum, pageSize, keyword, lowStock)));
    }

    @PostMapping
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<com.ems.spare.vo.PartVO> create(@Valid @RequestBody PartCreateRequest request) {
        return Result.success(partService.create(request, UserContext.get()));
    }

    @PutMapping("/{id}")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<com.ems.spare.vo.PartVO> update(@PathVariable Long id,
                                                  @Valid @RequestBody PartUpdateRequest request) {
        return Result.success(partService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<Void> delete(@PathVariable Long id) {
        partService.delete(id);
        return Result.success();
    }

    @PostMapping("/{id}/stock-adjust")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<com.ems.spare.vo.StockAdjustVO> adjustStock(@PathVariable Long id,
                                                              @Valid @RequestBody StockAdjustRequest request) {
        return Result.success(partService.adjustStock(id, request, UserContext.get()));
    }

    @GetMapping("/{id}/logs")
    @RequireRole({Role.EQUIP_MANAGER, Role.ADMIN})
    public Result<PageResult<com.ems.spare.vo.StockLogVO>> logs(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(partService.partLogs(id, pageNum, pageSize));
    }
}
