package com.ems.repair.dto;

import com.ems.common.enums.Priority;

public record WorkOrderPriorityRequest(Priority priority, String reason) {
}
