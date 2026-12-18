package com.ems.common.security;

import com.ems.common.enums.Role;

import java.util.Objects;

/**
 * 当前登录用户上下文：鉴权拦截器校验 JWT + Redis 会话后，用会话中的最新权限写入 ThreadLocal，请求结束清理。
 * 权限字段（role/deptId）来自 Redis 会话快照，不再作为 JWT 可信载荷；sessionId 用于退出时撤销当前会话。
 */
public final class UserContext {

    private static final ThreadLocal<UserContext> HOLDER = new ThreadLocal<>();

    private final Long userId;
    private final Role role;
    private final Long deptId;
    private final String sessionId;

    public UserContext(Long userId, Role role, Long deptId) {
        this(userId, role, deptId, null);
    }

    public UserContext(Long userId, Role role, Long deptId, String sessionId) {
        this.userId = userId;
        this.role = role;
        this.deptId = deptId;
        this.sessionId = sessionId;
    }

    public Long getUserId() {
        return userId;
    }

    public Role getRole() {
        return role;
    }

    public Long getDeptId() {
        return deptId;
    }

    public String getSessionId() {
        return sessionId;
    }

    /** 是否为生产主管（独立角色）。 */
    public boolean isProductionSupervisor() {
        return role == Role.PRODUCTION_SUPERVISOR;
    }

    public static void set(UserContext context) {
        HOLDER.set(context);
    }

    public static UserContext get() {
        return HOLDER.get();
    }

    public static boolean isPresent() {
        return HOLDER.get() != null;
    }

    public static void clear() {
        HOLDER.remove();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UserContext that)) {
            return false;
        }
        return Objects.equals(userId, that.userId)
                && role == that.role
                && Objects.equals(deptId, that.deptId)
                && Objects.equals(sessionId, that.sessionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, role, deptId, sessionId);
    }

    @Override
    public String toString() {
        return "UserContext{userId=" + userId + ", role=" + role + ", deptId=" + deptId
                + ", sessionId=" + sessionId + '}';
    }
}
