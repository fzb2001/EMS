package com.ems.schedule.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ems.schedule.entity.SchDuty;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;

@Mapper
public interface SchDutyMapper extends BaseMapper<SchDuty> {

    /**
     * 指定日期启用状态的维修技术员 ID（升序）：排班记录存在但用户已停用/角色变更时不出现在候选集。
     */
    @Select("SELECT d.technician_id FROM sch_duty d "
            + "JOIN sys_user u ON u.id = d.technician_id "
            + "WHERE d.duty_date = #{dutyDate} AND u.role = 'TECHNICIAN' AND u.status = 1 AND u.deleted = 0 "
            + "ORDER BY d.technician_id ASC")
    List<Long> selectEnabledTechnicianIds(@Param("dutyDate") LocalDate dutyDate);
}
