package com.ems.common.security;

/**
 * 解析后的数据范围：
 * ALL（ADMIN / EQUIP_MANAGER，不加条件）、DEPT（OPERATOR 按本车间）、ASSIGNEE（TECHNICIAN 仅本人）。
 */
public final class DataScope {

    public enum Type {
        ALL,
        DEPT,
        ASSIGNEE
    }

    private final Type type;
    private final Long deptId;
    private final Long assigneeId;

    private DataScope(Type type, Long deptId, Long assigneeId) {
        this.type = type;
        this.deptId = deptId;
        this.assigneeId = assigneeId;
    }

    public static DataScope all() {
        return new DataScope(Type.ALL, null, null);
    }

    public static DataScope dept(Long deptId) {
        return new DataScope(Type.DEPT, deptId, null);
    }

    public static DataScope assignee(Long userId) {
        return new DataScope(Type.ASSIGNEE, null, userId);
    }

    public Type getType() {
        return type;
    }

    public Long getDeptId() {
        return deptId;
    }

    public Long getAssigneeId() {
        return assigneeId;
    }

    public boolean isAll() {
        return type == Type.ALL;
    }
}
