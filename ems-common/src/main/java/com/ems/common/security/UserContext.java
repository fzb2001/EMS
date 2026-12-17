package com.ems.common.security;

import com.ems.common.enums.Role;

import java.util.Objects;

/**
 * 当前登录用户上下文：JWT 解析后写入 ThreadLocal，请求结束清理。
 * 字段与 JWT 载荷一一对应：userId(sub)、role、deptId、isSupervisor。
 */
public final class UserContext {

    private static final ThreadLocal<UserContext> HOLDER = new ThreadLocal<>();

    private final Long userId;
    private final Role role;
    private final Long deptId;
    private final boolean supervisor;

    public UserContext(Long userId, Role role, Long deptId, boolean supervisor) {
        this.userId = userId;
        this.role = role;
        this.deptId = deptId;
        this.supervisor = supervisor;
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

    public boolean isSupervisor() {
        return supervisor;
    }

    /** 是否同时具备生产主管身份（OPERATOR + isSupervisor）。 */
    public boolean isProductionSupervisor() {
        return role == Role.OPERATOR && supervisor;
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
        return supervisor == that.supervisor
                && Objects.equals(userId, that.userId)
                && role == that.role
                && Objects.equals(deptId, that.deptId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, role, deptId, supervisor);
    }

    @Override
    public String toString() {
        return "UserContext{userId=" + userId + ", role=" + role + ", deptId=" + deptId
                + ", supervisor=" + supervisor + '}';
    }
}
