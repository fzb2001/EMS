package com.ems.system.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.web.Result;
import com.ems.system.dto.DepartmentRequest;
import com.ems.system.service.DepartmentService;
import com.ems.system.vo.DepartmentVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/system/departments")
public class DepartmentController {

    private final DepartmentService departmentService;

    public DepartmentController(DepartmentService departmentService) {
        this.departmentService = departmentService;
    }

    @GetMapping
    public Result<List<DepartmentVO>> list() {
        return Result.success(departmentService.list());
    }

    @PostMapping
    @RequireRole(Role.ADMIN)
    public Result<DepartmentVO> create(@Valid @RequestBody DepartmentRequest request) {
        return Result.success(departmentService.create(request));
    }

    @PutMapping("/{id}")
    @RequireRole(Role.ADMIN)
    public Result<DepartmentVO> update(@PathVariable Long id, @Valid @RequestBody DepartmentRequest request) {
        return Result.success(departmentService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @RequireRole(Role.ADMIN)
    public Result<Void> delete(@PathVariable Long id) {
        departmentService.delete(id);
        return Result.success();
    }
}
