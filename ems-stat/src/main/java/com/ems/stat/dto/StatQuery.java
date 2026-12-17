package com.ems.stat.dto;

import java.time.LocalDate;

/**
 * 统计查询公共参数：日期范围（默认近 30 天）、车间、分类、维度（仅故障类使用）。
 */
public record StatQuery(LocalDate startDate, LocalDate endDate, Long deptId, Long categoryId,
                        String dimension) {
}
