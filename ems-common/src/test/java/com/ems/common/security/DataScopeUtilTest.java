package com.ems.common.security;

import com.ems.common.enums.Role;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 角色数据范围判定测试：对应开发文档 3.2 数据权限矩阵。
 */
class DataScopeUtilTest {

    private static final UserContext ADMIN = new UserContext(1L, Role.ADMIN, null, false);
    private static final UserContext EQUIP = new UserContext(2L, Role.EQUIP_MANAGER, null, false);
    private static final UserContext TECH = new UserContext(4L, Role.TECHNICIAN, 2L, false);
    private static final UserContext OPERATOR = new UserContext(6L, Role.OPERATOR, 1L, false);
    private static final UserContext SUPERVISOR = new UserContext(7L, Role.OPERATOR, 1L, true);

    @Test
    void adminAndEquipManager_haveAllScope() {
        DataScope adminScope = DataScopeUtil.resolve(ADMIN);
        DataScope equipScope = DataScopeUtil.resolve(EQUIP);

        assertThat(adminScope.isAll()).isTrue();
        assertThat(equipScope.isAll()).isTrue();
        assertThat(DataScopeUtil.canAccess(ADMIN, 999L, 888L)).isTrue();
        assertThat(DataScopeUtil.canAccess(EQUIP, 999L, 888L)).isTrue();
    }

    @Test
    void operator_isScopedToOwnDept() {
        DataScope scope = DataScopeUtil.resolve(OPERATOR);

        assertThat(scope.isAll()).isFalse();
        assertThat(scope.getType()).isEqualTo(DataScope.Type.DEPT);
        assertThat(scope.getDeptId()).isEqualTo(1L);
        assertThat(DataScopeUtil.canAccess(OPERATOR, 1L, 999L)).isTrue();
        assertThat(DataScopeUtil.canAccess(OPERATOR, 2L, 6L)).isFalse();
        assertThat(DataScopeUtil.canAccess(OPERATOR, null, 6L)).isFalse();
    }

    @Test
    void technician_isScopedToOwnAssigneeOnly() {
        DataScope scope = DataScopeUtil.resolve(TECH);

        assertThat(scope.isAll()).isFalse();
        assertThat(scope.getType()).isEqualTo(DataScope.Type.ASSIGNEE);
        assertThat(scope.getAssigneeId()).isEqualTo(4L);
        assertThat(DataScopeUtil.canAccess(TECH, 2L, 4L)).isTrue();
        assertThat(DataScopeUtil.canAccess(TECH, 2L, 5L)).isFalse();
        assertThat(DataScopeUtil.canAccess(TECH, 1L, 4L)).isTrue();
        assertThat(DataScopeUtil.canAccess(TECH, 2L, null)).isFalse();
    }

    @Test
    void supervisorFlag_onlyEffectiveForOperatorRole() {
        assertThat(SUPERVISOR.isProductionSupervisor()).isTrue();
        assertThat(OPERATOR.isProductionSupervisor()).isFalse();
        assertThat(new UserContext(9L, Role.TECHNICIAN, 2L, true).isProductionSupervisor()).isFalse();
        assertThat(new UserContext(10L, Role.EQUIP_MANAGER, null, true).isProductionSupervisor()).isFalse();
    }

    @Test
    void supervisor_canConfirmOnlyOwnDeptOrders() {
        assertThat(DataScopeUtil.isSupervisorOfDept(SUPERVISOR, 1L)).isTrue();
        assertThat(DataScopeUtil.isSupervisorOfDept(SUPERVISOR, 2L)).isFalse();
        assertThat(DataScopeUtil.isSupervisorOfDept(OPERATOR, 1L)).isFalse();
        assertThat(DataScopeUtil.isSupervisorOfDept(EQUIP, 1L)).isFalse();
    }

    @Test
    void supervisorScopeIsStillOwnDept_onlyApprovalCapabilityAdded() {
        DataScope scope = DataScopeUtil.resolve(SUPERVISOR);

        assertThat(scope.getType()).isEqualTo(DataScope.Type.DEPT);
        assertThat(scope.getDeptId()).isEqualTo(1L);
        assertThat(DataScopeUtil.canAccess(SUPERVISOR, 1L, 6L)).isTrue();
        assertThat(DataScopeUtil.canAccess(SUPERVISOR, 2L, 6L)).isFalse();
    }
}
