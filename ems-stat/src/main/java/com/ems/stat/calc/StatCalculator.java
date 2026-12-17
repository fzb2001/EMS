package com.ems.stat.calc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 统计口径纯计算（对应《开发文档》6.15 / 《04 核心业务模块设计》§11）：
 * 运行时长 = 设备台数 × 统计期总小时数 − 累计停机小时；
 * MTBF / MTTR / 响应时长按小时保留 1 位小数，故障率保留 2 位小数；除数为 0 统一返回 null。
 */
public final class StatCalculator {

    private static final BigDecimal HOURS_PER_DAY = BigDecimal.valueOf(24);
    private static final BigDecimal MINUTES_PER_HOUR = BigDecimal.valueOf(60);
    private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);
    private static final int HOUR_SCALE = 1;
    private static final int RATE_SCALE = 2;

    private StatCalculator() {
    }

    /** 统计期总小时数 = (endDate + 1 - startDate) 天 × 24 */
    public static BigDecimal periodHours(LocalDate startDate, LocalDate endDate) {
        long days = ChronoUnit.DAYS.between(startDate, endDate.plusDays(1));
        return HOURS_PER_DAY.multiply(BigDecimal.valueOf(days));
    }

    /**
     * 计算一组设备（单台或按维度聚合）的故障类指标。
     *
     * @param faultCount       统计期内已关闭故障工单数
     * @param equipmentCount   该维度下设备台数（用于运行时长合计与故障率分母）
     * @param downtimeMinutes  累计停机分钟数
     * @param repairSeconds    Σ(completed_at - accepted_at) 秒
     * @param responseSeconds  Σ(accepted_at - assigned_at) 秒
     * @param periodHours      单台设备的统计期总小时数
     */
    public static FaultMetrics compute(long faultCount, long equipmentCount, long downtimeMinutes,
                                       long repairSeconds, long responseSeconds, BigDecimal periodHours) {
        BigDecimal faultRate = equipmentCount == 0
                ? null
                : BigDecimal.valueOf(faultCount).divide(BigDecimal.valueOf(equipmentCount), RATE_SCALE,
                RoundingMode.HALF_UP);
        if (faultCount == 0) {
            return new FaultMetrics(faultRate, downtimeMinutes, null, null, null);
        }
        BigDecimal totalRunHours = periodHours.multiply(BigDecimal.valueOf(equipmentCount))
                .subtract(BigDecimal.valueOf(downtimeMinutes).divide(MINUTES_PER_HOUR, 6, RoundingMode.HALF_UP));
        BigDecimal faults = BigDecimal.valueOf(faultCount);
        BigDecimal mtbf = totalRunHours.divide(faults, HOUR_SCALE, RoundingMode.HALF_UP);
        BigDecimal mttr = BigDecimal.valueOf(repairSeconds).divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP)
                .divide(faults, HOUR_SCALE, RoundingMode.HALF_UP);
        BigDecimal response = BigDecimal.valueOf(responseSeconds).divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP)
                .divide(faults, HOUR_SCALE, RoundingMode.HALF_UP);
        return new FaultMetrics(faultRate, downtimeMinutes, mtbf, mttr, response);
    }

    /**
     * 工单及时率 = 统计期内紧急已关闭工单中 closed_at - assigned_at ≤ 2 小时 的工单数 ÷ 统计期内已关闭紧急工单数。
     * 分母为 0 返回 null（前端显示「—」）。
     */
    public static BigDecimal computeTimelyRate(long timelyCount, long urgentCount) {
        if (urgentCount <= 0) {
            return null;
        }
        return BigDecimal.valueOf(timelyCount).divide(BigDecimal.valueOf(urgentCount), RATE_SCALE,
                RoundingMode.HALF_UP);
    }

    public record FaultMetrics(BigDecimal faultRate, long downtimeMinutes,
                               BigDecimal mtbfHours, BigDecimal mttrHours, BigDecimal responseHours) {
    }
}
