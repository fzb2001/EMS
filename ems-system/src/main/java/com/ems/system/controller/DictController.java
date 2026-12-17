package com.ems.system.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.system.dto.DictItemRequest;
import com.ems.system.service.DictService;
import com.ems.system.vo.DictItemVO;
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
@RequestMapping("/api/system/dicts")
@RequireRole(Role.ADMIN)
public class DictController {

    private final DictService dictService;

    public DictController(DictService dictService) {
        this.dictService = dictService;
    }

    @GetMapping
    public Result<PageResult<DictItemVO>> page(@RequestParam(required = false) String typeCode,
                                               @RequestParam(defaultValue = "1") int pageNum,
                                               @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(dictService.page(typeCode, pageNum, pageSize));
    }

    @PostMapping
    public Result<DictItemVO> create(@Valid @RequestBody DictItemRequest request) {
        return Result.success(dictService.create(request));
    }

    @PutMapping("/{id}")
    public Result<DictItemVO> update(@PathVariable Long id, @Valid @RequestBody DictItemRequest request) {
        return Result.success(dictService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        dictService.delete(id);
        return Result.success();
    }
}
