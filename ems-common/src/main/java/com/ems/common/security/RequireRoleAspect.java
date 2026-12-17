package com.ems.common.security;

import com.ems.common.web.BizException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * @RequireRole 校验切面：从 UserContext 取当前角色，未登录 401，角色不符 403。
 * 方法上的注解优先于类上的注解。
 */
@Aspect
@Component
public class RequireRoleAspect {

    private static final String MSG_FORBIDDEN = "无权限访问该资源";

    @Around("@within(com.ems.common.security.RequireRole) || @annotation(com.ems.common.security.RequireRole)")
    public Object checkRole(ProceedingJoinPoint joinPoint) throws Throwable {
        RequireRole annotation = resolveAnnotation(joinPoint);
        if (annotation == null) {
            return joinPoint.proceed();
        }
        UserContext context = UserContext.get();
        if (context == null || context.getRole() == null) {
            throw BizException.unauthorized(JwtAuthInterceptor.MSG_UNAUTHORIZED);
        }
        boolean allowed = Arrays.asList(annotation.value()).contains(context.getRole());
        if (!allowed) {
            throw BizException.forbidden(MSG_FORBIDDEN);
        }
        return joinPoint.proceed();
    }

    private RequireRole resolveAnnotation(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Class<?> targetClass = joinPoint.getTarget() != null
                ? joinPoint.getTarget().getClass()
                : signature.getDeclaringType();
        Method specificMethod = AopUtils.getMostSpecificMethod(signature.getMethod(), targetClass);
        RequireRole onMethod = AnnotationUtils.findAnnotation(specificMethod, RequireRole.class);
        if (onMethod != null) {
            return onMethod;
        }
        return AnnotationUtils.findAnnotation(targetClass, RequireRole.class);
    }
}
