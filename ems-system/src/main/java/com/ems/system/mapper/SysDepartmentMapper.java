package com.ems.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.system.entity.SysDepartment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysDepartmentMapper extends BaseMapper<SysDepartment> {

    @Select("SELECT COUNT(*) FROM sys_department WHERE code = #{code}")
    long countByCodeIncludingDeleted(@Param("code") String code);

    @Select("SELECT COUNT(*) FROM sys_department WHERE code = #{code} AND id <> #{excludeId}")
    long countByCodeExcludingId(@Param("code") String code, @Param("excludeId") Long excludeId);
}
