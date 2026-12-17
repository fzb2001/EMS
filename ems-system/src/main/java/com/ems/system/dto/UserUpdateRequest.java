package com.ems.system.dto;

import com.ems.common.enums.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserUpdateRequest(
        @NotBlank(message = "姓名不能为空") @Size(max = 32, message = "姓名长度不能超过 32 位") String realName,
        @Size(max = 20, message = "手机号长度不能超过 20 位") String phone,
        @NotNull(message = "角色不能为空") Role role,
        Long deptId,
        Boolean isSupervisor) {
}
