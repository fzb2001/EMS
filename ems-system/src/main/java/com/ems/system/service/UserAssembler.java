package com.ems.system.service;

import com.ems.common.enums.Role;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysDepartmentMapper;
import com.ems.system.vo.UserVO;
import org.springframework.stereotype.Component;

/**
 * SysUser -> UserVO 转换：补全角色中文标签、车间名称、主管标记，且永不输出 passwordHash。
 */
@Component
public class UserAssembler {

    private final SysDepartmentMapper departmentMapper;

    public UserAssembler(SysDepartmentMapper departmentMapper) {
        this.departmentMapper = departmentMapper;
    }

    public UserVO toVO(SysUser user) {
        Role role = Role.valueOf(user.getRole());
        String deptName = null;
        if (user.getDeptId() != null) {
            SysDepartment dept = departmentMapper.selectById(user.getDeptId());
            deptName = dept == null ? null : dept.getName();
        }
        boolean supervisor = role == Role.OPERATOR && Integer.valueOf(1).equals(user.getIsSupervisor());
        return new UserVO(user.getId(), user.getUsername(), user.getRealName(), user.getPhone(),
                role.name(), role.getLabel(), user.getDeptId(), deptName, supervisor,
                user.getStatus(), user.getCreatedAt());
    }
}
