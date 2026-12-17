package com.ems.repair.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.repair.entity.NtMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface NtMessageMapper extends BaseMapper<NtMessage> {

    @Select("SELECT id FROM sys_user WHERE role = #{role} AND status = 1 AND deleted = 0 ORDER BY id ASC")
    List<Long> selectEnabledUserIdsByRole(@Param("role") String role);

    @Select("SELECT id FROM sys_user WHERE role = 'OPERATOR' AND is_supervisor = 1 AND status = 1 AND deleted = 0 "
            + "AND dept_id = #{deptId} ORDER BY id ASC")
    List<Long> selectEnabledSupervisorIdsByDept(@Param("deptId") Long deptId);
}
