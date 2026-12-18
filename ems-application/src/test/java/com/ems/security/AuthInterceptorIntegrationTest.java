package com.ems.security;

import com.ems.common.enums.Role;
import com.ems.common.security.JwtUtils;
import com.ems.common.security.RequireRole;
import com.ems.common.security.SessionService;
import com.ems.common.security.UserContext;
import com.ems.common.security.UserStatusChecker;
import com.ems.common.web.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 鉴权链路集成测试（MockMvc + 拦截器 + AOP + 全局异常处理）：
 * 无 token 401、停用用户 401、角色不符 403、角色匹配放行、UserContext 请求结束清理。
 */
@SpringBootTest(properties = {
        "ems.jwt.secret=ems-test-secret-0123456789abcdef-0123456789abcdef",
        "ems.jwt.expire-hours=12"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AuthInterceptorIntegrationTest.ProbeTestConfig.class)
class AuthInterceptorIntegrationTest {

    private static final String SECRET = "ems-test-secret-0123456789abcdef-0123456789abcdef";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtils jwtUtils;

    @Autowired
    private SessionService sessionService;

    @MockBean
    private UserStatusChecker userStatusChecker;

    @BeforeEach
    void stubUserStatus() {
        // 模拟 T07 接入 sys_user 状态校验：userId=99 视为已停用
        when(userStatusChecker.isEnabled(anyLong())).thenAnswer(inv -> !Long.valueOf(99L).equals(inv.getArgument(0)));
    }

    private final ObjectMapper objectMapper = new ObjectMapper();

    private String token(Role role, Long deptId, boolean supervisor) {
        return token(1L, role, deptId, supervisor);
    }

    private String token(long userId, Role role, Long deptId, boolean supervisor) {
        Role effectiveRole = (supervisor && role == Role.OPERATOR) ? Role.PRODUCTION_SUPERVISOR : role;
        String sessionId = sessionService.createSession(userId, effectiveRole, deptId);
        return jwtUtils.createToken(userId, sessionId);
    }

    /** 签发一个不对应任何 Redis 会话的 token，用于验证会话失效场景。 */
    private String tokenWithoutSession(long userId) {
        return jwtUtils.createToken(userId, "no-such-session-" + userId);
    }

    @Test
    void missingToken_returns401() throws Exception {
        mockMvc.perform(get("/api/probe/protected"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("未登录或登录已过期"));
        assertThat(UserContext.get()).isNull();
    }

    @Test
    void malformedToken_returns401() throws Exception {
        mockMvc.perform(get("/api/probe/protected").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void authorizationHeaderWithoutBearerPrefix_returns401() throws Exception {
        String token = token(4L, Role.TECHNICIAN, 2L, false);
        mockMvc.perform(get("/api/probe/protected").header("Authorization", token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void expiredToken_returns401() throws Exception {
        Clock thirteenHoursAgo = Clock.fixed(Instant.now().minusSeconds(13 * 3600), ZoneOffset.UTC);
        String expired = new JwtUtils(SECRET, 12, thirteenHoursAgo)
                .createToken(4L, "sid-expired-" + System.nanoTime());

        mockMvc.perform(get("/api/probe/protected").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void validToken_exposesUserContextToController_andClearsAfterRequest() throws Exception {
        // 权限来自 Redis 会话而非 JWT：以生产主管角色建会话，验证上下文取自会话
        String token = token(4L, Role.PRODUCTION_SUPERVISOR, 2L, false);

        mockMvc.perform(get("/api/probe/protected").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.userId").value(4))
                .andExpect(jsonPath("$.data.role").value("PRODUCTION_SUPERVISOR"))
                .andExpect(jsonPath("$.data.deptId").value(2));

        assertThat(UserContext.get()).isNull();
    }

    @Test
    void sessionNotFound_returns401() throws Exception {
        mockMvc.perform(get("/api/probe/protected")
                        .header("Authorization", "Bearer " + tokenWithoutSession(41L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("会话已失效，请重新登录"));
    }

    @Test
    void revokedSession_returns401() throws Exception {
        String sessionId = sessionService.createSession(42L, Role.TECHNICIAN, 2L);
        String token = jwtUtils.createToken(42L, sessionId);
        sessionService.revokeAllUserSessions(42L);

        mockMvc.perform(get("/api/probe/protected").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("会话已失效，请重新登录"));
    }

    @Test
    void adminBypassesRequireRole_check() throws Exception {
        // ADMIN 在统一校验层拥有全部业务权限，无需接口注解列出 ADMIN
        mockMvc.perform(get("/api/probe/admin-only")
                        .header("Authorization", "Bearer " + token(Role.ADMIN, null, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void roleMismatch_returns403FromRequireRoleAspect() throws Exception {
        String technicianToken = token(Role.TECHNICIAN, 2L, false);

        mockMvc.perform(get("/api/probe/admin-only").header("Authorization", "Bearer " + technicianToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value("无权限访问该资源"));

        assertThat(UserContext.get()).isNull();
    }

    @Test
    void roleMatch_passesThroughRequireRole() throws Exception {
        mockMvc.perform(get("/api/probe/admin-only")
                        .header("Authorization", "Bearer " + token(Role.ADMIN, null, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void multipleAllowedRoles_anyMatchPasses() throws Exception {
        mockMvc.perform(get("/api/probe/manager-or-admin")
                        .header("Authorization", "Bearer " + token(Role.EQUIP_MANAGER, null, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void classLevelRequireRole_appliesToMethodsWithoutAnnotation() throws Exception {
        mockMvc.perform(get("/api/probe/class-admin/any")
                        .header("Authorization", "Bearer " + token(Role.OPERATOR, 1L, false)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    @Test
    void methodLevelRequireRole_overridesClassLevel() throws Exception {
        mockMvc.perform(get("/api/probe/class-admin/override")
                        .header("Authorization", "Bearer " + token(Role.OPERATOR, 1L, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void disabledUser_returns401EvenWithValidToken() throws Exception {
        String disabledUserToken = token(99L, Role.TECHNICIAN, 2L, false);

        mockMvc.perform(get("/api/probe/protected").header("Authorization", "Bearer " + disabledUserToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("账号已停用"));
    }

    @Test
    void enabledUser_passesUserStatusCheck() throws Exception {
        String enabledToken = token(4L, Role.TECHNICIAN, 2L, false);

        mockMvc.perform(get("/api/probe/protected").header("Authorization", "Bearer " + enabledToken))
                .andExpect(status().isOk());
    }

    @Test
    void unknownApiPath_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/not-exists"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    void unknownApiPath_withValidToken_returns404FromGlobalHandler() throws Exception {
        mockMvc.perform(get("/api/not-exists")
                        .header("Authorization", "Bearer " + token(Role.ADMIN, null, false)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("资源不存在"));
    }

    @Test
    void loginEndpoint_isNotBlockedByJwtInterceptor() throws Exception {
        // 不带 token 访问登录接口不应被拦截成 401，而是进入参数校验（真实登录成功链路由 AuthIntegrationTest 覆盖）
        mockMvc.perform(post("/api/auth/login").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @TestConfiguration
    static class ProbeTestConfig {

        @Bean
        ProbeController probeController() {
            return new ProbeController();
        }

        @Bean
        ClassLevelProbeController classLevelProbeController() {
            return new ClassLevelProbeController();
        }

    }

    @RestController
    @RequestMapping("/api/probe")
    static class ProbeController {

        @GetMapping("/protected")
        Result<Map<String, Object>> protectedEndpoint() {
            UserContext ctx = UserContext.get();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("userId", ctx.getUserId());
            result.put("role", ctx.getRole().name());
            result.put("deptId", ctx.getDeptId());
            return Result.success(result);
        }

        @RequireRole(Role.ADMIN)
        @GetMapping("/admin-only")
        Result<String> adminOnly() {
            return Result.success("ok");
        }

        @RequireRole({Role.ADMIN, Role.EQUIP_MANAGER})
        @GetMapping("/manager-or-admin")
        Result<String> managerOrAdmin() {
            return Result.success("ok");
        }
    }

    @RestController
    @RequestMapping("/api/probe/class-admin")
    @RequireRole(Role.ADMIN)
    static class ClassLevelProbeController {

        @GetMapping("/any")
        Result<String> any() {
            return Result.success("ok");
        }

        @RequireRole(Role.OPERATOR)
        @GetMapping("/override")
        Result<String> override() {
            return Result.success("ok");
        }
    }
}
