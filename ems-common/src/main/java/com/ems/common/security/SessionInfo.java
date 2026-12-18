package com.ems.common.security;

import com.ems.common.enums.Role;

/**
 * Redis 登录会话快照：鉴权时权限信息以此为准（不再信任 JWT 载荷）。
 *
 * @param sessionId 会话 ID（与 JWT 的 sid 一致）
 * @param userId    用户 ID
 * @param role      登录时/最近一次刷新后的角色
 * @param deptId    所属车间
 * @param enabled   会话内enabled 标记
 * @param createdAt 创建时间（epoch millis）
 * @param expiresAt 过期时间（epoch millis）
 */
public record SessionInfo(
        String sessionId,
        Long userId,
        Role role,
        Long deptId,
        boolean enabled,
        long createdAt,
        long expiresAt) {

    public boolean isExpired(long nowMillis) {
        return nowMillis >= expiresAt;
    }
}
