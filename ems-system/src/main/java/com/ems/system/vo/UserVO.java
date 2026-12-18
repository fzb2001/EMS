package com.ems.system.vo;

import java.time.LocalDateTime;

public record UserVO(
        Long id,
        String username,
        String realName,
        String phone,
        String role,
        String roleLabel,
        Long deptId,
        String deptName,
        Integer status,
        LocalDateTime createdAt) {
}
