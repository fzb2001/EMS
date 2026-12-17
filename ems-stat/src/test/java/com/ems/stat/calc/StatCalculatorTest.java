package com.ems.stat.calc;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 统计口径纯计算测试：对应《开发文档》6.15 公式与除零返回 null 的约定。
 */
class StatCalculatorTest {

    @Test
    void periodHours_isInclusiveDaysTimes24() {
        assertThat(StatCalculator.periodHours(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 10)))
                .isEqualByComparingTo("240");
        assertThat(StatCalculator.periodHours(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1)))
                .isEqualByComparingTo("24");
    }

    @Test
    void singleEquipment_formulasMatch615() {
        // 故障 2 次，停机 180 分钟，修复合计 3h，响应合计 1.5h，统计期 240h
        StatCalculator.FaultMetrics m = StatCalculator.compute(2, 1, 180, 10800, 5400,
                new BigDecimal("240"));
        assertThat(m.faultRate()).isEqualByComparingTo("2.0");       // 2 / 1
        assertThat(m.downtimeMinutes()).isEqualTo(180);
        assertThat(m.mtbfHours()).isEqualByComparingTo("118.5");     // (240 - 3) / 2
        assertThat(m.mttrHours()).isEqualByComparingTo("1.5");       // (3h) / 2
        assertThat(m.responseHours()).isEqualByComparingTo("0.8");    // (1.5h / 2 = 0.75 -> 0.8)
    }

    @Test
    void zeroFaultCount_mtbfMttrResponseAreNull() {
        StatCalculator.FaultMetrics m = StatCalculator.compute(0, 2, 0, 0, 0, new BigDecimal("480"));
        assertThat(m.faultRate()).isEqualByComparingTo("0");
        assertThat(m.mtbfHours()).isNull();
        assertThat(m.mttrHours()).isNull();
        assertThat(m.responseHours()).isNull();
    }

    @Test
    void zeroEquipmentCount_faultRateIsNull() {
        StatCalculator.FaultMetrics m = StatCalculator.compute(0, 0, 0, 0, 0, BigDecimal.ZERO);
        assertThat(m.faultRate()).isNull();
        assertThat(m.mtbfHours()).isNull();
    }

    @Test
    void aggregateDimension_runsHoursAcrossAllEquipmentsThenDividesByFaults() {
        // 4 台设备，统计期 240h，3 次故障，停机 180 分钟，修复 3.5h，响应 1.75h
        StatCalculator.FaultMetrics m = StatCalculator.compute(3, 4, 180, 12600, 6300,
                new BigDecimal("240"));
        assertThat(m.faultRate()).isEqualByComparingTo("0.75");
        assertThat(m.mtbfHours()).isEqualByComparingTo("319.0");  // (4*240 - 3) / 3 = 319
        assertThat(m.mttrHours()).isEqualByComparingTo("1.2");    // 3.5 / 3 = 1.166.. -> 1.2
        assertThat(m.responseHours()).isEqualByComparingTo("0.6");// 1.75 / 3 = 0.583.. -> 0.6
    }

    @Test
    void groupOfTwoEquipments_usesEquipmentCountInRunHours() {
        StatCalculator.FaultMetrics m = StatCalculator.compute(2, 2, 180, 10800, 5400,
                new BigDecimal("240"));
        assertThat(m.mtbfHours()).isEqualByComparingTo("238.5"); // (2*240 - 3) / 2
        assertThat(m.mttrHours()).isEqualByComparingTo("1.5");
        assertThat(m.responseHours()).isEqualByComparingTo("0.8");
        assertThat(m.faultRate()).isEqualByComparingTo("1.0");
    }

    @Test
    void timelyRate_dividesOnTimeUrgentClosedByAllUrgentClosed_andNullWhenDenominatorZero() {
        assertThat(StatCalculator.computeTimelyRate(1, 2)).isEqualByComparingTo("0.50");
        assertThat(StatCalculator.computeTimelyRate(2, 3)).isEqualByComparingTo("0.67");
        assertThat(StatCalculator.computeTimelyRate(0, 5)).isEqualByComparingTo("0.00");
        assertThat(StatCalculator.computeTimelyRate(0, 0)).isNull();
    }
}
