package com.ems.common.security;

/**
 * JWT 解析结果：仅含会话标识，权限信息一律从 Redis 会话获取。
 *
 * @param userId    用户 ID（sub）
 * @param sessionId 会话 ID（sid）
 */
public record TokenPayload(Long userId, String sessionId) {
}
