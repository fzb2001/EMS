package com.ems.system.vo;

import com.fasterxml.jackson.annotation.JsonProperty;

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
        @JsonProperty("isSupervisor") boolean isSupervisor,
        Integer status,
        LocalDateTime createdAt) {
}
