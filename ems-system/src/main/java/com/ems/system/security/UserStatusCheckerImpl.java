package com.ems.system.security;

import com.ems.common.security.UserStatusChecker;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Component;

/**
 * T07 停用账号拦截实现：每个请求按 userId 校验 sys_user 是否仍启用（逻辑删除视为不可用）。
 */
@Component
public class UserStatusCheckerImpl implements UserStatusChecker {

    private final SysUserMapper userMapper;

    public UserStatusCheckerImpl(SysUserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public boolean isEnabled(Long userId) {
        if (userId == null) {
            return false;
        }
        SysUser user = userMapper.selectById(userId);
        return user != null && Integer.valueOf(1).equals(user.getStatus());
    }
}
