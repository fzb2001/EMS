package com.ems.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.enums.Role;
import com.ems.common.security.JwtUtils;
import com.ems.common.security.SessionService;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.system.dto.ChangePasswordRequest;
import com.ems.system.dto.LoginRequest;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import com.ems.system.vo.LoginVO;
import com.ems.system.vo.UserVO;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 认证服务：登录时创建 Redis 会话并签发只含 sub/sid/exp 的 JWT；退出时撤销当前会话。
 */
@Service
public class AuthService {

    public static final String DEFAULT_PASSWORD = "123456";

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final SessionService sessionService;
    private final UserAssembler assembler;

    public AuthService(SysUserMapper userMapper, PasswordEncoder passwordEncoder,
                       JwtUtils jwtUtils, SessionService sessionService, UserAssembler assembler) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtils = jwtUtils;
        this.sessionService = sessionService;
        this.assembler = assembler;
    }

    public LoginVO login(LoginRequest request) {
        String username = request.username().trim();
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw BizException.badRequest("用户名或密码错误");
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            throw BizException.unauthorized("账号已停用");
        }
        Role role = Role.valueOf(user.getRole());
        String sessionId = sessionService.createSession(user.getId(), role, user.getDeptId());
        String token = jwtUtils.createToken(user.getId(), sessionId);
        return new LoginVO(token, assembler.toVO(user));
    }

    /** 退出登录：撤销当前会话（同一用户其它设备会话保留）。 */
    public void logout() {
        UserContext context = UserContext.get();
        if (context != null && context.getSessionId() != null) {
            sessionService.revokeSession(context.getSessionId());
        }
    }

    public UserVO currentUser() {
        SysUser user = loadCurrentUser();
        return assembler.toVO(user);
    }

    public void changePassword(ChangePasswordRequest request) {
        SysUser user = loadCurrentUser();
        if (!passwordEncoder.matches(request.oldPassword(), user.getPasswordHash())) {
            throw BizException.badRequest("原密码不正确");
        }
        validatePasswordLength(request.newPassword());
        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userMapper.updateById(update);
    }

    public static void validatePasswordLength(String password) {
        if (password == null || password.length() < 6 || password.length() > 32) {
            throw BizException.badRequest("密码长度需为 6~32 位");
        }
    }

    private SysUser loadCurrentUser() {
        UserContext context = UserContext.get();
        if (context == null || context.getUserId() == null) {
            throw BizException.unauthorized("未登录或登录已过期");
        }
        SysUser user = userMapper.selectById(context.getUserId());
        if (user == null) {
            throw BizException.unauthorized("未登录或登录已过期");
        }
        return user;
    }
}
