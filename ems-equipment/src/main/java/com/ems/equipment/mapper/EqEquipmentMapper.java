package com.ems.equipment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.equipment.entity.EqEquipment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface EqEquipmentMapper extends BaseMapper<EqEquipment> {

    /** 设备状态重算前加行锁，避免并发重算 */
    @Select("SELECT * FROM eq_equipment WHERE id = #{id} AND deleted = 0 FOR UPDATE")
    EqEquipment selectByIdForUpdate(@Param("id") Long id);

    /** 取同前缀最大设备编码（含已逻辑删除行，与唯一索引 uk_equipment_code 一致）；pattern 形如 EQ-CNC-% */
    @Select("SELECT MAX(code) FROM eq_equipment WHERE code LIKE #{pattern}")
    String selectMaxCodeByPrefix(@Param("pattern") String pattern);
}
