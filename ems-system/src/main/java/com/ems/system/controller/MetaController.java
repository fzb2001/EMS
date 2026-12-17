package com.ems.system.controller;

import com.ems.common.web.Result;
import com.ems.system.service.DictService;
import com.ems.system.service.MetaService;
import com.ems.system.vo.DictOptionVO;
import com.ems.system.vo.EnumOptionVO;
import com.ems.system.vo.UserOptionVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final MetaService metaService;
    private final DictService dictService;

    public MetaController(MetaService metaService, DictService dictService) {
        this.metaService = metaService;
        this.dictService = dictService;
    }

    @GetMapping("/enums")
    public Result<Map<String, List<EnumOptionVO>>> enums() {
        return Result.success(metaService.enums());
    }

    @GetMapping("/dicts")
    public Result<List<DictOptionVO>> dicts(@RequestParam(required = false) String typeCode) {
        return Result.success(dictService.listEnabled(typeCode));
    }

    @GetMapping("/technicians")
    public Result<List<UserOptionVO>> technicians() {
        return Result.success(metaService.technicians());
    }

    @GetMapping("/supervisors")
    public Result<List<UserOptionVO>> supervisors(@RequestParam(required = false) Long deptId) {
        return Result.success(metaService.supervisors(deptId));
    }
}
