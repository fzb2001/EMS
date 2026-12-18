package com.ems.common.security;

import com.ems.common.enums.Role;

import java.util.Objects;

/**
 * 数据范围工具：按角色解析数据范围，并提供记录级访问判定。
 * <ul>
 *   <li>ADMIN：全厂（不受车间数据范围限制，不加条件）</li>
 *   <li>EQUIP_MANAGER：全厂（设备/维修管理，沿用现有规则）</li>
 *   <li>OPERATOR / PRODUCTION_SUPERVISOR：按本车间 deptId 过滤</li>
 *   <li>TECHNICIAN：仅指派给自己的记录 assigneeId = userId</li>
 * </ul>
 */
public final class DataScopeUtil {

    private DataScopeUtil() {
    }

    public static DataScope resolve(UserContext user) {
        if (user == null || user.getRole() == null) {
            throw new IllegalArgumentException("用户上下文不能为空");
        }
        Role role = user.getRole();
        if (role == Role.ADMIN || role == Role.EQUIP_MANAGER) {
            return DataScope.all();
        }
        if (role == Role.OPERATOR || role == Role.PRODUCTION_SUPERVISOR) {
            return DataScope.dept(user.getDeptId());
        }
        return DataScope.assignee(user.getUserId());
    }

    /**
     * 判定当前用户能否访问一条带 deptId / assigneeId 的业务记录（如工单、报修单）。
     */
    public static boolean canAccess(UserContext user, Long recordDeptId, Long recordAssigneeId) {
        DataScope scope = resolve(user);
        if (scope.getType() == DataScope.Type.ALL) {
            return true;
        }
        if (scope.getType() == DataScope.Type.DEPT) {
            return recordDeptId != null && Objects.equals(scope.getDeptId(), recordDeptId);
        }
        return recordAssigneeId != null && Objects.equals(scope.getAssigneeId(), recordAssigneeId);
    }

    /** 是否为本车间生产主管（独立角色 PRODUCTION_SUPERVISOR 且 deptId 匹配）。 */
    public static boolean isSupervisorOfDept(UserContext user, Long targetDeptId) {
        return user != null
                && user.isProductionSupervisor()
                && targetDeptId != null
                && Objects.equals(user.getDeptId(), targetDeptId);
    }
}
