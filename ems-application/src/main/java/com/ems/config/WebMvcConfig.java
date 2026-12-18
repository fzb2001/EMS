package com.ems.config;

import com.ems.common.security.JwtAuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层配置：注册 JWT 认证拦截器到 /api/**（仅登录公开）。
 * 上传照片不再通过 /uploads/** 静态目录暴露，统一走 /api/files/photo 鉴权读取；
 * 设备二维码由 /api/equipments/{id}/qrcode 鉴权接口按设备数据范围返回。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final JwtAuthInterceptor jwtAuthInterceptor;

    public WebMvcConfig(JwtAuthInterceptor jwtAuthInterceptor) {
        this.jwtAuthInterceptor = jwtAuthInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // logout 需经过鉴权以拿到当前 sessionId 撤销会话；仅 login 公开
        registry.addInterceptor(jwtAuthInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login");
    }
}
