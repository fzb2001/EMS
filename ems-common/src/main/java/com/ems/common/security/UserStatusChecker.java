package com.ems.common.security;

/**
 * 用户启用状态校验扩展点：由 ems-system（T07）实现为查询 sys_user.status，
 * 拦截器每次请求校验 token 中的用户仍然启用，停用则返回 401。
 */
@FunctionalInterface
public interface UserStatusChecker {

    boolean isEnabled(Long userId);
}
