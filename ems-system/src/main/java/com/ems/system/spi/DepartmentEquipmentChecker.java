package com.ems.system.spi;

/**
 * 车间删除保护扩展点：由 ems-equipment 实现为查询该车间下是否存在未删除设备。
 * 未提供实现时视为无设备引用。
 */
public interface DepartmentEquipmentChecker {

    boolean hasEquipments(Long deptId);
}
