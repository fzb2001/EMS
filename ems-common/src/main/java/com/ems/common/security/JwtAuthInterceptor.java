package com.ems.common.security;

import com.ems.common.web.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Objects;

/**
 * 会话鉴权拦截器：
 * 1) 校验 Authorization: Bearer &lt;token&gt; 的签名与过期时间，取出 sub(userId)、sid(sessionId)；
 * 2) 以 sid 查询 Redis 会话，会话不存在/已撤销/过期/enabled=false 一律 401；
 * 3) 以会话中的最新 role/deptId 构造 UserContext（不再信任 JWT 中的权限载荷）；
 * 4) 叠加 MySQL 用户状态校验作为双保险；
 * 5) Redis 不可用时失败关闭（异常直接返回 401，不降级为只验 JWT）；
 * 请求结束（含异常）清理 ThreadLocal。
 */
@Component
public class JwtAuthInterceptor implements HandlerInterceptor {

    public static final String HEADER_AUTHORIZATION = "Authorization";
    public static final String BEARER_PREFIX = "Bearer ";
    public static final String MSG_UNAUTHORIZED = "未登录或登录已过期";
    public static final String MSG_SESSION_INVALID = "会话已失效，请重新登录";
    public static final String MSG_DISABLED = "账号已停用";

    private final JwtUtils jwtUtils;
    private final SessionService sessionService;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<UserStatusChecker> statusCheckers;
    private final Clock clock;

    public JwtAuthInterceptor(JwtUtils jwtUtils, SessionService sessionService, ObjectMapper objectMapper,
                              ObjectProvider<UserStatusChecker> statusCheckers, Clock clock) {
        this.jwtUtils = jwtUtils;
        this.sessionService = sessionService;
        this.objectMapper = objectMapper;
        this.statusCheckers = statusCheckers;
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String header = request.getHeader(HEADER_AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            return reject(response, MSG_UNAUTHORIZED);
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            return reject(response, MSG_UNAUTHORIZED);
        }

        // 1) JWT 签名与过期校验
        TokenPayload payload;
        try {
            payload = jwtUtils.parse(token);
        } catch (JwtException | IllegalArgumentException ex) {
            return reject(response, MSG_UNAUTHORIZED);
        }

        // 2) Redis 会话校验（Redis 异常不吞，失败关闭）
        SessionInfo session;
        try {
            session = sessionService.getSession(payload.sessionId());
        } catch (RuntimeException ex) {
            return reject(response, MSG_UNAUTHORIZED);
        }
        if (session == null || session.isExpired(clock.millis()) || !session.enabled()
                || !Objects.equals(session.userId(), payload.userId())) {
            return reject(response, MSG_SESSION_INVALID);
        }

        // 3) MySQL 用户状态双保险
        boolean enabled = statusCheckers.orderedStream()
                .allMatch(checker -> checker.isEnabled(session.userId()));
        if (!enabled) {
            return reject(response, MSG_DISABLED);
        }

        // 4) 以会话中的最新权限构造上下文
        UserContext.set(new UserContext(session.userId(), session.role(), session.deptId(), session.sessionId()));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                Exception ex) {
        UserContext.clear();
    }

    private boolean reject(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), Result.error(HttpStatus.UNAUTHORIZED.value(), message));
        return false;
    }
}
