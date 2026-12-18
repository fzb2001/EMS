package com.ems.common.security;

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
 * 载荷仅保留 sub(userId)、sid(sessionId)、iat、exp；角色/部门/主管身份等权限信息不再放入 JWT，
 * 由鉴权拦截器从 Redis 会话获取，避免 JWT 中的权限快照过期或被当作可信依据。
 */
public class JwtUtils {

    public static final String CLAIM_SESSION_ID = "sid";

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

    /** 签发 JWT：sub=userId，sid=sessionId，iat/exp 由内部时钟生成。 */
    public String createToken(Long userId, String sessionId) {
        if (userId == null || sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("签发 JWT 需要 userId 与 sessionId");
        }
        Instant now = clock.instant();
        JwtBuilder builder = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(CLAIM_SESSION_ID, sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(expireHours, ChronoUnit.HOURS)))
                .signWith(key);
        return builder.compact();
    }

    /**
     * 解析并校验 token 签名、过期时间与载荷结构。
     *
     * @throws JwtException token 非法、被篡改、已过期或载荷结构缺失
     */
    public TokenPayload parse(String token) {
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
            String sessionId = claims.get(CLAIM_SESSION_ID, String.class);
            if (sessionId == null || sessionId.isBlank()) {
                throw new MalformedJwtException("缺少会话 ID（sid）");
            }
            return new TokenPayload(Long.parseLong(sub), sessionId);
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
