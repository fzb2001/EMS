package com.ems.support;

import com.ems.common.enums.Role;
import com.ems.common.security.JwtUtils;
import com.ems.common.security.SessionService;
import com.ems.common.security.UserContext;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysDepartmentMapper;
import com.ems.system.mapper.SysUserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * M1 接口集成测试基类：真实 MySQL（测试方法事务回滚）+ MockMvc + 真实 JWT。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
public abstract class IntegrationTestSupport {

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
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    /** 直接落一条设备行，用于位置/分类/车间删除引用保护测试，不依赖设备接口 */
    protected long insertEquipmentRow(String code, long categoryId, long locationId, long deptId) {
        jdbcTemplate.update("INSERT INTO eq_equipment (code, name, category_id, location_id, dept_id, status) "
                        + "VALUES (?, ?, ?, ?, ?, 'RUNNING')",
                code, "设备-" + code, categoryId, locationId, deptId);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    protected long insertCategoryRow(String name, String code) {
        jdbcTemplate.update("INSERT INTO eq_category (parent_id, name, code, sort_order) VALUES (0, ?, ?, 0)", name, code);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    protected long insertLocationRow(long parentId, int level, String name, String code) {
        jdbcTemplate.update("INSERT INTO eq_location (parent_id, level, name, code, sort_order) VALUES (?, ?, ?, ?, 0)",
                parentId, level, name, code);
        Long id = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return id == null ? 0L : id;
    }

    protected String unique(String prefix) {
        return prefix + "_" + System.nanoTime() % 1000000 + "_" + SEQ.getAndIncrement();
    }

    protected SysDepartment insertDept(String name, String code) {
        SysDepartment dept = new SysDepartment();
        dept.setName(name);
        dept.setCode(code);
        dept.setSortOrder(0);
        dept.setStatus(1);
        dept.setDeleted(0);
        departmentMapper.insert(dept);
        return dept;
    }

    protected SysDepartment insertDeptWithId(Long id, String name, String code) {
        SysDepartment dept = new SysDepartment();
        dept.setId(id);
        dept.setName(name);
        dept.setCode(code);
        dept.setSortOrder(0);
        dept.setStatus(1);
        dept.setDeleted(0);
        departmentMapper.insert(dept);
        return dept;
    }

    protected SysUser insertUser(String username, String rawPassword, Role role, Long deptId,
                                 boolean supervisor, int status) {
        // 兼容旧测试签名：OPERATOR + supervisor=true 映射为独立角色 PRODUCTION_SUPERVISOR
        Role effectiveRole = (supervisor && role == Role.OPERATOR) ? Role.PRODUCTION_SUPERVISOR : role;
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRealName("测试" + username);
        user.setRole(effectiveRole.name());
        user.setDeptId(deptId);
        user.setStatus(status);
        user.setDeleted(0);
        userMapper.insert(user);
        return user;
    }

    protected String tokenFor(SysUser user) {
        String sessionId = sessionService.createSession(user.getId(), Role.valueOf(user.getRole()), user.getDeptId());
        return jwtUtils.createToken(user.getId(), sessionId);
    }

    protected String bearer(SysUser user) {
        return "Bearer " + tokenFor(user);
    }

    protected String bearer(Role role, Long deptId, boolean supervisor) {
        Role effectiveRole = (supervisor && role == Role.OPERATOR) ? Role.PRODUCTION_SUPERVISOR : role;
        String sessionId = sessionService.createSession(9000L, effectiveRole, deptId);
        return "Bearer " + jwtUtils.createToken(9000L, sessionId);
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
