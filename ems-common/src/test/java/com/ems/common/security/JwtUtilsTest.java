package com.ems.common.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * JWT 签发/解析契约测试：载荷仅 sub/sid/exp，篡改/换密钥/过期/结构缺失均被拒绝。
 */
class JwtUtilsTest {

    private static final String SECRET = "ems-test-secret-0123456789abcdef-0123456789abcdef";
    private static final Instant NOW = Instant.parse("2026-12-17T02:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final JwtUtils jwtUtils = new JwtUtils(SECRET, 12, FIXED_CLOCK);

    @Test
    void roundTrip_preservesUserIdAndSessionId() {
        String token = jwtUtils.createToken(7L, "session-abc");

        TokenPayload parsed = jwtUtils.parse(token);

        assertThat(parsed.userId()).isEqualTo(7L);
        assertThat(parsed.sessionId()).isEqualTo("session-abc");
    }

    @Test
    void tokenCarriesOnlySubSidAndExp() {
        String token = jwtUtils.createToken(1L, "sid-1");
        var claims = Jwts.parser()
                .verifyWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .clock(() -> Date.from(NOW))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        assertThat(claims.getSubject()).isEqualTo("1");
        assertThat(claims.get(JwtUtils.CLAIM_SESSION_ID, String.class)).isEqualTo("sid-1");
        assertThat(claims.get("role")).isNull();
        assertThat(claims.get("deptId")).isNull();
        assertThat(claims.get("isSupervisor")).isNull();
    }

    @Test
    void tokenIsValidForTwelveHours_thenExpired() {
        String token = jwtUtils.createToken(4L, "sid-exp");

        Clock elevenHoursLater = Clock.fixed(NOW.plusSeconds(11 * 3600), ZoneOffset.UTC);
        assertThat(new JwtUtils(SECRET, 12, elevenHoursLater).parse(token).userId()).isEqualTo(4L);

        Clock thirteenHoursLater = Clock.fixed(NOW.plusSeconds(13 * 3600), ZoneOffset.UTC);
        assertThatThrownBy(() -> new JwtUtils(SECRET, 12, thirteenHoursLater).parse(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tamperedToken_isRejected() {
        String token = jwtUtils.createToken(4L, "sid-tamper");
        char last = token.charAt(token.length() - 1);
        String tampered = token.substring(0, token.length() - 1) + (last == 'a' ? 'b' : 'a');

        assertThatThrownBy(() -> jwtUtils.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithDifferentSecret_isRejected() {
        String token = new JwtUtils("another-secret-0123456789abcdef-0123456789abcdef", 12, FIXED_CLOCK)
                .createToken(4L, "sid-x");

        assertThatThrownBy(() -> jwtUtils.parse(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void malformedToken_isRejected() {
        assertThatThrownBy(() -> jwtUtils.parse("not-a-jwt")).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenMissingSidClaim_isRejectedAsMalformed() {
        String tokenWithoutSid = Jwts.builder()
                .subject("4")
                .issuedAt(Date.from(NOW))
                .expiration(Date.from(NOW.plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThatThrownBy(() -> jwtUtils.parse(tokenWithoutSid)).isInstanceOf(JwtException.class);
    }

    @Test
    void secretShorterThan256Bits_isRejectedAtConstruction() {
        assertThatThrownBy(() -> new JwtUtils("too-short", 12, FIXED_CLOCK))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
