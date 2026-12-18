package com.ems.common.security;

import com.ems.common.enums.Role;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Redis 会话管理：维护 ems:session:{sid}（会话详情）与 ems:user:sessions:{userId}（用户会话集合）。
 * 支持同一用户多设备同时登录；管理员改权限/停用后撤销该用户全部会话，用户下次请求因会话失效被 401。
 * Redis 不可用时异常向外抛出，由鉴权拦截器失败关闭（不降级为只验 JWT）。
 */
@Service
public class SessionService {

    public static final String SESSION_KEY_PREFIX = "ems:session:";
    public static final String USER_SESSIONS_KEY_PREFIX = "ems:user:sessions:";

    private static final String FIELD_USER_ID = "userId";
    private static final String FIELD_ROLE = "role";
    private static final String FIELD_DEPT_ID = "deptId";
    private static final String FIELD_ENABLED = "enabled";
    private static final String FIELD_CREATED_AT = "createdAt";
    private static final String FIELD_EXPIRES_AT = "expiresAt";

    private final StringRedisTemplate redis;
    private final Clock clock;
    private final long ttlSeconds;

    public SessionService(StringRedisTemplate redis,
                          @org.springframework.beans.factory.annotation.Value("${ems.jwt.expire-hours:12}") long expireHours,
                          Clock sessionClock) {
        this.redis = redis;
        this.clock = sessionClock;
        this.ttlSeconds = Math.max(1, (long) (expireHours * 3600));
    }

    /** 创建新会话并返回 sessionId。 */
    public String createSession(Long userId, Role role, Long deptId) {
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        long now = clock.millis();
        long expiresAt = now + ttlSeconds * 1000L;
        String key = SESSION_KEY_PREFIX + sessionId;
        redis.opsForHash().put(key, FIELD_USER_ID, String.valueOf(userId));
        redis.opsForHash().put(key, FIELD_ROLE, role.name());
        redis.opsForHash().put(key, FIELD_DEPT_ID, deptId == null ? "" : String.valueOf(deptId));
        redis.opsForHash().put(key, FIELD_ENABLED, "1");
        redis.opsForHash().put(key, FIELD_CREATED_AT, String.valueOf(now));
        redis.opsForHash().put(key, FIELD_EXPIRES_AT, String.valueOf(expiresAt));
        redis.expire(key, ttlSeconds, TimeUnit.SECONDS);
        redis.opsForSet().add(USER_SESSIONS_KEY_PREFIX + userId, sessionId);
        return sessionId;
    }

    /** 读取会话；不存在返回 null。Redis 异常向外抛出以失败关闭。 */
    public SessionInfo getSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        var entries = redis.opsForHash().entries(SESSION_KEY_PREFIX + sessionId);
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        Object userIdRaw = entries.get(FIELD_USER_ID);
        Object roleRaw = entries.get(FIELD_ROLE);
        if (userIdRaw == null || roleRaw == null) {
            return null;
        }
        Long userId = Long.valueOf(String.valueOf(userIdRaw));
        Role role = Role.valueOf(String.valueOf(roleRaw));
        Object deptRaw = entries.get(FIELD_DEPT_ID);
        Long deptId = deptRaw == null || String.valueOf(deptRaw).isEmpty()
                ? null : Long.valueOf(String.valueOf(deptRaw));
        Object enabledRaw = entries.get(FIELD_ENABLED);
        boolean enabled = enabledRaw != null && !"0".equals(String.valueOf(enabledRaw));
        long createdAt = parseLong(entries.get(FIELD_CREATED_AT));
        long expiresAt = parseLong(entries.get(FIELD_EXPIRES_AT));
        return new SessionInfo(sessionId, userId, role, deptId, enabled, createdAt, expiresAt);
    }

    /** 撤销单个会话（退出登录）。 */
    public void revokeSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        var entries = redis.opsForHash().entries(SESSION_KEY_PREFIX + sessionId);
        Object userIdRaw = entries == null ? null : entries.get(FIELD_USER_ID);
        if (userIdRaw != null) {
            redis.opsForSet().remove(USER_SESSIONS_KEY_PREFIX + userIdRaw, sessionId);
        }
        redis.delete(SESSION_KEY_PREFIX + sessionId);
    }

    /** 撤销指定用户的全部会话（改角色/部门/启用状态/删除用户后调用）。 */
    public void revokeAllUserSessions(Long userId) {
        if (userId == null) {
            return;
        }
        String setKey = USER_SESSIONS_KEY_PREFIX + userId;
        Set<String> sessionIds = redis.opsForSet().members(setKey);
        if (sessionIds != null && !sessionIds.isEmpty()) {
            if (sessionIds.size() == 1) {
                redis.delete(SESSION_KEY_PREFIX + sessionIds.iterator().next());
            } else {
                redis.delete(sessionIds.stream().map(SESSION_KEY_PREFIX::concat).toList());
            }
        }
        redis.delete(setKey);
    }

    private static long parseLong(Object value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
