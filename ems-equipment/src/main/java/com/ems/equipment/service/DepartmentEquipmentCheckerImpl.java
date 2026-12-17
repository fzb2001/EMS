package com.ems.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.system.spi.DepartmentEquipmentChecker;
import org.springframework.stereotype.Component;

/**
 * 车间删除保护实现：该车间（dept_id）下存在未删除设备时拒绝删除车间。
 */
@Component
public class DepartmentEquipmentCheckerImpl implements DepartmentEquipmentChecker {

    private final EqEquipmentMapper equipmentMapper;

    public DepartmentEquipmentCheckerImpl(EqEquipmentMapper equipmentMapper) {
        this.equipmentMapper = equipmentMapper;
    }

    @Override
    public boolean hasEquipments(Long deptId) {
        if (deptId == null) {
            return false;
        }
        return equipmentMapper.selectCount(new LambdaQueryWrapper<EqEquipment>()
                .eq(EqEquipment::getDeptId, deptId)) > 0;
    }
}
