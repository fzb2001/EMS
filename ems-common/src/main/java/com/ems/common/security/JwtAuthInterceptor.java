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

/**
 * JWT 认证拦截器：解析 Authorization: Bearer &lt;token&gt;，校验用户状态并写入 UserContext；
 * 请求结束（含异常）清理 ThreadLocal。失败返回 HTTP 401 与统一响应体。
 */
@Component
public class JwtAuthInterceptor implements HandlerInterceptor {

    public static final String HEADER_AUTHORIZATION = "Authorization";
    public static final String BEARER_PREFIX = "Bearer ";
    public static final String MSG_UNAUTHORIZED = "未登录或登录已过期";
    public static final String MSG_DISABLED = "账号已停用";

    private final JwtUtils jwtUtils;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<UserStatusChecker> statusCheckers;

    public JwtAuthInterceptor(JwtUtils jwtUtils, ObjectMapper objectMapper,
                              ObjectProvider<UserStatusChecker> statusCheckers) {
        this.jwtUtils = jwtUtils;
        this.objectMapper = objectMapper;
        this.statusCheckers = statusCheckers;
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

        UserContext context;
        try {
            context = jwtUtils.parse(token);
        } catch (JwtException | IllegalArgumentException ex) {
            return reject(response, MSG_UNAUTHORIZED);
        }

        boolean enabled = statusCheckers.orderedStream()
                .allMatch(checker -> checker.isEnabled(context.getUserId()));
        if (!enabled) {
            return reject(response, MSG_DISABLED);
        }

        UserContext.set(context);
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
