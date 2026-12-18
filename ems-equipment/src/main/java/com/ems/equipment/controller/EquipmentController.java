package com.ems.equipment.controller;

import com.ems.common.enums.EquipmentStatus;
import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.PageResult;
import com.ems.common.web.Result;
import com.ems.equipment.dto.EquipmentRequest;
import com.ems.equipment.dto.EquipmentStatusRequest;
import com.ems.equipment.service.EquipmentService;
import com.ems.equipment.vo.EquipmentVO;
import com.ems.equipment.vo.ScanVO;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/equipments")
public class EquipmentController {

    private final EquipmentService equipmentService;

    public EquipmentController(EquipmentService equipmentService) {
        this.equipmentService = equipmentService;
    }

    @GetMapping
    public Result<PageResult<EquipmentVO>> page(@RequestParam(defaultValue = "1") int pageNum,
                                                @RequestParam(defaultValue = "10") int pageSize,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) Long deptId,
                                                @RequestParam(required = false) Long categoryId,
                                                @RequestParam(required = false) Long locationId,
                                                @RequestParam(required = false) EquipmentStatus status) {
        return Result.success(equipmentService.page(UserContext.get(), pageNum, pageSize, keyword,
                deptId, categoryId, locationId, status));
    }

    @GetMapping("/scan")
    public Result<ScanVO> scan(@RequestParam String code) {
        return Result.success(equipmentService.scan(code, UserContext.get()));
    }

    @GetMapping("/{id}")
    public Result<EquipmentVO> get(@PathVariable Long id) {
        return Result.success(equipmentService.get(id, UserContext.get()));
    }

    @PostMapping
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<EquipmentVO> create(@Valid @RequestBody EquipmentRequest request) {
        return Result.success(equipmentService.create(request));
    }

    @PutMapping("/{id}")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<EquipmentVO> update(@PathVariable Long id, @Valid @RequestBody EquipmentRequest request) {
        return Result.success(equipmentService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<Void> delete(@PathVariable Long id) {
        equipmentService.delete(id);
        return Result.success();
    }

    @PutMapping("/{id}/status")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<EquipmentVO> changeStatus(@PathVariable Long id,
                                            @Valid @RequestBody EquipmentStatusRequest request) {
        return Result.success(equipmentService.changeStatus(id, request));
    }

    @GetMapping("/{id}/qrcode")
    public ResponseEntity<byte[]> qrcode(@PathVariable Long id) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(equipmentService.qrPng(id, UserContext.get()));
    }
}
