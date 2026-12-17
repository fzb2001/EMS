package com.ems.pm.service;

import com.ems.common.enums.EquipmentStatus;
import com.ems.equipment.event.EquipmentStatusChangedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 监听设备状态变更，实现 6.12.4：设备停用/报废时自动挂起计划，恢复运行后自动恢复计划且到期日不变。
 */
@Component
public class PmEquipmentStatusListener {

    private final PmPlanService planService;

    public PmEquipmentStatusListener(PmPlanService planService) {
        this.planService = planService;
    }

    @EventListener
    public void onEquipmentStatusChanged(EquipmentStatusChangedEvent event) {
        if (event.toStatus() == EquipmentStatus.STOPPED || event.toStatus() == EquipmentStatus.SCRAPPED) {
            planService.suspendByEquipment(event.equipmentId());
        } else if (event.toStatus() == EquipmentStatus.RUNNING) {
            planService.resumeByEquipment(event.equipmentId());
        }
    }
}
