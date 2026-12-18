package com.ems.support;

import com.ems.common.enums.Role;
import com.ems.common.security.JwtUtils;
import com.ems.common.security.SessionService;
import com.ems.common.security.UserContext;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.equipment.mapper.EqCategoryMapper;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.mapper.EqLocationMapper;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysDepartmentMapper;
import com.ems.system.mapper.SysUserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 需要真实提交（验证 afterCommit 通知、并发事务）的集成测试基类：
 * 不使用测试级事务，测试数据真实落库，@AfterEach 按登记的 ID 精确清理。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class CommitTestSupport {

    private static final AtomicInteger SEQ = new AtomicInteger(1);

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JwtUtils jwtUtils;

    @Autowired
    protected SessionService sessionService;

    @Autowired
    protected SysUserMapper userMapper;

    @Autowired
    protected SysDepartmentMapper departmentMapper;

    @Autowired
    protected EqCategoryMapper categoryMapper;

    @Autowired
    protected EqLocationMapper locationMapper;

    @Autowired
    protected EqEquipmentMapper equipmentMapper;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    protected final List<Long> equipmentIds = new ArrayList<>();
    protected final List<Long> userIds = new ArrayList<>();
    protected final List<Long> deptIds = new ArrayList<>();
    protected final List<Long> categoryIds = new ArrayList<>();
    protected final List<Long> locationIds = new ArrayList<>();
    protected final List<Long> partIds = new ArrayList<>();

    protected String unique(String prefix) {
        return prefix + "_" + System.nanoTime() % 1000000 + "_" + SEQ.getAndIncrement();
    }

    protected SysDepartment createDept(String name) {
        SysDepartment dept = new SysDepartment();
        dept.setName(name);
        dept.setCode(unique("D"));
        dept.setSortOrder(0);
        dept.setStatus(1);
        dept.setDeleted(0);
        departmentMapper.insert(dept);
        deptIds.add(dept.getId());
        return dept;
    }

    protected SysUser createUser(String username, Role role, Long deptId, boolean supervisor) {
        // 兼容旧测试签名：OPERATOR + supervisor=true 映射为独立角色 PRODUCTION_SUPERVISOR
        Role effectiveRole = (supervisor && role == Role.OPERATOR) ? Role.PRODUCTION_SUPERVISOR : role;
        SysUser user = new SysUser();
        user.setUsername(unique(username));
        user.setPasswordHash(passwordEncoder.encode("123456"));
        user.setRealName("提交测试" + username);
        user.setRole(effectiveRole.name());
        user.setDeptId(deptId);
        user.setStatus(1);
        user.setDeleted(0);
        userMapper.insert(user);
        userIds.add(user.getId());
        return user;
    }

    protected EqCategory createCategory(String name, String code) {
        EqCategory category = new EqCategory();
        category.setParentId(0L);
        category.setName(name);
        category.setCode(code);
        category.setSortOrder(0);
        categoryMapper.insert(category);
        categoryIds.add(category.getId());
        return category;
    }

    protected EqLocation createLocation(long parentId, int level, String name) {
        EqLocation location = new EqLocation();
        location.setParentId(parentId);
        location.setLevel(level);
        location.setName(name);
        location.setCode(unique("L"));
        location.setSortOrder(0);
        locationMapper.insert(location);
        locationIds.add(location.getId());
        return location;
    }

    protected EqEquipment createEquipment(String name, long categoryId, long locationId, long deptId) {
        EqEquipment equipment = new EqEquipment();
        equipment.setCode(unique("EQ-T"));
        equipment.setName(name);
        equipment.setCategoryId(categoryId);
        equipment.setLocationId(locationId);
        equipment.setDeptId(deptId);
        equipment.setStatus("RUNNING");
        equipment.setManualMaintenance(0);
        equipment.setDeleted(0);
        equipmentMapper.insert(equipment);
        equipmentIds.add(equipment.getId());
        return equipment;
    }

    protected long createPart(String name, String price, int stockQty) {
        jdbcTemplate.update("INSERT INTO sp_part (part_no, name, spec, unit, price, stock_qty, safety_stock, deleted, "
                        + "created_at) VALUES (?, ?, '测试规格', '个', ?, ?, 0, 0, NOW())",
                unique("PJ-T"), name, new java.math.BigDecimal(price), stockQty);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        long partId = id == null ? 0L : id;
        partIds.add(partId);
        return partId;
    }

    /** 直接落一条报修单（M4 定时任务测试用），返回 requestId */
    protected long insertRequestRow(long equipmentId, long deptId, long reporterId, boolean downtime,
                                    java.time.LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO rp_request (request_no, equipment_id, dept_id, reporter_id, fault_desc, "
                        + "priority, is_downtime, downtime_start, status, created_at) "
                        + "VALUES (?, ?, ?, ?, '测试报修', 'NORMAL', ?, ?, 'SUBMITTED', ?)",
                unique("BX-T"), equipmentId, deptId, reporterId, downtime ? 1 : 0,
                downtime ? createdAt : null, createdAt);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    /** 直接落一条工单（M4 定时任务测试用），返回 workOrderId */
    protected long insertWorkOrderRow(long requestId, long equipmentId, long deptId, Long assigneeId, String status,
                                      java.time.LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO rp_work_order (order_no, order_type, request_id, equipment_id, dept_id, "
                        + "assignee_id, status, priority, assigned_at, version, created_at) "
                        + "VALUES (?, 'FAULT', ?, ?, ?, ?, ?, 'NORMAL', ?, 0, ?)",
                unique("GD-T"), requestId, equipmentId, deptId, assigneeId, status,
                assigneeId == null ? null : createdAt, createdAt);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    /** 直接落一条补充报修单，返回 supplementId */
    protected long insertSupplementRow(long requestId, long workOrderId, long equipmentId, long deptId,
                                       long applicantId, String status, java.time.LocalDateTime createdAt,
                                       java.time.LocalDateTime notifiedProxyAt) {
        jdbcTemplate.update("INSERT INTO rp_supplement (supplement_no, request_id, work_order_id, equipment_id, "
                        + "dept_id, applicant_id, supplement_desc, status, is_proxy, notified_proxy_at, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, '测试补充说明', ?, 0, ?, ?)",
                unique("BC-T"), requestId, workOrderId, equipmentId, deptId, applicantId, status,
                notifiedProxyAt, createdAt);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    protected void insertLockRow(long equipmentId, long workOrderId, long lockedBy) {
        jdbcTemplate.update("INSERT INTO rp_equipment_lock (equipment_id, work_order_id, locked_at, locked_by) "
                + "VALUES (?, ?, NOW(), ?)", equipmentId, workOrderId, lockedBy);
    }

    protected void insertWorkOrderLogRow(long workOrderId, String action, long operatorId,
                                         java.time.LocalDateTime createdAt) {
        jdbcTemplate.update("INSERT INTO rp_work_order_log (work_order_id, action, from_status, to_status, "
                + "operator_id, remark, created_at) VALUES (?, ?, NULL, NULL, ?, '测试日志', ?)",
                workOrderId, action, operatorId, createdAt);
    }

    protected String tokenFor(SysUser user) {
        String sessionId = sessionService.createSession(user.getId(), Role.valueOf(user.getRole()), user.getDeptId());
        return jwtUtils.createToken(user.getId(), sessionId);
    }

    protected String bearer(SysUser user) {
        return "Bearer " + tokenFor(user);
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    @AfterEach
    void cleanupCommittedData() {
        if (!equipmentIds.isEmpty()) {
            String in = placeholders(equipmentIds);
            Object[] args = equipmentIds.toArray();
            jdbcTemplate.update("DELETE FROM pm_generation_log WHERE plan_id IN "
                    + "(SELECT id FROM pm_plan WHERE equipment_id IN (" + in + "))", args);
            jdbcTemplate.update("DELETE FROM pm_plan WHERE equipment_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM rp_work_order_log WHERE work_order_id IN "
                    + "(SELECT id FROM rp_work_order WHERE equipment_id IN (" + in + "))", args);
            jdbcTemplate.update("DELETE FROM rp_equipment_lock WHERE equipment_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM rp_supplement WHERE equipment_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM rp_work_order WHERE equipment_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM rp_request WHERE equipment_id IN (" + in + ")", args);
        }
        if (!userIds.isEmpty()) {
            String in = placeholders(userIds);
            Object[] args = userIds.toArray();
            jdbcTemplate.update("DELETE FROM nt_message WHERE receiver_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM sch_duty WHERE technician_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM rp_work_order_log WHERE operator_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM sys_user WHERE id IN (" + in + ")", args);
        }
        if (!partIds.isEmpty()) {
            String in = placeholders(partIds);
            Object[] args = partIds.toArray();
            jdbcTemplate.update("DELETE FROM sp_stock_log WHERE part_id IN (" + in + ")", args);
            jdbcTemplate.update("DELETE FROM sp_usage WHERE part_id IN (" + in + ")", args);
        }
        deleteIn("sp_part", partIds);
        jdbcTemplate.update("DELETE FROM sch_dispatch_cursor WHERE duty_date = ?", LocalDate.now());
        deleteIn("eq_equipment", equipmentIds);
        deleteIn("eq_location", locationIds);
        deleteIn("eq_category", categoryIds);
        deleteIn("sys_department", deptIds);
    }

    private void deleteIn(String table, List<Long> ids) {
        if (ids.isEmpty()) {
            return;
        }
        jdbcTemplate.update("DELETE FROM " + table + " WHERE id IN (" + placeholders(ids) + ")", ids.toArray());
    }

    private String placeholders(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('?');
        }
        return sb.toString();
    }
}
