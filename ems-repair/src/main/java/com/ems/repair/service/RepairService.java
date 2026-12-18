package com.ems.repair.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.enums.EquipmentStatus;
import com.ems.common.enums.OrderType;
import com.ems.common.enums.Priority;
import com.ems.common.enums.RequestStatus;
import com.ems.common.enums.Role;
import com.ems.common.enums.WorkOrderAction;
import com.ems.common.enums.WorkOrderStatus;
import com.ems.common.security.UserContext;
import com.ems.common.util.NoGenerator;
import com.ems.common.web.BizException;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.service.EquipmentStatusService;
import com.ems.repair.dto.SubmitRepairRequest;
import com.ems.repair.entity.RpEquipmentLock;
import com.ems.repair.entity.RpRequest;
import com.ems.repair.entity.RpWorkOrder;
import com.ems.repair.mapper.RpEquipmentLockMapper;
import com.ems.repair.mapper.RpRequestMapper;
import com.ems.repair.mapper.RpWorkOrderMapper;
import com.ems.repair.vo.SubmitRepairVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * T22 报修提交：同一事务内完成校验 → 建报修单 → 建工单 → 加设备锁 → 设备状态重算 → 自动派工。
 */
@Service
public class RepairService {

    private static final Logger log = LoggerFactory.getLogger(RepairService.class);

    public static final String OCCUPIED_MESSAGE = "该设备已有报修在处理中，您可以提交补充报修";

    private final EqEquipmentMapper equipmentMapper;
    private final RpRequestMapper requestMapper;
    private final RpWorkOrderMapper workOrderMapper;
    private final RpEquipmentLockMapper lockMapper;
    private final EquipmentStatusService equipmentStatusService;
    private final DispatchService dispatchService;
    private final WorkOrderLogService logService;
    private final NoGenerator noGenerator;
    private final SysUserMapper userMapper;
    private final ObjectMapper objectMapper;

    public RepairService(EqEquipmentMapper equipmentMapper, RpRequestMapper requestMapper,
                         RpWorkOrderMapper workOrderMapper, RpEquipmentLockMapper lockMapper,
                         EquipmentStatusService equipmentStatusService, DispatchService dispatchService,
                         WorkOrderLogService logService, NoGenerator noGenerator,
                         SysUserMapper userMapper, ObjectMapper objectMapper) {
        this.equipmentMapper = equipmentMapper;
        this.requestMapper = requestMapper;
        this.workOrderMapper = workOrderMapper;
        this.lockMapper = lockMapper;
        this.equipmentStatusService = equipmentStatusService;
        this.dispatchService = dispatchService;
        this.logService = logService;
        this.noGenerator = noGenerator;
        this.userMapper = userMapper;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public SubmitRepairVO submit(SubmitRepairRequest request, UserContext user) {
        EqEquipment equipment = equipmentMapper.selectById(request.equipmentId());
        if (equipment == null) {
            throw BizException.notFound("设备不存在");
        }
        EquipmentStatus equipmentStatus = EquipmentStatus.valueOf(equipment.getStatus());
        if (equipmentStatus == EquipmentStatus.STOPPED || equipmentStatus == EquipmentStatus.SCRAPPED) {
            throw BizException.badRequest("该设备已停用/报废，无法报修");
        }
        if ((user.getRole() == Role.OPERATOR || user.getRole() == Role.PRODUCTION_SUPERVISOR)
                && !Objects.equals(equipment.getDeptId(), user.getDeptId())) {
            throw BizException.forbidden("无权为其他车间的设备报修");
        }

        // 预检查设备锁：给友好提示（并发场景由主键唯一约束兜底）
        if (lockMapper.selectById(equipment.getId()) != null) {
            RpWorkOrder active = workOrderMapper.selectActiveByEquipment(equipment.getId());
            throw BizException.conflict(OCCUPIED_MESSAGE, conflictData(active));
        }

        LocalDateTime now = LocalDateTime.now();
        Priority priority = request.effectivePriority();
        boolean downtime = request.downtime();
        String photosJson = toPhotosJson(request.photos());

        RpRequest rpRequest = new RpRequest();
        rpRequest.setEquipmentId(equipment.getId());
        rpRequest.setDeptId(equipment.getDeptId());
        rpRequest.setReporterId(user.getUserId());
        rpRequest.setFaultDesc(request.faultDesc().trim());
        rpRequest.setPriority(priority.name());
        rpRequest.setIsDowntime(downtime ? 1 : 0);
        rpRequest.setDowntimeStart(downtime ? now : null);
        rpRequest.setPhotos(photosJson);
        rpRequest.setStatus(RequestStatus.SUBMITTED.name());
        rpRequest.setCreatedAt(now);
        noGenerator.nextDaily("BX", now.toLocalDate(), requestMapper::selectMaxNoByPattern, candidate -> {
            rpRequest.setRequestNo(candidate);
            requestMapper.insert(rpRequest);
            return rpRequest;
        });

        RpWorkOrder order = new RpWorkOrder();
        order.setOrderType(OrderType.FAULT.name());
        order.setRequestId(rpRequest.getId());
        order.setEquipmentId(equipment.getId());
        order.setDeptId(equipment.getDeptId());
        order.setStatus(WorkOrderStatus.PENDING.name());
        order.setPriority(priority.name());
        order.setVersion(0);
        order.setRejectCount(0);
        order.setShortageFlag(0);
        order.setCreatedAt(now);
        noGenerator.nextDaily("GD", now.toLocalDate(), workOrderMapper::selectMaxNoByPattern, candidate -> {
            order.setOrderNo(candidate);
            workOrderMapper.insert(order);
            return order;
        });

        logService.write(order.getId(), WorkOrderAction.CREATE, null, WorkOrderStatus.PENDING,
                user.getUserId(), null);

        // 插入设备锁：主键 equipment_id 唯一，并发兜底
        RpEquipmentLock lock = new RpEquipmentLock();
        lock.setEquipmentId(equipment.getId());
        lock.setWorkOrderId(order.getId());
        lock.setLockedAt(now);
        lock.setLockedBy(user.getUserId());
        try {
            lockMapper.insert(lock);
        } catch (DuplicateKeyException ex) {
            RpWorkOrder active = workOrderMapper.selectActiveByEquipmentLocking(equipment.getId());
            String message = active == null
                    ? "该设备已有报修在处理中，请刷新后重试"
                    : "该设备已有报修在处理中（单号 " + active.getOrderNo() + "），您可以提交补充报修";
            throw BizException.conflict(message, conflictData(active));
        }

        if (downtime) {
            equipmentStatusService.recalc(equipment.getId(), true);
        }

        DispatchService.DispatchOutcome outcome;
        try {
            outcome = dispatchService.autoDispatch(order, now);
        } catch (RuntimeException ex) {
            // 自动派工失败不得导致报修提交失败：嵌套事务已回滚派工动作，保留 PENDING 工单与设备锁
            log.error("自动派工失败，工单保留待派工：{}", order.getOrderNo(), ex);
            order.setStatus(WorkOrderStatus.PENDING.name());
            order.setAssigneeId(null);
            order.setAssignedAt(null);
            if (order.getVersion() != null && order.getVersion() > 0) {
                order.setVersion(order.getVersion() - 1);
            }
            outcome = new DispatchService.DispatchOutcome(WorkOrderStatus.PENDING, null, null);
        }

        WorkOrderStatus finalStatus = WorkOrderStatus.valueOf(order.getStatus());
        return new SubmitRepairVO(rpRequest.getId(), rpRequest.getRequestNo(), order.getId(), order.getOrderNo(),
                finalStatus.name(), finalStatus.getLabel(), outcome.assigneeName());
    }

    public RpRequest findRequest(Long requestId) {
        return requestMapper.selectById(requestId);
    }

    private String toPhotosJson(List<String> photos) {
        if (photos == null || photos.isEmpty()) {
            return null;
        }
        List<String> cleaned = photos.stream().filter(Objects::nonNull).map(String::trim)
                .filter(s -> !s.isEmpty()).toList();
        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(cleaned);
        } catch (JsonProcessingException ex) {
            throw BizException.badRequest("照片参数格式不正确");
        }
    }

    private Map<String, Object> conflictData(RpWorkOrder active) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("conflictType", "EQUIPMENT_OCCUPIED");
        if (active == null) {
            data.put("activeOrderId", null);
            data.put("orderNo", null);
            data.put("status", null);
            data.put("reporterName", null);
            return data;
        }
        data.put("activeOrderId", active.getId());
        data.put("orderNo", active.getOrderNo());
        data.put("status", active.getStatus());
        String reporterName = null;
        if (active.getRequestId() != null) {
            RpRequest rpRequest = requestMapper.selectById(active.getRequestId());
            if (rpRequest != null && rpRequest.getReporterId() != null) {
                SysUser reporter = userMapper.selectById(rpRequest.getReporterId());
                reporterName = reporter == null ? null : reporter.getRealName();
            }
        }
        data.put("reporterName", reporterName);
        return data;
    }
}
