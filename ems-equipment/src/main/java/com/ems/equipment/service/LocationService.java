package com.ems.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.web.BizException;
import com.ems.equipment.dto.LocationCreateRequest;
import com.ems.equipment.dto.LocationUpdateRequest;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.mapper.EqLocationMapper;
import com.ems.equipment.vo.LocationNodeVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * T14 三级位置树（厂区 → 车间 → 产线）维护：增删改与引用保护。
 */
@Service
public class LocationService {

    public static final int MAX_LEVEL = 3;

    private final EqLocationMapper locationMapper;
    private final EqEquipmentMapper equipmentMapper;

    public LocationService(EqLocationMapper locationMapper, EqEquipmentMapper equipmentMapper) {
        this.locationMapper = locationMapper;
        this.equipmentMapper = equipmentMapper;
    }

    public List<LocationNodeVO> tree() {
        List<EqLocation> all = locationMapper.selectList(new LambdaQueryWrapper<EqLocation>()
                .orderByAsc(EqLocation::getSortOrder).orderByAsc(EqLocation::getId));
        Map<Long, List<EqLocation>> byParent = all.stream()
                .collect(Collectors.groupingBy(EqLocation::getParentId, LinkedHashMap::new, Collectors.toList()));
        return toNodes(0L, byParent);
    }

    @Transactional
    public LocationNodeVO create(LocationCreateRequest request) {
        String code = request.code().trim();
        if (locationMapper.selectCount(new LambdaQueryWrapper<EqLocation>().eq(EqLocation::getCode, code)) > 0) {
            throw BizException.conflict("位置编码已存在");
        }
        long parentId = request.parentId() == null ? 0L : request.parentId();
        int level;
        if (parentId == 0L) {
            level = 1;
        } else {
            EqLocation parent = locationMapper.selectById(parentId);
            if (parent == null) {
                throw BizException.badRequest("父级位置不存在");
            }
            if (parent.getLevel() >= MAX_LEVEL) {
                throw BizException.badRequest("位置层级最多三级，不能继续新增下级");
            }
            level = parent.getLevel() + 1;
        }
        EqLocation location = new EqLocation();
        location.setParentId(parentId);
        location.setLevel(level);
        location.setName(request.name().trim());
        location.setCode(code);
        location.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        locationMapper.insert(location);
        return toNode(location, List.of());
    }

    @Transactional
    public LocationNodeVO update(Long id, LocationUpdateRequest request) {
        EqLocation existing = requireLocation(id);
        EqLocation update = new EqLocation();
        update.setId(id);
        update.setName(request.name().trim());
        if (request.sortOrder() != null) {
            update.setSortOrder(request.sortOrder());
        }
        locationMapper.updateById(update);
        EqLocation reloaded = locationMapper.selectById(id);
        existing.setName(reloaded.getName());
        existing.setSortOrder(reloaded.getSortOrder());
        return toNode(existing, List.of());
    }

    @Transactional
    public void delete(Long id) {
        requireLocation(id);
        boolean hasChildren = locationMapper.selectCount(new LambdaQueryWrapper<EqLocation>()
                .eq(EqLocation::getParentId, id)) > 0;
        if (hasChildren) {
            throw BizException.badRequest("存在下级位置，无法删除");
        }
        boolean hasEquipments = equipmentMapper.selectCount(new LambdaQueryWrapper<EqEquipment>()
                .eq(EqEquipment::getLocationId, id)) > 0;
        if (hasEquipments) {
            throw BizException.badRequest("该位置下存在设备，无法删除");
        }
        locationMapper.deleteById(id);
    }

    public EqLocation requireLocation(Long id) {
        EqLocation location = locationMapper.selectById(id);
        if (location == null) {
            throw BizException.notFound("位置不存在");
        }
        return location;
    }

    private List<LocationNodeVO> toNodes(Long parentId, Map<Long, List<EqLocation>> byParent) {
        return byParent.getOrDefault(parentId, List.of()).stream()
                .map(loc -> toNode(loc, toNodes(loc.getId(), byParent)))
                .toList();
    }

    private LocationNodeVO toNode(EqLocation loc, List<LocationNodeVO> children) {
        return new LocationNodeVO(loc.getId(), loc.getParentId(), loc.getLevel(), loc.getName(),
                loc.getCode(), loc.getSortOrder(), children);
    }
}
