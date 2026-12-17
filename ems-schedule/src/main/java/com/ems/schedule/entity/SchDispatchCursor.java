package com.ems.schedule.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("sch_dispatch_cursor")
public class SchDispatchCursor {

    @TableId(type = IdType.INPUT)
    private LocalDate dutyDate;
    private Long lastTechnicianId;
    private LocalDateTime updatedAt;

    public LocalDate getDutyDate() {
        return dutyDate;
    }

    public void setDutyDate(LocalDate dutyDate) {
        this.dutyDate = dutyDate;
    }

    public Long getLastTechnicianId() {
        return lastTechnicianId;
    }

    public void setLastTechnicianId(Long lastTechnicianId) {
        this.lastTechnicianId = lastTechnicianId;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
