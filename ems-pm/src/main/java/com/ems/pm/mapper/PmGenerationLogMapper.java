package com.ems.pm.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.pm.entity.PmGenerationLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

@Mapper
public interface PmGenerationLogMapper extends BaseMapper<PmGenerationLog> {

    @Select("SELECT COUNT(*) FROM pm_generation_log WHERE plan_id = #{planId} AND result = 'GENERATED'")
    int countGenerated(@Param("planId") Long planId);

    @Select("SELECT * FROM pm_generation_log WHERE plan_id = #{planId} AND due_date = #{dueDate} LIMIT 1")
    PmGenerationLog selectByPlanAndDue(@Param("planId") Long planId, @Param("dueDate") LocalDate dueDate);
}
