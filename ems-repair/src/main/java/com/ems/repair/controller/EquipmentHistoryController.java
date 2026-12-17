package com.ems.repair.controller;

import com.ems.common.security.UserContext;
import com.ems.common.web.Result;
import com.ems.repair.service.WorkOrderQueryService;
import com.ems.repair.vo.EquipmentHistoryVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * T65 设备维修历史接口：设备详情页时间线（全部历史工单）。
 */
@RestController
@RequestMapping("/api/equipments")
public class EquipmentHistoryController {

    private final WorkOrderQueryService queryService;

    public EquipmentHistoryController(WorkOrderQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/{id}/history")
    public Result<List<EquipmentHistoryVO>> history(@PathVariable Long id) {
        return Result.success(queryService.equipmentHistory(id, UserContext.get()));
    }
}
