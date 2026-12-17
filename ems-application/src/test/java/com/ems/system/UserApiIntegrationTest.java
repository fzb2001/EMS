package com.ems.system;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.spi.UserActiveWorkOrderChecker;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T08 用户 CRUD / 启停 / 重置密码 / 删除保护 接口行为测试。
 */
@Import(UserApiIntegrationTest.TestConfig.class)
class UserApiIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private StubActiveOrderChecker activeOrderChecker;

    private SysDepartment dept;
    private SysUser admin;

    @BeforeEach
    void setUp() {
        activeOrderChecker.blockedUserIds.clear();
        dept = insertDept("一车间", unique("D"));
        admin = insertUser("admin", "123456", Role.ADMIN, null, false, 1);
    }

    private SysUser reloadByUsername(String username) {
        return userMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
    }

    private JsonNode createUser(Map<String, Object> payload) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/system/users")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
    }

    @Test
    void createUser_defaultsPasswordTo123456_hashesIt_andNeverReturnsPasswordFields() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/system/users")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "tech_new", "realName", "新维修", "phone", "13800000000",
                                "role", "TECHNICIAN", "deptId", dept.getId(), "isSupervisor", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value("tech_new"))
                .andExpect(jsonPath("$.data.role").value("TECHNICIAN"))
                .andExpect(jsonPath("$.data.roleLabel").value("维修技术人员"))
                .andExpect(jsonPath("$.data.deptName").value("一车间"))
                .andExpect(jsonPath("$.data.isSupervisor").value(false))
                .andExpect(jsonPath("$.data.status").value(1))
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).doesNotContain("passwordHash").doesNotContain("\"password\"");

        SysUser stored = reloadByUsername("tech_new");
        assertThat(stored.getPasswordHash()).startsWith("$2").isNotEqualTo("123456");
        assertThat(passwordEncoder.matches("123456", stored.getPasswordHash())).isTrue();
    }

    @Test
    void createUser_customPassword_isUsedForLogin() throws Exception {
        createUser(Map.of("username", "op_new", "realName", "新生产", "role", "OPERATOR",
                "deptId", dept.getId(), "isSupervisor", true, "password", "abc12345"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op_new", "password", "abc12345"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.isSupervisor").value(true));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op_new", "password", "123456"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createUser_roleAndDeptCombinationRules() throws Exception {
        // 技术员/生产人员必须有车间
        mockMvc.perform(post("/api/system/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "tech_nodept", "realName", "无车间", "role", "TECHNICIAN"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("生产人员与维修技术人员必须选择所属车间"));

        mockMvc.perform(post("/api/system/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op_baddept", "realName", "错车间", "role", "OPERATOR",
                                "deptId", 999999))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("所属车间不存在"));

        // 管理员/设备管理员允许车间为空
        createUser(Map.of("username", "admin2", "realName", "管理员2", "role", "ADMIN"));
        createUser(Map.of("username", "equip2", "realName", "设备管理员2", "role", "EQUIP_MANAGER"));

        // 仅 OPERATOR 可设置主管
        mockMvc.perform(post("/api/system/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "tech_sup", "realName", "错主管", "role", "TECHNICIAN",
                                "deptId", dept.getId(), "isSupervisor", true))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("仅生产人员可设置为主管"));

        createUser(Map.of("username", "op_sup2", "realName", "主管2", "role", "OPERATOR",
                "deptId", dept.getId(), "isSupervisor", true));
    }

    @Test
    void createUser_passwordLengthValidated_andDuplicateUsernameConflicts() throws Exception {
        mockMvc.perform(post("/api/system/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op_short", "realName", "短密码", "role", "OPERATOR",
                                "deptId", dept.getId(), "password", "123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("密码长度需为 6~32 位"));

        createUser(Map.of("username", "dup_user", "realName", "重复", "role", "ADMIN"));
        mockMvc.perform(post("/api/system/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "dup_user", "realName", "重复2", "role", "ADMIN"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.message").value("用户名已存在"));
    }

    @Test
    void listUsers_supportsPaginationAndFilters_withoutPasswordFields() throws Exception {
        insertUser("u_tech_a", "123456", Role.TECHNICIAN, dept.getId(), false, 1);
        insertUser("u_tech_b", "123456", Role.TECHNICIAN, dept.getId(), false, 0);
        insertUser("u_op_c", "123456", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(get("/api/system/users").header("Authorization", bearer(admin))
                        .param("pageNum", "1").param("pageSize", "2")
                        .param("role", "TECHNICIAN").param("deptId", String.valueOf(dept.getId())).param("status", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pageNum").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(2))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list.length()").value(1))
                .andExpect(jsonPath("$.data.list[0].username").value("u_tech_a"));

        MvcResult keywordResult = mockMvc.perform(get("/api/system/users").header("Authorization", bearer(admin))
                        .param("keyword", "u_op"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].username").value("u_op_c"))
                .andReturn();
        assertThat(keywordResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContain("passwordHash");

        mockMvc.perform(get("/api/system/users/" + admin.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("admin"));
    }

    @Test
    void updateUser_changesFields_andRejectsInvalidCombination() throws Exception {
        SysUser op = insertUser("u_op", "123456", Role.OPERATOR, dept.getId(), true, 1);

        mockMvc.perform(put("/api/system/users/" + op.getId()).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("realName", "改后姓名", "phone", "13900000000",
                                "role", "TECHNICIAN", "deptId", dept.getId(), "isSupervisor", true))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("仅生产人员可设置为主管"));

        mockMvc.perform(put("/api/system/users/" + op.getId()).header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("realName", "改后姓名", "phone", "13900000000",
                                "role", "TECHNICIAN", "deptId", dept.getId(), "isSupervisor", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.realName").value("改后姓名"))
                .andExpect(jsonPath("$.data.phone").value("13900000000"))
                .andExpect(jsonPath("$.data.role").value("TECHNICIAN"))
                .andExpect(jsonPath("$.data.isSupervisor").value(false));

        mockMvc.perform(put("/api/system/users/999999").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("realName", "不存在", "role", "ADMIN"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void statusToggle_disablesAndReEnablesLogin() throws Exception {
        SysUser op = insertUser("u_toggle", "123456", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(put("/api/system/users/" + op.getId() + "/status").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":0}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "u_toggle", "password", "123456"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("账号已停用"));

        mockMvc.perform(put("/api/system/users/" + op.getId() + "/status").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":2}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/system/users/" + op.getId() + "/status").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":1}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "u_toggle", "password", "123456"))))
                .andExpect(status().isOk());
    }

    @Test
    void resetPassword_restoresDefaultPassword() throws Exception {
        SysUser op = insertUser("u_reset", "oldPass1", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(put("/api/system/users/" + op.getId() + "/reset-password").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "u_reset", "password", "oldPass1"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "u_reset", "password", "123456"))))
                .andExpect(status().isOk());
    }

    @Test
    void deleteUser_softDeletes_andBlocksUsernameReuse() throws Exception {
        SysUser op = insertUser("u_del", "123456", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(delete("/api/system/users/" + op.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/system/users/" + op.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "u_del", "password", "123456"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));

        mockMvc.perform(post("/api/system/users").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "u_del", "realName", "重建", "role", "ADMIN"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("用户名已存在"));
    }

    @Test
    void deleteUser_rejected_whenUserHasActiveWorkOrder() throws Exception {
        SysUser op = insertUser("u_busy", "123456", Role.TECHNICIAN, dept.getId(), false, 1);
        activeOrderChecker.blockedUserIds.add(op.getId());

        mockMvc.perform(delete("/api/system/users/" + op.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("该用户存在未完成工单，无法删除"));
        mockMvc.perform(get("/api/system/users/" + op.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk());
    }

    @Test
    void userManagementEndpoints_requireAdminRole() throws Exception {
        SysUser op = insertUser("u_plain_op", "123456", Role.OPERATOR, dept.getId(), false, 1);
        SysUser equip = insertUser("u_plain_equip", "123456", Role.EQUIP_MANAGER, null, false, 1);

        mockMvc.perform(get("/api/system/users").header("Authorization", bearer(op)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mockMvc.perform(get("/api/system/users").header("Authorization", bearer(equip)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/system/users"))
                .andExpect(status().isUnauthorized());
    }

    static class StubActiveOrderChecker implements UserActiveWorkOrderChecker {

        final Set<Long> blockedUserIds = ConcurrentHashMap.newKeySet();

        @Override
        public boolean hasActiveWorkOrder(Long userId) {
            return blockedUserIds.contains(userId);
        }
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @org.springframework.context.annotation.Primary
        StubActiveOrderChecker stubActiveOrderChecker() {
            return new StubActiveOrderChecker();
        }
    }
}
