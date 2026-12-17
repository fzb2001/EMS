package com.ems.equipment.service;

import com.ems.common.enums.EquipmentStatus;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 设备状态重算统一收口（不变量 I2'）：
 * MAINTENANCE ⟺ 存在活动停机工单 或 manual_maintenance=1；STOPPED / SCRAPPED 为人工状态，不自动覆盖。
 * 由报修/确认/取消等业务流程在事务内调用（M2 接入调用入口）。
 */
@Service
public class EquipmentStatusService {

    private final EqEquipmentMapper equipmentMapper;

    public EquipmentStatusService(EqEquipmentMapper equipmentMapper) {
        this.equipmentMapper = equipmentMapper;
    }

    @Transactional
    public EquipmentStatus recalc(Long equipmentId, boolean hasActiveDowntimeOrder) {
        EqEquipment equipment = equipmentMapper.selectByIdForUpdate(equipmentId);
        if (equipment == null) {
            throw BizException.notFound("设备不存在");
        }
        EquipmentStatus current = EquipmentStatus.valueOf(equipment.getStatus());
        if (current == EquipmentStatus.STOPPED || current == EquipmentStatus.SCRAPPED) {
            return current;
        }
        boolean manual = Integer.valueOf(1).equals(equipment.getManualMaintenance());
        EquipmentStatus target = (hasActiveDowntimeOrder || manual)
                ? EquipmentStatus.MAINTENANCE : EquipmentStatus.RUNNING;
        if (target != current) {
            EqEquipment update = new EqEquipment();
            update.setId(equipmentId);
            update.setStatus(target.name());
            equipmentMapper.updateById(update);
        }
        return target;
    }
}
