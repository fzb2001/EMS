package com.ems.schedule.controller;

import com.ems.common.enums.Role;
import com.ems.common.security.RequireRole;
import com.ems.common.security.UserContext;
import com.ems.common.web.Result;
import com.ems.schedule.dto.ScheduleCopyRequest;
import com.ems.schedule.dto.ScheduleCreateRequest;
import com.ems.schedule.service.ScheduleService;
import com.ems.schedule.vo.ScheduleCopyVO;
import com.ems.schedule.vo.ScheduleVO;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @GetMapping
    public Result<List<ScheduleVO>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.success(scheduleService.list(startDate, endDate));
    }

    @GetMapping("/today")
    public Result<List<ScheduleVO>> today() {
        return Result.success(scheduleService.today());
    }

    @PostMapping
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<List<ScheduleVO>> create(@Valid @RequestBody ScheduleCreateRequest request) {
        return Result.success(scheduleService.create(request, UserContext.get()));
    }

    @DeleteMapping("/{id}")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<Void> delete(@PathVariable Long id) {
        scheduleService.delete(id);
        return Result.success();
    }

    @PostMapping("/copy")
    @RequireRole(Role.EQUIP_MANAGER)
    public Result<ScheduleCopyVO> copy(@Valid @RequestBody ScheduleCopyRequest request) {
        return Result.success(scheduleService.copy(request, UserContext.get()));
    }
}
