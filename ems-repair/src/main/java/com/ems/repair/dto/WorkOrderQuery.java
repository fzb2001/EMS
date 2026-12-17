package com.ems.repair.dto;

import com.ems.common.enums.Priority;
import com.ems.common.enums.WorkOrderStatus;

import java.time.LocalDate;
import java.util.List;

public record WorkOrderQuery(
        int pageNum,
        int pageSize,
        String orderNo,
        String equipmentKeyword,
        List<WorkOrderStatus> status,
        Priority priority,
        Long assigneeId,
        Long deptId,
        LocalDate startDate,
        LocalDate endDate,
        Boolean overdueOnly,
        String sort) {
}
