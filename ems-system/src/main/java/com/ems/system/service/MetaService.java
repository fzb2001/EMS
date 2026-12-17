package com.ems.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.enums.EquipmentStatus;
import com.ems.common.enums.LabeledEnum;
import com.ems.common.enums.MessageType;
import com.ems.common.enums.OrderType;
import com.ems.common.enums.PmPlanStatus;
import com.ems.common.enums.Priority;
import com.ems.common.enums.RequestStatus;
import com.ems.common.enums.Role;
import com.ems.common.enums.StockChangeType;
import com.ems.common.enums.SupplementStatus;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysDepartmentMapper;
import com.ems.system.mapper.SysUserMapper;
import com.ems.system.vo.EnumOptionVO;
import com.ems.system.vo.UserOptionVO;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T10 元数据：枚举中文标签、启用技术员/主管列表。
 */
@Service
public class MetaService {

    private final SysUserMapper userMapper;
    private final SysDepartmentMapper departmentMapper;

    public MetaService(SysUserMapper userMapper, SysDepartmentMapper departmentMapper) {
        this.userMapper = userMapper;
        this.departmentMapper = departmentMapper;
    }

    public Map<String, List<EnumOptionVO>> enums() {
        Map<String, List<EnumOptionVO>> result = new LinkedHashMap<>();
        result.put("role", options(Role.values()));
        result.put("equipmentStatus", options(EquipmentStatus.values()));
        result.put("orderType", options(OrderType.values()));
        result.put("workOrderStatus", options(WorkOrderStatus.values()));
        result.put("priority", options(Priority.values()));
        result.put("requestStatus", options(RequestStatus.values()));
        result.put("supplementStatus", options(SupplementStatus.values()));
        result.put("stockChangeType", options(StockChangeType.values()));
        result.put("pmPlanStatus", options(PmPlanStatus.values()));
        result.put("workOrderAction", options(WorkOrderAction.values()));
        result.put("messageType", options(MessageType.values()));
        return result;
    }

    public List<UserOptionVO> technicians() {
        List<SysUser> users = userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, Role.TECHNICIAN.name())
                .eq(SysUser::getStatus, 1)
                .orderByAsc(SysUser::getId));
        return toOptions(users);
    }

    public List<UserOptionVO> supervisors(Long deptId) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, Role.OPERATOR.name())
                .eq(SysUser::getIsSupervisor, 1)
                .eq(SysUser::getStatus, 1);
        if (deptId != null) {
            wrapper.eq(SysUser::getDeptId, deptId);
        }
        wrapper.orderByAsc(SysUser::getId);
        return toOptions(userMapper.selectList(wrapper));
    }

    private List<UserOptionVO> toOptions(List<SysUser> users) {
        if (users.isEmpty()) {
            return List.of();
        }
        Map<Long, String> deptNames = departmentMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysDepartment::getId, SysDepartment::getName, (a, b) -> a));
        return users.stream()
                .map(u -> new UserOptionVO(u.getId(), u.getUsername(), u.getRealName(), u.getDeptId(),
                        u.getDeptId() == null ? null : deptNames.get(u.getDeptId())))
                .toList();
    }

    private List<EnumOptionVO> options(LabeledEnum[] values) {
        Function<LabeledEnum, EnumOptionVO> mapper = item -> new EnumOptionVO(item.getCode(), item.getLabel());
        return Arrays.stream(values).map(mapper).toList();
    }
}
