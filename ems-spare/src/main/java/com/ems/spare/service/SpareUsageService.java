package com.ems.spare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.Role;
import com.ems.common.enums.StockChangeType;
import com.ems.common.security.UserContext;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.spare.dto.UsageCreateRequest;
import com.ems.spare.dto.UsageQuery;
import com.ems.spare.entity.SpPart;
import com.ems.spare.entity.SpUsage;
import com.ems.spare.mapper.SpPartMapper;
import com.ems.spare.mapper.SpUsageMapper;
import com.ems.spare.spi.SpareWorkOrderGateway;
import com.ems.spare.spi.WorkOrderUsageInfo;
import com.ems.spare.vo.UsageResultVO;
import com.ems.spare.vo.UsageVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T35 备件领用：条件更新原子扣减（唯一库存出口）+ 领用记录 + 领用流水。
 */
@Service
public class SpareUsageService {

    private final SpPartMapper partMapper;
    private final SpUsageMapper usageMapper;
    private final PartService partService;
    private final SpareWorkOrderGateway workOrderGateway;
    private final SysUserMapper userMapper;

    public SpareUsageService(SpPartMapper partMapper, SpUsageMapper usageMapper, PartService partService,
                             SpareWorkOrderGateway workOrderGateway, SysUserMapper userMapper) {
        this.partMapper = partMapper;
        this.usageMapper = usageMapper;
        this.partService = partService;
        this.workOrderGateway = workOrderGateway;
        this.userMapper = userMapper;
    }

    @Transactional
    public UsageResultVO use(UsageCreateRequest request, UserContext user) {
        Integer quantity = request.quantity();
        if (quantity == null || quantity <= 0) {
            throw BizException.badRequest("领用数量必须大于 0");
        }
        workOrderGateway.requireUsableForUsage(request.workOrderId(), user);
        SpPart part = partMapper.selectById(request.partId());
        if (part == null || Integer.valueOf(1).equals(part.getDeleted())) {
            throw BizException.notFound("备件不存在");
        }

        // 唯一库存出口：条件更新原子扣减，库存不足影响行数为 0
        int rows = partMapper.deductStock(part.getId(), quantity);
        if (rows == 0) {
            Integer current = partMapper.selectStock(part.getId());
            if (current == null) {
                throw BizException.notFound("备件不存在");
            }
            throw BizException.badRequest(String.format("库存不足：%s 当前库存 %d，申请数量 %d",
                    part.getName(), current, quantity));
        }
        Integer afterValue = partMapper.selectStock(part.getId());
        int after = afterValue == null ? 0 : afterValue;
        BigDecimal unitPrice = part.getPrice();
        BigDecimal amount = unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);

        LocalDateTime now = LocalDateTime.now();
        SpUsage usage = new SpUsage();
        usage.setWorkOrderId(request.workOrderId());
        usage.setPartId(part.getId());
        usage.setQuantity(quantity);
        usage.setUnitPrice(unitPrice);
        usage.setAmount(amount);
        usage.setUsedBy(user.getUserId());
        usage.setUsedAt(now);
        usage.setCreatedAt(now);
        usageMapper.insert(usage);

        partService.writeLog(part.getId(), StockChangeType.OUT, quantity, after + quantity, after,
                usage.getId(), user.getUserId(), "领用", now);
        return new UsageResultVO(usage.getId(), after, amount);
    }

    public PageResult<UsageVO> page(UsageQuery query, UserContext user) {
        int pageNum = Math.max(query.pageNum(), 1);
        int pageSize = query.pageSize() <= 0 ? 10 : Math.min(query.pageSize(), 100);
        LambdaQueryWrapper<SpUsage> wrapper = new LambdaQueryWrapper<>();
        if (user.getRole() == Role.TECHNICIAN) {
            wrapper.eq(SpUsage::getUsedBy, user.getUserId());
        }
        if (query.workOrderId() != null) {
            wrapper.eq(SpUsage::getWorkOrderId, query.workOrderId());
        }
        if (query.partId() != null) {
            wrapper.eq(SpUsage::getPartId, query.partId());
        }
        if (query.startDate() != null) {
            wrapper.ge(SpUsage::getUsedAt, query.startDate().atStartOfDay());
        }
        if (query.endDate() != null) {
            wrapper.lt(SpUsage::getUsedAt, query.endDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc(SpUsage::getId);
        Page<SpUsage> page = usageMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<UsageVO> list = toVOList(page.getRecords());
        return PageResult.of(list, page.getTotal(), pageNum, pageSize);
    }

    /** 某工单的领用明细（工单详情聚合用，按时间正序） */
    public List<UsageVO> listByWorkOrder(Long workOrderId) {
        List<SpUsage> usages = usageMapper.selectList(new LambdaQueryWrapper<SpUsage>()
                .eq(SpUsage::getWorkOrderId, workOrderId)
                .orderByAsc(SpUsage::getId));
        return toVOList(usages);
    }

    private List<UsageVO> toVOList(List<SpUsage> usages) {
        if (usages.isEmpty()) {
            return List.of();
        }
        Set<Long> partIds = usages.stream().map(SpUsage::getPartId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> userIds = usages.stream().map(SpUsage::getUsedBy).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> orderIds = usages.stream().map(SpUsage::getWorkOrderId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, SpPart> parts = partIds.isEmpty() ? Map.of()
                : partMapper.selectBatchIds(partIds).stream()
                .collect(Collectors.toMap(SpPart::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysUser> users = userIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        Map<Long, WorkOrderUsageInfo> orders = workOrderGateway.lookup(orderIds);
        return usages.stream().map(usage -> {
            SpPart part = parts.get(usage.getPartId());
            SysUser usedBy = usage.getUsedBy() == null ? null : users.get(usage.getUsedBy());
            WorkOrderUsageInfo order = usage.getWorkOrderId() == null ? null
                    : orders.get(usage.getWorkOrderId());
            return new UsageVO(usage.getId(), usage.getWorkOrderId(),
                    order == null ? null : order.orderNo(),
                    order == null ? null : order.equipmentName(),
                    usage.getPartId(), part == null ? null : part.getPartNo(),
                    part == null ? null : part.getName(), part == null ? null : part.getSpec(),
                    part == null ? null : part.getUnit(),
                    usage.getQuantity(), usage.getUnitPrice(), usage.getAmount(),
                    usage.getUsedBy(), usedBy == null ? null : usedBy.getRealName(), usage.getUsedAt());
        }).toList();
    }
}
