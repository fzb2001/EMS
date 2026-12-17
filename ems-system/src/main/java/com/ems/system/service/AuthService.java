package com.ems.system.service;

import com.ems.common.enums.Role;
import com.ems.common.security.JwtUtils;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.system.dto.ChangePasswordRequest;
import com.ems.system.dto.LoginRequest;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysDepartmentMapper;
import com.ems.system.mapper.SysUserMapper;
import com.ems.system.vo.LoginVO;
import com.ems.system.vo.UserVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 登录、当前用户与修改密码。
 */
@Service
public class AuthService {

    public static final String DEFAULT_PASSWORD = "123456";

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final UserAssembler assembler;

    public AuthService(SysUserMapper userMapper, PasswordEncoder passwordEncoder,
                       JwtUtils jwtUtils, UserAssembler assembler) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtils = jwtUtils;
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
        boolean supervisor = Integer.valueOf(1).equals(user.getIsSupervisor());
        String token = jwtUtils.createToken(new UserContext(user.getId(), role, user.getDeptId(), supervisor));
        return new LoginVO(token, assembler.toVO(user));
    }

    public UserVO currentUser() {
        UserContext context = UserContext.get();
        if (context == null || context.getUserId() == null) {
            throw BizException.unauthorized("未登录或登录已过期");
        }
        SysUser user = userMapper.selectById(context.getUserId());
        if (user == null) {
            throw BizException.unauthorized("未登录或登录已过期");
        }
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
