package com.ems.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.EquipmentStatus;
import com.ems.common.enums.Role;
import com.ems.common.security.UserContext;
import com.ems.common.util.NoGenerator;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.equipment.dto.EquipmentRequest;
import com.ems.equipment.dto.EquipmentStatusRequest;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.entity.EqLocation;
import com.ems.equipment.event.EquipmentStatusChangedEvent;
import com.ems.equipment.mapper.EqCategoryMapper;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.mapper.EqLocationMapper;
import com.ems.equipment.spi.EquipmentActiveOrderProvider;
import com.ems.equipment.spi.EquipmentActiveOrderProvider.ActiveOrderInfo;
import com.ems.equipment.vo.ActiveOrderVO;
import com.ems.equipment.vo.EquipmentVO;
import com.ems.equipment.vo.ScanEquipmentVO;
import com.ems.equipment.vo.ScanVO;
import com.ems.system.service.DepartmentService;
import com.ems.system.vo.DepartmentVO;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T15/T16/T17 设备台账：CRUD、编码生成、二维码、数据范围、状态操作与扫码。
 */
@Service
public class EquipmentService {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String ACTIVE_ORDER_BLOCK_TEMPLATE = "该设备有未关闭工单 %s，请先关闭或取消工单";

    private final EqEquipmentMapper equipmentMapper;
    private final EqLocationMapper locationMapper;
    private final EqCategoryMapper categoryMapper;
    private final DepartmentService departmentService;
    private final NoGenerator noGenerator;
    private final QrCodeService qrCodeService;
    private final ObjectProvider<EquipmentActiveOrderProvider> activeOrderProviders;
    private final ApplicationEventPublisher eventPublisher;

    public EquipmentService(EqEquipmentMapper equipmentMapper, EqLocationMapper locationMapper,
                            EqCategoryMapper categoryMapper, DepartmentService departmentService,
                            NoGenerator noGenerator, QrCodeService qrCodeService,
                            ObjectProvider<EquipmentActiveOrderProvider> activeOrderProviders,
                            ApplicationEventPublisher eventPublisher) {
        this.equipmentMapper = equipmentMapper;
        this.locationMapper = locationMapper;
        this.categoryMapper = categoryMapper;
        this.departmentService = departmentService;
        this.noGenerator = noGenerator;
        this.qrCodeService = qrCodeService;
        this.activeOrderProviders = activeOrderProviders;
        this.eventPublisher = eventPublisher;
    }

    public PageResult<EquipmentVO> page(UserContext user, int pageNum, int pageSize, String keyword,
                                        Long deptId, Long categoryId, Long locationId, EquipmentStatus status) {
        int safePageNum = Math.max(pageNum, 1);
        int safePageSize = pageSize <= 0 ? 10 : Math.min(pageSize, 100);
        LambdaQueryWrapper<EqEquipment> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(EqEquipment::getCode, kw).or().like(EqEquipment::getName, kw));
        }
        if (user != null && (user.getRole() == Role.OPERATOR || user.getRole() == Role.PRODUCTION_SUPERVISOR)) {
            Long ownDept = user.getDeptId();
            if (ownDept == null) {
                wrapper.eq(EqEquipment::getDeptId, -1L);
            } else {
                wrapper.eq(EqEquipment::getDeptId, ownDept);
            }
        } else if (deptId != null) {
            wrapper.eq(EqEquipment::getDeptId, deptId);
        }
        if (categoryId != null) {
            wrapper.eq(EqEquipment::getCategoryId, categoryId);
        }
        if (locationId != null) {
            wrapper.in(EqEquipment::getLocationId, collectSubtree(locationId));
        }
        if (status != null) {
            wrapper.eq(EqEquipment::getStatus, status.name());
        }
        wrapper.orderByDesc(EqEquipment::getId);
        Page<EqEquipment> page = equipmentMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        Snapshot snapshot = snapshot();
        List<EquipmentVO> list = page.getRecords().stream()
                .map(eq -> toVO(eq, snapshot, false))
                .toList();
        return PageResult.of(list, page.getTotal(), safePageNum, safePageSize);
    }

    public EquipmentVO get(Long id, UserContext user) {
        EqEquipment equipment = requireEquipment(id);
        assertDeptScope(equipment, user);
        return toVO(equipment, snapshot(), true);
    }

    public EquipmentVO detail(Long id) {
        return toVO(requireEquipment(id), snapshot(), true);
    }

    @Transactional
    public EquipmentVO create(EquipmentRequest request) {
        EqCategory category = validateCategory(request.categoryId());
        EqLocation location = validateLocation(request.locationId());

        EqEquipment equipment = new EqEquipment();
        equipment.setName(request.name().trim());
        equipment.setCategoryId(category.getId());
        equipment.setLocationId(location.getId());
        equipment.setDeptId(location.getParentId());
        equipment.setModel(request.model());
        equipment.setManufacturer(request.manufacturer());
        equipment.setPurchaseDate(request.purchaseDate());
        equipment.setRemark(request.remark());
        equipment.setStatus(EquipmentStatus.RUNNING.name());
        equipment.setManualMaintenance(0);
        equipment.setDeleted(0);

        String prefix = "EQ-" + category.getCode();
        noGenerator.nextSequence(prefix, equipmentMapper::selectMaxCodeByPrefix, code -> {
            equipment.setCode(code);
            equipmentMapper.insert(equipment);
            return equipment;
        });

        String qrUrl = qrCodeService.saveQrImage(equipment.getCode());
        EqEquipment qrUpdate = new EqEquipment();
        qrUpdate.setId(equipment.getId());
        qrUpdate.setQrCodeUrl(qrUrl);
        equipmentMapper.updateById(qrUpdate);
        return detail(equipment.getId());
    }

    @Transactional
    public EquipmentVO update(Long id, EquipmentRequest request) {
        requireEquipment(id);
        EqCategory category = validateCategory(request.categoryId());
        EqLocation location = validateLocation(request.locationId());
        LambdaUpdateWrapper<EqEquipment> wrapper = new LambdaUpdateWrapper<EqEquipment>()
                .eq(EqEquipment::getId, id)
                .eq(EqEquipment::getDeleted, 0)
                .set(EqEquipment::getName, request.name().trim())
                .set(EqEquipment::getCategoryId, category.getId())
                .set(EqEquipment::getLocationId, location.getId())
                .set(EqEquipment::getDeptId, location.getParentId())
                .set(EqEquipment::getModel, request.model())
                .set(EqEquipment::getManufacturer, request.manufacturer())
                .set(EqEquipment::getPurchaseDate, request.purchaseDate())
                .set(EqEquipment::getRemark, request.remark());
        equipmentMapper.update(null, wrapper);
        return detail(id);
    }

    @Transactional
    public void delete(Long id) {
        requireEquipment(id);
        Optional<ActiveOrderInfo> active = activeOrder(id);
        if (active.isPresent()) {
            throw BizException.badRequest(String.format(ACTIVE_ORDER_BLOCK_TEMPLATE, active.get().orderNo()));
        }
        equipmentMapper.deleteById(id);
    }

    @Transactional
    public EquipmentVO changeStatus(Long id, EquipmentStatusRequest request) {
        EqEquipment equipment = equipmentMapper.selectByIdForUpdate(id);
        if (equipment == null) {
            throw BizException.notFound("设备不存在");
        }
        EquipmentStatus current = EquipmentStatus.valueOf(equipment.getStatus());
        EquipmentStatus target = request.targetStatus();
        if (target == null) {
            throw BizException.badRequest("目标状态不能为空");
        }
        switch (target) {
            case STOPPED -> {
                if (current == EquipmentStatus.STOPPED) {
                    throw BizException.badRequest("设备已处于停用状态");
                }
                if (current == EquipmentStatus.SCRAPPED) {
                    throw BizException.badRequest("报废设备不可停用");
                }
                rejectIfActive(id);
                updateStatus(id, target);
            }
            case SCRAPPED -> {
                if (current == EquipmentStatus.SCRAPPED) {
                    throw BizException.badRequest("设备已报废，不可重复操作");
                }
                rejectIfActive(id);
                updateStatus(id, target);
            }
            case RUNNING -> {
                if (current == EquipmentStatus.RUNNING) {
                    throw BizException.badRequest("设备已处于运行中");
                }
                if (current == EquipmentStatus.SCRAPPED) {
                    throw BizException.badRequest("报废设备不可恢复");
                }
                boolean manual = Integer.valueOf(1).equals(equipment.getManualMaintenance());
                boolean recoverable = current == EquipmentStatus.STOPPED
                        || (current == EquipmentStatus.MAINTENANCE && manual);
                if (!recoverable) {
                    throw BizException.badRequest("当前设备状态不允许恢复运行，仅停用设备或待恢复确认的维修中设备可恢复");
                }
                rejectIfActive(id);
                equipmentMapper.update(null, new LambdaUpdateWrapper<EqEquipment>()
                        .eq(EqEquipment::getId, id)
                        .eq(EqEquipment::getDeleted, 0)
                        .set(EqEquipment::getStatus, EquipmentStatus.RUNNING.name())
                        .set(EqEquipment::getManualMaintenance, 0));
            }
            case MAINTENANCE -> throw BizException.badRequest("设备状态由工单事件驱动，不可手动设置为维修中");
            default -> throw BizException.badRequest("不支持的目标状态");
        }
        EquipmentStatus newStatus = EquipmentStatus.valueOf(equipmentMapper.selectById(id).getStatus());
        if (newStatus != current) {
            eventPublisher.publishEvent(new EquipmentStatusChangedEvent(id, current, newStatus));
        }
        return detail(id);
    }

    public ScanVO scan(String code, UserContext user) {
        if (!StringUtils.hasText(code)) {
            throw BizException.badRequest("设备编码不能为空");
        }
        EqEquipment equipment = equipmentMapper.selectOne(new LambdaQueryWrapper<EqEquipment>()
                .eq(EqEquipment::getCode, code.trim()));
        if (equipment == null) {
            throw BizException.notFound("设备不存在");
        }
        assertDeptScope(equipment, user);
        Snapshot snapshot = snapshot();
        EqCategory category = snapshot.categories().get(equipment.getCategoryId());
        EquipmentStatus status = EquipmentStatus.valueOf(equipment.getStatus());
        ScanEquipmentVO summary = new ScanEquipmentVO(equipment.getId(), equipment.getCode(), equipment.getName(),
                category == null ? null : category.getName(),
                locationPath(equipment.getLocationId(), snapshot.locations()),
                equipment.getDeptId(), status.name(), status.getLabel());
        return new ScanVO(summary, activeOrderVO(equipment.getId()));
    }

    public byte[] qrPng(Long id, UserContext user) {
        EqEquipment equipment = requireEquipment(id);
        assertDeptScope(equipment, user);
        return qrCodeService.generatePng(qrCodeService.buildContent(equipment.getCode()));
    }

    /**
     * 统一设备数据范围校验：生产操作员与生产主管仅可访问本车间设备；
     * ADMIN（统一权限层全放行）、设备管理员、维修人员不受车间范围限制。
     */
    private void assertDeptScope(EqEquipment equipment, UserContext user) {
        if (user == null) {
            return;
        }
        Role role = user.getRole();
        if ((role == Role.OPERATOR || role == Role.PRODUCTION_SUPERVISOR)
                && !Objects.equals(equipment.getDeptId(), user.getDeptId())) {
            throw BizException.forbidden("无权访问其他车间的设备");
        }
    }

    private void rejectIfActive(Long equipmentId) {
        Optional<ActiveOrderInfo> active = activeOrder(equipmentId);
        if (active.isPresent()) {
            throw BizException.badRequest(String.format(ACTIVE_ORDER_BLOCK_TEMPLATE, active.get().orderNo()));
        }
    }

    private void updateStatus(Long id, EquipmentStatus target) {
        EqEquipment update = new EqEquipment();
        update.setId(id);
        update.setStatus(target.name());
        equipmentMapper.updateById(update);
    }

    private EqCategory validateCategory(Long categoryId) {
        EqCategory category = categoryMapper.selectById(categoryId);
        if (category == null) {
            throw BizException.badRequest("设备分类不存在");
        }
        return category;
    }

    private EqLocation validateLocation(Long locationId) {
        EqLocation location = locationMapper.selectById(locationId);
        if (location == null) {
            throw BizException.badRequest("位置不存在");
        }
        if (!Integer.valueOf(3).equals(location.getLevel())) {
            throw BizException.badRequest("设备只能挂在产线（三级位置）下");
        }
        return location;
    }

    private EqEquipment requireEquipment(Long id) {
        EqEquipment equipment = equipmentMapper.selectById(id);
        if (equipment == null) {
            throw BizException.notFound("设备不存在");
        }
        return equipment;
    }

    private Optional<ActiveOrderInfo> activeOrder(Long equipmentId) {
        EquipmentActiveOrderProvider provider = activeOrderProviders.getIfAvailable();
        return provider == null ? Optional.empty() : provider.findActiveByEquipment(equipmentId);
    }

    private ActiveOrderVO activeOrderVO(Long equipmentId) {
        return activeOrder(equipmentId).map(info -> new ActiveOrderVO(
                info.id(), info.orderNo(),
                info.status() == null ? null : info.status().name(),
                info.status() == null ? null : info.status().getLabel(),
                info.priority() == null ? null : info.priority().name(),
                info.priority() == null ? null : info.priority().getLabel(),
                info.reporterName(), info.faultDesc(),
                info.createdAt() == null ? null : info.createdAt().format(DATE_TIME),
                info.assigneeName())).orElse(null);
    }

    private Snapshot snapshot() {
        Map<Long, EqLocation> locations = locationMapper.selectList(null).stream()
                .collect(Collectors.toMap(EqLocation::getId, Function.identity(), (a, b) -> a));
        Map<Long, EqCategory> categories = categoryMapper.selectList(null).stream()
                .collect(Collectors.toMap(EqCategory::getId, Function.identity(), (a, b) -> a));
        Map<Long, String> deptNames = departmentService.list().stream()
                .collect(Collectors.toMap(DepartmentVO::id, DepartmentVO::name, (a, b) -> a));
        return new Snapshot(locations, categories, deptNames);
    }

    private EquipmentVO toVO(EqEquipment equipment, Snapshot snapshot, boolean withActiveOrder) {
        EqCategory category = snapshot.categories().get(equipment.getCategoryId());
        EqLocation location = snapshot.locations().get(equipment.getLocationId());
        String deptName = snapshot.deptNames().get(equipment.getDeptId());
        if (deptName == null && location != null) {
            EqLocation parent = snapshot.locations().get(location.getParentId());
            deptName = parent == null ? null : parent.getName();
        }
        EquipmentStatus status = EquipmentStatus.valueOf(equipment.getStatus());
        return new EquipmentVO(equipment.getId(), equipment.getCode(), equipment.getName(),
                equipment.getCategoryId(), category == null ? null : category.getName(),
                equipment.getLocationId(), locationPath(equipment.getLocationId(), snapshot.locations()),
                equipment.getDeptId(), deptName, equipment.getModel(), equipment.getManufacturer(),
                equipment.getPurchaseDate(), status.name(), status.getLabel(),
                Integer.valueOf(1).equals(equipment.getManualMaintenance()),
                equipment.getQrCodeUrl(), equipment.getRemark(), equipment.getCreatedAt(),
                withActiveOrder ? activeOrderVO(equipment.getId()) : null);
    }

    private String locationPath(Long locationId, Map<Long, EqLocation> locations) {
        List<String> names = new ArrayList<>();
        Set<Long> visited = new LinkedHashSet<>();
        Long cursor = locationId;
        while (cursor != null && cursor != 0L && visited.add(cursor)) {
            EqLocation node = locations.get(cursor);
            if (node == null) {
                break;
            }
            names.add(0, node.getName());
            cursor = node.getParentId();
        }
        return String.join(" / ", names);
    }

    /** 位置节点自身及其全部下级位置 ID（用于按厂区/车间节点筛选设备） */
    private Set<Long> collectSubtree(Long rootId) {
        List<EqLocation> all = locationMapper.selectList(null);
        Map<Long, List<EqLocation>> byParent = new HashMap<>();
        for (EqLocation location : all) {
            byParent.computeIfAbsent(location.getParentId(), k -> new ArrayList<>()).add(location);
        }
        Set<Long> result = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (result.add(current)) {
                for (EqLocation child : byParent.getOrDefault(current, List.of())) {
                    queue.add(child.getId());
                }
            }
        }
        return result;
    }

    private record Snapshot(Map<Long, EqLocation> locations, Map<Long, EqCategory> categories,
                            Map<Long, String> deptNames) {
    }
}
