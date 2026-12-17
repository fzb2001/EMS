package com.ems.common.config;

import com.ems.common.security.JwtUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 通用安全相关 Bean 装配。
 */
@Configuration
public class JwtConfig {

    @Bean
    public JwtUtils jwtUtils(@Value("${ems.jwt.secret}") String secret,
                             @Value("${ems.jwt.expire-hours:12}") long expireHours) {
        return new JwtUtils(secret, expireHours);
    }
}
