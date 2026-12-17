package com.ems.common.security;

import com.ems.common.enums.Role;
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
 * JWT 签发/解析契约测试：载荷可逆、篡改/换密钥/过期/结构缺失均被拒绝。
 */
class JwtUtilsTest {

    private static final String SECRET = "ems-test-secret-0123456789abcdef-0123456789abcdef";
    private static final Instant NOW = Instant.parse("2026-12-17T02:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final JwtUtils jwtUtils = new JwtUtils(SECRET, 12, FIXED_CLOCK);

    @Test
    void roundTrip_preservesAllClaims() {
        UserContext original = new UserContext(7L, Role.TECHNICIAN, 2L, false);

        String token = jwtUtils.createToken(original);
        UserContext parsed = jwtUtils.parse(token);

        assertThat(token).isNotBlank();
        assertThat(parsed).isEqualTo(original);
    }

    @Test
    void roundTrip_adminWithoutDeptAndSupervisorFlag() {
        UserContext original = new UserContext(1L, Role.ADMIN, null, true);

        UserContext parsed = jwtUtils.parse(jwtUtils.createToken(original));

        assertThat(parsed.getUserId()).isEqualTo(1L);
        assertThat(parsed.getRole()).isEqualTo(Role.ADMIN);
        assertThat(parsed.getDeptId()).isNull();
        assertThat(parsed.isSupervisor()).isTrue();
    }

    @Test
    void tokenIsValidForTwelveHours_thenExpired() {
        String token = jwtUtils.createToken(new UserContext(4L, Role.OPERATOR, 1L, true));

        Clock elevenHoursLater = Clock.fixed(NOW.plusSeconds(11 * 3600), ZoneOffset.UTC);
        assertThat(new JwtUtils(SECRET, 12, elevenHoursLater).parse(token).getUserId()).isEqualTo(4L);

        Clock thirteenHoursLater = Clock.fixed(NOW.plusSeconds(13 * 3600), ZoneOffset.UTC);
        assertThatThrownBy(() -> new JwtUtils(SECRET, 12, thirteenHoursLater).parse(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void tamperedToken_isRejected() {
        String token = jwtUtils.createToken(new UserContext(4L, Role.TECHNICIAN, 2L, false));
        char last = token.charAt(token.length() - 1);
        String tampered = token.substring(0, token.length() - 1) + (last == 'a' ? 'b' : 'a');

        assertThatThrownBy(() -> jwtUtils.parse(tampered)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithDifferentSecret_isRejected() {
        String token = new JwtUtils("another-secret-0123456789abcdef-0123456789abcdef", 12, FIXED_CLOCK)
                .createToken(new UserContext(4L, Role.TECHNICIAN, 2L, false));

        assertThatThrownBy(() -> jwtUtils.parse(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void malformedToken_isRejected() {
        assertThatThrownBy(() -> jwtUtils.parse("not-a-jwt")).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenMissingRoleClaim_isRejectedAsMalformed() {
        String tokenWithoutRole = Jwts.builder()
                .subject("4")
                .issuedAt(Date.from(NOW))
                .expiration(Date.from(NOW.plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThatThrownBy(() -> jwtUtils.parse(tokenWithoutRole)).isInstanceOf(JwtException.class);
    }

    @Test
    void secretShorterThan256Bits_isRejectedAtConstruction() {
        assertThatThrownBy(() -> new JwtUtils("too-short", 12, FIXED_CLOCK))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
