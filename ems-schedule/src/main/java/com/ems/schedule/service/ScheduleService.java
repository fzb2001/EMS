package com.ems.schedule.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.enums.Role;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.schedule.dto.ScheduleCopyRequest;
import com.ems.schedule.dto.ScheduleCreateRequest;
import com.ems.schedule.entity.SchDuty;
import com.ems.schedule.mapper.SchDutyMapper;
import com.ems.schedule.vo.ScheduleCopyVO;
import com.ems.schedule.vo.ScheduleVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T21 值班排班：区间/今日查询、批量新增、删除（过去日期只读）、按周复制。
 */
@Service
public class ScheduleService {

    private final SchDutyMapper dutyMapper;
    private final SysUserMapper userMapper;

    public ScheduleService(SchDutyMapper dutyMapper, SysUserMapper userMapper) {
        this.dutyMapper = dutyMapper;
        this.userMapper = userMapper;
    }

    public List<ScheduleVO> list(LocalDate startDate, LocalDate endDate) {
        LocalDate today = LocalDate.now();
        LocalDate start = startDate == null ? today.with(DayOfWeek.MONDAY) : startDate;
        LocalDate end = endDate == null ? start.plusDays(6) : endDate;
        if (start.isAfter(end)) {
            throw BizException.badRequest("开始日期不能晚于结束日期");
        }
        return queryRange(start, end);
    }

    public List<ScheduleVO> today() {
        LocalDate today = LocalDate.now();
        return queryRange(today, today);
    }

    /** 指定日期启用状态的维修技术员 ID（自动派工候选集，升序） */
    public List<Long> enabledTechnicianIdsOn(LocalDate date) {
        return dutyMapper.selectEnabledTechnicianIds(date);
    }

    @Transactional
    public List<ScheduleVO> create(ScheduleCreateRequest request, UserContext user) {
        LocalDate today = LocalDate.now();
        LocalDate dutyDate = request.dutyDate();
        if (dutyDate.isBefore(today)) {
            throw BizException.badRequest("过去日期不可排班");
        }
        List<Long> ids = request.technicianIds();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw BizException.badRequest("同一技术员同一天不可重复排班");
        }
        Map<Long, SysUser> users = loadUsers(ids);
        List<String> invalid = new ArrayList<>();
        for (Long id : ids) {
            SysUser candidate = users.get(id);
            if (candidate == null || !Role.TECHNICIAN.name().equals(candidate.getRole())
                    || !Integer.valueOf(1).equals(candidate.getStatus())) {
                invalid.add(candidate == null ? "ID#" + id : candidate.getRealName());
            }
        }
        if (!invalid.isEmpty()) {
            throw BizException.badRequest("仅可安排启用状态的维修技术员：" + String.join("、", invalid));
        }

        List<SchDuty> existing = selectRange(dutyDate, dutyDate);
        Set<Long> existingTechIds = existing.stream().map(SchDuty::getTechnicianId).collect(Collectors.toSet());
        List<String> duplicates = ids.stream()
                .filter(existingTechIds::contains)
                .map(id -> users.get(id).getRealName())
                .toList();
        if (!duplicates.isEmpty()) {
            throw BizException.badRequest("以下技术员当日已排班：" + String.join("、", duplicates));
        }

        LocalDateTime now = LocalDateTime.now();
        for (Long id : ids) {
            SchDuty duty = new SchDuty();
            duty.setDutyDate(dutyDate);
            duty.setTechnicianId(id);
            duty.setRemark(StringUtils.hasText(request.remark()) ? request.remark().trim() : null);
            duty.setCreatedBy(user.getUserId());
            duty.setCreatedAt(now);
            try {
                dutyMapper.insert(duty);
            } catch (DuplicateKeyException ex) {
                throw BizException.badRequest("技术员当日已排班，请刷新后重试");
            }
        }
        return queryRange(dutyDate, dutyDate);
    }

    @Transactional
    public void delete(Long id) {
        SchDuty duty = dutyMapper.selectById(id);
        if (duty == null) {
            throw BizException.notFound("排班记录不存在");
        }
        if (duty.getDutyDate().isBefore(LocalDate.now())) {
            throw BizException.badRequest("过去日期排班只读，不可删除");
        }
        dutyMapper.deleteById(id);
    }

    @Transactional
    public ScheduleCopyVO copy(ScheduleCopyRequest request, UserContext user) {
        LocalDate from = request.fromWeekStart();
        LocalDate to = request.toWeekStart();
        if (from.getDayOfWeek() != DayOfWeek.MONDAY || to.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw BizException.badRequest("周起始日期必须为周一");
        }
        LocalDate today = LocalDate.now();
        LocalDate thisMonday = today.with(DayOfWeek.MONDAY);
        if (to.isBefore(thisMonday)) {
            throw BizException.badRequest("目标周已过去，不可复制");
        }
        if (from.equals(to)) {
            return new ScheduleCopyVO(0, 0);
        }
        List<SchDuty> source = selectRange(from, from.plusDays(6));
        if (source.isEmpty()) {
            return new ScheduleCopyVO(0, 0);
        }
        List<SchDuty> targetExisting = selectRange(to, to.plusDays(6));
        Set<String> existingKeys = targetExisting.stream()
                .map(d -> d.getDutyDate() + "|" + d.getTechnicianId())
                .collect(Collectors.toSet());

        int inserted = 0;
        int skipped = 0;
        LocalDateTime now = LocalDateTime.now();
        for (SchDuty src : source) {
            long offset = ChronoUnit.DAYS.between(from, src.getDutyDate());
            LocalDate targetDate = to.plusDays(offset);
            if (targetDate.isBefore(today)) {
                skipped++;
                continue;
            }
            String key = targetDate + "|" + src.getTechnicianId();
            if (!existingKeys.add(key)) {
                skipped++;
                continue;
            }
            SchDuty copy = new SchDuty();
            copy.setDutyDate(targetDate);
            copy.setTechnicianId(src.getTechnicianId());
            copy.setRemark(src.getRemark());
            copy.setCreatedBy(user.getUserId());
            copy.setCreatedAt(now);
            try {
                dutyMapper.insert(copy);
                inserted++;
            } catch (DuplicateKeyException ex) {
                skipped++;
            }
        }
        return new ScheduleCopyVO(inserted, skipped);
    }

    private List<SchDuty> selectRange(LocalDate start, LocalDate end) {
        return dutyMapper.selectList(new LambdaQueryWrapper<SchDuty>()
                .between(SchDuty::getDutyDate, start, end)
                .orderByAsc(SchDuty::getDutyDate)
                .orderByAsc(SchDuty::getTechnicianId));
    }

    private List<ScheduleVO> queryRange(LocalDate start, LocalDate end) {
        List<SchDuty> duties = selectRange(start, end);
        if (duties.isEmpty()) {
            return List.of();
        }
        Map<Long, SysUser> users = loadUsers(duties.stream().map(SchDuty::getTechnicianId).toList());
        return duties.stream().map(d -> {
            SysUser tech = users.get(d.getTechnicianId());
            return new ScheduleVO(d.getId(), d.getDutyDate(), d.getTechnicianId(),
                    tech == null ? null : tech.getRealName(), d.getRemark(), d.getCreatedAt());
        }).toList();
    }

    private Map<Long, SysUser> loadUsers(List<Long> ids) {
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(ids));
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysUser> result = new LinkedHashMap<>();
        for (SysUser user : userMapper.selectBatchIds(distinct)) {
            result.put(user.getId(), user);
        }
        return result;
    }
}
