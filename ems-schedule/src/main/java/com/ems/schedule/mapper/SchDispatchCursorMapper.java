package com.ems.schedule.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/**
 * 轮询派工游标（sch_dispatch_cursor）：主键为值班日期，每天一条。
 * 当日首单 insertIgnore 生成 last_technician_id=0 的行，再 selectForUpdate 加行锁串行化并发派工。
 */
@Mapper
public interface SchDispatchCursorMapper {

    @Insert("INSERT IGNORE INTO sch_dispatch_cursor (duty_date, last_technician_id) VALUES (#{dutyDate}, 0)")
    int insertIgnore(@Param("dutyDate") LocalDate dutyDate);

    @Select("SELECT last_technician_id FROM sch_dispatch_cursor WHERE duty_date = #{dutyDate} FOR UPDATE")
    Long selectForUpdate(@Param("dutyDate") LocalDate dutyDate);

    @Insert("INSERT INTO sch_dispatch_cursor (duty_date, last_technician_id) VALUES (#{dutyDate}, #{technicianId}) "
            + "ON DUPLICATE KEY UPDATE last_technician_id = #{technicianId}")
    int upsertLastTechnician(@Param("dutyDate") LocalDate dutyDate, @Param("technicianId") Long technicianId);

    @Select("SELECT last_technician_id FROM sch_dispatch_cursor WHERE duty_date = #{dutyDate}")
    Long selectLastTechnicianId(@Param("dutyDate") LocalDate dutyDate);
}
