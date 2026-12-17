package com.ems.common.security;

import com.ems.common.enums.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/**
 * JWT 工具：HMAC-SHA256 签发与解析。
 * 载荷：sub(userId)、role、deptId、isSupervisor、iat、exp；有效期默认 12 小时。
 */
public class JwtUtils {

    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_DEPT_ID = "deptId";
    public static final String CLAIM_SUPERVISOR = "isSupervisor";

    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey key;
    private final long expireHours;
    private final Clock clock;

    public JwtUtils(String secret, long expireHours) {
        this(secret, expireHours, Clock.systemUTC());
    }

    public JwtUtils(String secret, long expireHours, Clock clock) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("JWT 密钥长度至少 32 字节（256 bit）");
        }
        if (expireHours <= 0) {
            throw new IllegalArgumentException("JWT 有效期必须大于 0 小时");
        }
        if (clock == null) {
            throw new IllegalArgumentException("clock 不能为空");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expireHours = expireHours;
        this.clock = clock;
    }

    public String createToken(UserContext user) {
        if (user == null || user.getUserId() == null || user.getRole() == null) {
            throw new IllegalArgumentException("签发 JWT 需要 userId 与 role");
        }
        Instant now = clock.instant();
        JwtBuilder builder = Jwts.builder()
                .subject(String.valueOf(user.getUserId()))
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_SUPERVISOR, user.isSupervisor())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expireHours, ChronoUnit.HOURS)))
                .signWith(key);
        if (user.getDeptId() != null) {
            builder.claim(CLAIM_DEPT_ID, user.getDeptId());
        }
        return builder.compact();
    }

    /**
     * 解析并校验 token。
     *
     * @throws JwtException token 非法、被篡改、已过期或载荷结构缺失
     */
    public UserContext parse(String token) {
        if (token == null || token.isBlank()) {
            throw new MalformedJwtException("token 为空");
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String sub = claims.getSubject();
            if (sub == null || sub.isBlank()) {
                throw new MalformedJwtException("缺少 subject");
            }
            String roleCode = claims.get(CLAIM_ROLE, String.class);
            if (roleCode == null || roleCode.isBlank()) {
                throw new MalformedJwtException("缺少 role");
            }
            long userId = Long.parseLong(sub);
            Role role = Role.valueOf(roleCode);
            Object deptRaw = claims.get(CLAIM_DEPT_ID);
            Long deptId = deptRaw == null ? null : ((Number) deptRaw).longValue();
            boolean supervisor = Boolean.TRUE.equals(claims.get(CLAIM_SUPERVISOR, Boolean.class));
            return new UserContext(userId, role, deptId, supervisor);
        } catch (JwtException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new MalformedJwtException("token 载荷非法: " + e.getMessage());
        }
    }

    public long getExpireHours() {
        return expireHours;
    }
}
