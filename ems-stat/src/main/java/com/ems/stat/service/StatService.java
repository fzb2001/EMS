package com.ems.stat.service;

import com.ems.common.enums.Role;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.stat.calc.StatCalculator;
import com.ems.stat.dto.StatQuery;
import com.ems.stat.mapper.StatMapper;
import com.ems.stat.mapper.row.EquipmentScopeRow;
import com.ems.stat.mapper.row.FaultAggRow;
import com.ems.stat.mapper.row.PartConsumptionRow;
import com.ems.stat.mapper.row.TimelyRow;
import com.ems.stat.mapper.row.WorkloadRow;
import com.ems.stat.vo.FaultReportVO;
import com.ems.stat.vo.FaultRowVO;
import com.ems.stat.vo.FaultSummaryVO;
import com.ems.stat.vo.OverviewVO;
import com.ems.stat.vo.PartsReportVO;
import com.ems.stat.vo.PartsRowVO;
import com.ems.stat.vo.WorkloadReportVO;
import com.ems.stat.vo.WorkloadRowVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * T51 统计报表服务：按《开发文档》6.15 口径实时聚合。
 * 故障类先按设备求各设备指标，再按维度（设备/分类/车间）汇总设备台数与运行时长；除数为 0 返回 null。
 */
@Service
public class StatService {

    private static final int DEFAULT_RANGE_DAYS = 30;

    private final StatMapper statMapper;

    public StatService(StatMapper statMapper) {
        this.statMapper = statMapper;
    }

    public FaultReportVO fault(StatQuery query) {
        Range range = resolve(query);
        Dimension dimension = parseDimension(query.dimension());
        List<EquipmentScopeRow> scope = statMapper.selectEquipmentScope(query.deptId(), query.categoryId());
        Map<Long, FaultAggRow> aggByEquipment = new HashMap<>();
        for (FaultAggRow row : statMapper.selectFaultAgg(range.startTime(), range.endExclusive(),
                query.deptId(), query.categoryId())) {
            aggByEquipment.put(row.getEquipmentId(), row);
        }

        Agg summaryAgg = new Agg();
        List<FaultRowVO> rows = new ArrayList<>();
        if (dimension == Dimension.EQUIPMENT) {
            for (EquipmentScopeRow eq : scope) {
                Agg agg = new Agg();
                FaultAggRow raw = aggByEquipment.get(eq.getEquipmentId());
                agg.add(1, raw);
                summaryAgg.add(1, raw);
                rows.add(toRow(eq.getEquipmentId(), eq.getEquipmentName(), eq.getEquipmentCode(), agg, range));
            }
        } else {
            Map<Long, Group> groups = new LinkedHashMap<>();
            for (EquipmentScopeRow eq : scope) {
                Long key = dimension == Dimension.CATEGORY ? eq.getCategoryId() : eq.getDeptId();
                String name = dimension == Dimension.CATEGORY ? eq.getCategoryName() : eq.getDeptName();
                String code = dimension == Dimension.CATEGORY ? eq.getCategoryCode() : eq.getDeptCode();
                Group group = groups.computeIfAbsent(key, k -> new Group(key, name, code));
                FaultAggRow raw = aggByEquipment.get(eq.getEquipmentId());
                group.agg.add(1, raw);
                summaryAgg.add(1, raw);
            }
            for (Group group : groups.values()) {
                rows.add(toRow(group.id, group.name, group.code, group.agg, range));
            }
        }
        rows.sort(Comparator.comparingInt(FaultRowVO::faultCount).reversed()
                .thenComparing(FaultRowVO::dimensionId, Comparator.nullsLast(Comparator.naturalOrder())));
        TimelyRow timelyRow = statMapper.selectTimelyCounts(range.startTime(), range.endExclusive(),
                query.deptId(), query.categoryId());
        long urgentCount = timelyRow == null ? 0L : nvl(timelyRow.getUrgentCount());
        long timelyCount = timelyRow == null ? 0L : nvl(timelyRow.getTimelyCount());
        FaultSummaryVO summary = toSummary(summaryAgg, range, urgentCount, timelyCount);
        return new FaultReportVO(summary, rows);
    }

    public WorkloadReportVO workload(StatQuery query, Long userId, UserContext user) {
        Range range = resolve(query);
        Long effectiveUserId = userId;
        if (user != null && user.getRole() == Role.TECHNICIAN) {
            effectiveUserId = user.getUserId();
        }
        List<WorkloadRow> raw = statMapper.selectWorkload(range.startTime(), range.endExclusive(),
                query.deptId(), query.categoryId(), effectiveUserId);
        List<WorkloadRowVO> rows = raw.stream().map(row -> new WorkloadRowVO(
                row.getUserId(),
                row.getUserName() == null ? "用户#" + row.getUserId() : row.getUserName(),
                nvl(row.getAcceptedCount()),
                nvl(row.getCompletedCount()),
                nvl(row.getClosedCount()),
                nvl(row.getRejectCount()),
                nvl(row.getWorkHours()).setScale(1, RoundingMode.HALF_UP))).toList();
        return new WorkloadReportVO(rows);
    }

    public PartsReportVO parts(StatQuery query) {
        Range range = resolve(query);
        List<PartConsumptionRow> raw = statMapper.selectPartConsumption(range.startTime(), range.endExclusive(),
                query.deptId(), query.categoryId());
        long totalQuantity = 0L;
        BigDecimal totalAmount = BigDecimal.ZERO;
        List<PartsRowVO> rows = new ArrayList<>();
        for (PartConsumptionRow row : raw) {
            int quantity = nvl(row.getQuantity());
            BigDecimal amount = nvl(row.getAmount()).setScale(2, RoundingMode.HALF_UP);
            totalQuantity += quantity;
            totalAmount = totalAmount.add(amount);
            rows.add(new PartsRowVO(row.getPartId(), row.getPartNo(), row.getPartName(), row.getSpec(),
                    row.getUnit(), quantity, amount));
        }
        int shortageOrderCount = statMapper.countShortageClosed(range.startTime(), range.endExclusive(),
                query.deptId(), query.categoryId());
        return new PartsReportVO(rows, new PartsReportVO.Summary(totalQuantity,
                totalAmount.setScale(2, RoundingMode.HALF_UP), shortageOrderCount));
    }

    public OverviewVO overview(StatQuery query) {
        Range range = resolve(query);
        FaultReportVO fault = fault(query);
        PartsReportVO parts = parts(query);
        BigDecimal totalWorkHours = nvl(statMapper.sumWorkHours(range.startTime(), range.endExclusive(),
                query.deptId(), query.categoryId())).setScale(1, RoundingMode.HALF_UP);
        FaultSummaryVO summary = fault.summary();
        return new OverviewVO(range.start(), range.end(), summary.equipmentCount(), summary.faultCount(),
                summary.faultRate(), summary.totalDowntimeMinutes(), summary.mtbfHours(), summary.mttrHours(),
                summary.responseHours(), totalWorkHours, parts.summary().totalAmount(),
                parts.summary().shortageOrderCount(), summary.urgentOrderCount(), summary.timelyOrderCount(),
                summary.timelyRate());
    }

    // ------------------------------------------------------------------

    private FaultRowVO toRow(Long id, String name, String code, Agg agg, Range range) {
        StatCalculator.FaultMetrics m = StatCalculator.compute(agg.faultCount, agg.equipmentCount,
                agg.downtimeMinutes, agg.repairSeconds, agg.responseSeconds, range.periodHours());
        return new FaultRowVO(id, name, code, agg.equipmentCount, (int) agg.faultCount, m.faultRate(),
                m.downtimeMinutes(), m.mtbfHours(), m.mttrHours(), m.responseHours());
    }

    private FaultSummaryVO toSummary(Agg agg, Range range, long urgentCount, long timelyCount) {
        StatCalculator.FaultMetrics m = StatCalculator.compute(agg.faultCount, agg.equipmentCount,
                agg.downtimeMinutes, agg.repairSeconds, agg.responseSeconds, range.periodHours());
        return new FaultSummaryVO((int) agg.faultCount, agg.equipmentCount, m.faultRate(),
                m.downtimeMinutes(), m.mtbfHours(), m.mttrHours(), m.responseHours(), urgentCount, timelyCount,
                StatCalculator.computeTimelyRate(timelyCount, urgentCount));
    }

    private Range resolve(StatQuery query) {
        LocalDate end = query.endDate() != null ? query.endDate() : LocalDate.now();
        LocalDate start = query.startDate() != null ? query.startDate() : end.minusDays(DEFAULT_RANGE_DAYS - 1);
        if (start.isAfter(end)) {
            throw BizException.badRequest("开始日期不能晚于结束日期");
        }
        return new Range(start, end, start.atStartOfDay(), end.plusDays(1).atStartOfDay(),
                StatCalculator.periodHours(start, end));
    }

    private Dimension parseDimension(String raw) {
        if (raw == null || raw.isBlank()) {
            return Dimension.EQUIPMENT;
        }
        try {
            return Dimension.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("不支持的统计维度");
        }
    }

    private static int nvl(Integer value) {
        return value == null ? 0 : value;
    }

    private static long nvl(Long value) {
        return value == null ? 0L : value;
    }

    private static BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private enum Dimension {
        EQUIPMENT, CATEGORY, DEPT
    }

    private static final class Group {
        private final Long id;
        private final String name;
        private final String code;
        private final Agg agg = new Agg();

        private Group(Long id, String name, String code) {
            this.id = id;
            this.name = name;
            this.code = code;
        }
    }

    private static final class Agg {
        private int equipmentCount;
        private long faultCount;
        private long downtimeMinutes;
        private long repairSeconds;
        private long responseSeconds;

        private void add(int equipments, FaultAggRow row) {
            this.equipmentCount += equipments;
            if (row == null) {
                return;
            }
            this.faultCount += row.getFaultCount() == null ? 0 : row.getFaultCount();
            this.downtimeMinutes += row.getDowntimeMinutes() == null ? 0 : row.getDowntimeMinutes();
            this.repairSeconds += row.getRepairSeconds() == null ? 0 : row.getRepairSeconds();
            this.responseSeconds += row.getResponseSeconds() == null ? 0 : row.getResponseSeconds();
        }
    }

    private record Range(LocalDate start, LocalDate end, LocalDateTime startTime,
                         LocalDateTime endExclusive, BigDecimal periodHours) {
    }
}
