package com.ems.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.Role;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.system.dto.UserCreateRequest;
import com.ems.system.dto.UserUpdateRequest;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysDepartmentMapper;
import com.ems.system.mapper.SysUserMapper;
import com.ems.system.spi.UserActiveWorkOrderChecker;
import com.ems.system.vo.UserVO;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Objects;

/**
 * T08 用户管理：分页查询、新增、修改、启停、重置密码、逻辑删除（有活动工单时拒绝）。
 */
@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final SysDepartmentMapper departmentMapper;
    private final PasswordEncoder passwordEncoder;
    private final UserAssembler assembler;
    private final ObjectProvider<UserActiveWorkOrderChecker> activeOrderCheckers;

    public UserService(SysUserMapper userMapper, SysDepartmentMapper departmentMapper,
                       PasswordEncoder passwordEncoder, UserAssembler assembler,
                       ObjectProvider<UserActiveWorkOrderChecker> activeOrderCheckers) {
        this.userMapper = userMapper;
        this.departmentMapper = departmentMapper;
        this.passwordEncoder = passwordEncoder;
        this.assembler = assembler;
        this.activeOrderCheckers = activeOrderCheckers;
    }

    public PageResult<UserVO> page(int pageNum, int pageSize, String keyword, Role role, Long deptId, Integer status) {
        int safePageNum = Math.max(pageNum, 1);
        int safePageSize = pageSize <= 0 ? 10 : Math.min(pageSize, 100);
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw).or().like(SysUser::getRealName, kw));
        }
        if (role != null) {
            wrapper.eq(SysUser::getRole, role.name());
        }
        if (deptId != null) {
            wrapper.eq(SysUser::getDeptId, deptId);
        }
        if (status != null) {
            wrapper.eq(SysUser::getStatus, status);
        }
        wrapper.orderByDesc(SysUser::getId);
        Page<SysUser> page = userMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return PageResult.of(page.getRecords().stream().map(assembler::toVO).toList(),
                page.getTotal(), safePageNum, safePageSize);
    }

    public UserVO get(Long id) {
        return assembler.toVO(requireUser(id));
    }

    @Transactional
    public UserVO create(UserCreateRequest request) {
        String username = request.username().trim();
        if (userMapper.countByUsernameIncludingDeleted(username) > 0) {
            throw BizException.conflict("用户名已存在");
        }
        Role role = request.role();
        boolean supervisor = Boolean.TRUE.equals(request.isSupervisor());
        validateCombination(role, request.deptId(), supervisor);

        String rawPassword = StringUtils.hasText(request.password())
                ? request.password() : AuthService.DEFAULT_PASSWORD;
        AuthService.validatePasswordLength(rawPassword);

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRealName(request.realName().trim());
        user.setPhone(request.phone());
        user.setRole(role.name());
        user.setDeptId(request.deptId());
        user.setIsSupervisor(role == Role.OPERATOR && supervisor ? 1 : 0);
        user.setStatus(1);
        user.setDeleted(0);
        userMapper.insert(user);
        return get(user.getId());
    }

    @Transactional
    public UserVO update(Long id, UserUpdateRequest request) {
        SysUser existing = requireUser(id);
        Role role = request.role();
        boolean supervisor = Boolean.TRUE.equals(request.isSupervisor());
        validateCombination(role, request.deptId(), supervisor);

        SysUser update = new SysUser();
        update.setId(existing.getId());
        update.setRealName(request.realName().trim());
        update.setPhone(request.phone());
        update.setRole(role.name());
        update.setDeptId(request.deptId());
        update.setIsSupervisor(role == Role.OPERATOR && supervisor ? 1 : 0);
        userMapper.updateById(update);
        return get(id);
    }

    @Transactional
    public void updateStatus(Long id, Integer status) {
        requireUser(id);
        SysUser update = new SysUser();
        update.setId(id);
        update.setStatus(status);
        userMapper.updateById(update);
    }

    @Transactional
    public void resetPassword(Long id) {
        requireUser(id);
        SysUser update = new SysUser();
        update.setId(id);
        update.setPasswordHash(passwordEncoder.encode(AuthService.DEFAULT_PASSWORD));
        userMapper.updateById(update);
    }

    @Transactional
    public void delete(Long id) {
        requireUser(id);
        boolean blocked = activeOrderCheckers.orderedStream()
                .anyMatch(checker -> checker.hasActiveWorkOrder(id));
        if (blocked) {
            throw BizException.badRequest("该用户存在未完成工单，无法删除");
        }
        userMapper.deleteById(id);
    }

    public boolean hasUsersInDept(Long deptId) {
        return userMapper.selectCount(new LambdaQueryWrapper<SysUser>().eq(SysUser::getDeptId, deptId)) > 0;
    }

    private SysUser requireUser(Long id) {
        SysUser user = userMapper.selectById(id);
        if (user == null) {
            throw BizException.notFound("用户不存在");
        }
        return user;
    }

    private void validateCombination(Role role, Long deptId, boolean supervisor) {
        if ((role == Role.TECHNICIAN || role == Role.OPERATOR) && deptId == null) {
            throw BizException.badRequest("生产人员与维修技术人员必须选择所属车间");
        }
        if (deptId != null) {
            SysDepartment dept = departmentMapper.selectById(deptId);
            if (dept == null) {
                throw BizException.badRequest("所属车间不存在");
            }
        }
        if (supervisor && role != Role.OPERATOR) {
            throw BizException.badRequest("仅生产人员可设置为主管");
        }
        // ADMIN / EQUIP_MANAGER 的 isSupervisor 标记固定为 0
        Objects.requireNonNull(role);
    }
}
