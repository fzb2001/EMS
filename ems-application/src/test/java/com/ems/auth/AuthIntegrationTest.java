package com.ems.auth;

import com.ems.common.enums.Role;
import com.ems.support.IntegrationTestSupport;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T07 登录 / me / 改密 / 停用账号拦截 行为测试（HTTP 出口 seam）。
 */
class AuthIntegrationTest extends IntegrationTestSupport {

    @Test
    void login_success_returnsTokenAndUserInfo_withoutPasswordHash() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept.getId(), false, 1);

        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op01", "password", "123456"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.user.id").value(op.getId()))
                .andExpect(jsonPath("$.data.user.username").value("op01"))
                .andExpect(jsonPath("$.data.user.role").value("OPERATOR"))
                .andExpect(jsonPath("$.data.user.roleLabel").value("生产人员"))
                .andExpect(jsonPath("$.data.user.deptId").value(dept.getId()))
                .andExpect(jsonPath("$.data.user.deptName").value("一车间"))
                .andExpect(jsonPath("$.data.user.isSupervisor").value(false))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(body).doesNotContain("passwordHash").doesNotContain("password");
    }

    @Test
    void login_returnsSupervisorFlag_andNullDeptForAdmin() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        insertUser("sup01", "123456", Role.OPERATOR, dept.getId(), true, 1);
        insertUser("admin", "123456", Role.ADMIN, null, false, 1);

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "sup01", "password", "123456"))))
                .andExpect(jsonPath("$.data.user.isSupervisor").value(true))
                .andExpect(jsonPath("$.data.user.role").value("OPERATOR"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "admin", "password", "123456"))))
                .andExpect(jsonPath("$.data.user.isSupervisor").value(false))
                .andExpect(jsonPath("$.data.user.deptId").doesNotExist())
                .andExpect(jsonPath("$.data.user.roleLabel").value("系统管理员"));
    }

    @Test
    void login_wrongPassword_andUnknownUser_returnSameMessage() throws Exception {
        insertUser("op01", "123456", Role.OPERATOR, null, false, 1);

        String wrongPassword = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op01", "password", "000000"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        String unknownUser = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "ghost_user", "password", "123456"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(objectMapper.readTree(wrongPassword).get("message").asText()).isEqualTo("用户名或密码错误");
        assertThat(objectMapper.readTree(unknownUser).get("message").asText()).isEqualTo("用户名或密码错误");
    }

    @Test
    void login_disabledAccount_isRejectedWithAccountDisabled() throws Exception {
        insertUser("op_disabled", "123456", Role.OPERATOR, null, false, 0);

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op_disabled", "password", "123456"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("账号已停用"));
    }

    @Test
    void me_returnsCurrentUser_fromToken() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        SysUser equip = insertUser("equip", "123456", Role.EQUIP_MANAGER, dept.getId(), false, 1);

        mockMvc.perform(get("/api/auth/me").header("Authorization", bearer(equip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value(equip.getId()))
                .andExpect(jsonPath("$.data.username").value("equip"))
                .andExpect(jsonPath("$.data.role").value("EQUIP_MANAGER"))
                .andExpect(jsonPath("$.data.deptName").value("一车间"));
    }

    @Test
    void me_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void tokenIsRejected_whenUserIsDisabledAfterIssuing() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept.getId(), false, 1);
        String token = bearer(op);

        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isOk());

        op.setStatus(0);
        userMapper.updateById(op);

        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("账号已停用"));
    }

    @Test
    void tokenIsRejected_whenUserDeletedAfterIssuing() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept.getId(), false, 1);
        String token = bearer(op);

        userMapper.deleteById(op.getId());

        mockMvc.perform(get("/api/auth/me").header("Authorization", token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void changePassword_wrongOldPassword_rejected() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(put("/api/auth/password").header("Authorization", bearer(op))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("oldPassword", "wrong-old", "newPassword", "654321"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("原密码不正确"));
    }

    @Test
    void changePassword_tooShortNewPassword_rejected() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(put("/api/auth/password").header("Authorization", bearer(op))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("oldPassword", "123456", "newPassword", "123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void changePassword_success_replacesHashAndOldPasswordNoLongerWorks() throws Exception {
        SysDepartment dept = insertDept("一车间", unique("D"));
        SysUser op = insertUser("op01", "123456", Role.OPERATOR, dept.getId(), false, 1);

        mockMvc.perform(put("/api/auth/password").header("Authorization", bearer(op))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("oldPassword", "123456", "newPassword", "newPass88"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        SysUser reloaded = userMapper.selectById(op.getId());
        assertThat(reloaded.getPasswordHash()).startsWith("$2").isNotEqualTo("newPass88");

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op01", "password", "123456"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "op01", "password", "newPass88"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty());
    }
}
