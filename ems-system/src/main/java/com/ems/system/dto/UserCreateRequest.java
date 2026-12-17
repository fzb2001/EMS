package com.ems.system.dto;

import com.ems.common.enums.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UserCreateRequest(
        @NotBlank(message = "用户名不能为空")
        @Pattern(regexp = "^[a-zA-Z0-9_]{2,32}$", message = "用户名需为 2~32 位字母、数字或下划线")
        String username,
        @NotBlank(message = "姓名不能为空") @Size(max = 32, message = "姓名长度不能超过 32 位") String realName,
        @Size(max = 20, message = "手机号长度不能超过 20 位") String phone,
        @NotNull(message = "角色不能为空") Role role,
        Long deptId,
        Boolean isSupervisor,
        String password) {
}
