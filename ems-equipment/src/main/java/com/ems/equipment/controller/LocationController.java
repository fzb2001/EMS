package com.ems.equipment.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.web.Result;
import com.ems.equipment.dto.LocationCreateRequest;
import com.ems.equipment.dto.LocationUpdateRequest;
import com.ems.equipment.service.LocationService;
import com.ems.equipment.vo.LocationNodeVO;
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
@RequestMapping("/api/locations")
public class LocationController {

    private final LocationService locationService;

    public LocationController(LocationService locationService) {
        this.locationService = locationService;
    }

    @GetMapping("/tree")
    public Result<List<LocationNodeVO>> tree() {
        return Result.success(locationService.tree());
    }

    @PostMapping
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<LocationNodeVO> create(@Valid @RequestBody LocationCreateRequest request) {
        return Result.success(locationService.create(request));
    }

    @PutMapping("/{id}")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<LocationNodeVO> update(@PathVariable Long id, @Valid @RequestBody LocationUpdateRequest request) {
        return Result.success(locationService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<Void> delete(@PathVariable Long id) {
        locationService.delete(id);
        return Result.success();
    }
}
