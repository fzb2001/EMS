package com.ems.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.web.BizException;
import com.ems.system.dto.DepartmentRequest;
import com.ems.system.entity.SysDepartment;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysDepartmentMapper;
import com.ems.system.mapper.SysUserMapper;
import com.ems.system.spi.DepartmentEquipmentChecker;
import com.ems.system.vo.DepartmentVO;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * T09 车间管理：列表、增删改（删除时校验用户/设备引用）。
 */
@Service
public class DepartmentService {

    private final SysDepartmentMapper departmentMapper;
    private final SysUserMapper userMapper;
    private final ObjectProvider<DepartmentEquipmentChecker> equipmentCheckers;

    public DepartmentService(SysDepartmentMapper departmentMapper, SysUserMapper userMapper,
                             ObjectProvider<DepartmentEquipmentChecker> equipmentCheckers) {
        this.departmentMapper = departmentMapper;
        this.userMapper = userMapper;
        this.equipmentCheckers = equipmentCheckers;
    }

    public List<DepartmentVO> list() {
        return departmentMapper.selectList(new LambdaQueryWrapper<SysDepartment>()
                        .orderByAsc(SysDepartment::getSortOrder).orderByAsc(SysDepartment::getId))
                .stream().map(this::toVO).toList();
    }

    public SysDepartment findEntity(Long id) {
        return departmentMapper.selectById(id);
    }

    public String nameOf(Long deptId) {
        if (deptId == null) {
            return null;
        }
        SysDepartment dept = departmentMapper.selectById(deptId);
        return dept == null ? null : dept.getName();
    }

    public boolean exists(Long deptId) {
        return deptId != null && departmentMapper.selectById(deptId) != null;
    }

    @Transactional
    public DepartmentVO create(DepartmentRequest request) {
        String code = request.code().trim();
        if (departmentMapper.countByCodeIncludingDeleted(code) > 0) {
            throw BizException.conflict("车间编码已存在");
        }
        SysDepartment dept = new SysDepartment();
        dept.setName(request.name().trim());
        dept.setCode(code);
        dept.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        dept.setStatus(request.status() == null ? 1 : request.status());
        dept.setDeleted(0);
        departmentMapper.insert(dept);
        return get(dept.getId());
    }

    @Transactional
    public DepartmentVO update(Long id, DepartmentRequest request) {
        requireDept(id);
        String code = request.code().trim();
        if (departmentMapper.countByCodeExcludingId(code, id) > 0) {
            throw BizException.conflict("车间编码已存在");
        }
        SysDepartment update = new SysDepartment();
        update.setId(id);
        update.setName(request.name().trim());
        update.setCode(code);
        if (request.sortOrder() != null) {
            update.setSortOrder(request.sortOrder());
        }
        if (request.status() != null) {
            update.setStatus(request.status());
        }
        departmentMapper.updateById(update);
        return get(id);
    }

    @Transactional
    public void delete(Long id) {
        requireDept(id);
        boolean hasUsers = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getDeptId, id)) > 0;
        if (hasUsers) {
            throw BizException.badRequest("该车间下存在用户，无法删除");
        }
        boolean hasEquipments = equipmentCheckers.orderedStream()
                .anyMatch(checker -> checker.hasEquipments(id));
        if (hasEquipments) {
            throw BizException.badRequest("该车间下存在设备，无法删除");
        }
        departmentMapper.deleteById(id);
    }

    public DepartmentVO get(Long id) {
        return toVO(requireDept(id));
    }

    private SysDepartment requireDept(Long id) {
        SysDepartment dept = departmentMapper.selectById(id);
        if (dept == null) {
            throw BizException.notFound("车间不存在");
        }
        return dept;
    }

    private DepartmentVO toVO(SysDepartment dept) {
        return new DepartmentVO(dept.getId(), dept.getName(), dept.getCode(),
                dept.getSortOrder(), dept.getStatus(), dept.getCreatedAt());
    }
}
