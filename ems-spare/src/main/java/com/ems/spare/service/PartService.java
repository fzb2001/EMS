package com.ems.spare.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.enums.StockChangeType;
import com.ems.common.security.UserContext;
import com.ems.common.util.NoGenerator;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.spare.dto.PartCreateRequest;
import com.ems.spare.dto.PartQuery;
import com.ems.spare.dto.PartUpdateRequest;
import com.ems.spare.dto.StockAdjustRequest;
import com.ems.spare.dto.StockLogQuery;
import com.ems.spare.entity.SpPart;
import com.ems.spare.entity.SpStockLog;
import com.ems.spare.entity.SpUsage;
import com.ems.spare.mapper.SpPartMapper;
import com.ems.spare.mapper.SpStockLogMapper;
import com.ems.spare.mapper.SpUsageMapper;
import com.ems.spare.vo.PartVO;
import com.ems.spare.vo.StockAdjustVO;
import com.ems.spare.vo.StockLogVO;
import com.ems.system.entity.SysUser;
import com.ems.system.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T34 备件台账：CRUD、库存调整与流水。库存为 0 或低于安全库存标记低库存（不阻断操作）。
 */
@Service
public class PartService {

    private final SpPartMapper partMapper;
    private final SpStockLogMapper stockLogMapper;
    private final SpUsageMapper usageMapper;
    private final SysUserMapper userMapper;
    private final NoGenerator noGenerator;

    public PartService(SpPartMapper partMapper, SpStockLogMapper stockLogMapper, SpUsageMapper usageMapper,
                       SysUserMapper userMapper, NoGenerator noGenerator) {
        this.partMapper = partMapper;
        this.stockLogMapper = stockLogMapper;
        this.usageMapper = usageMapper;
        this.userMapper = userMapper;
        this.noGenerator = noGenerator;
    }

    public PageResult<PartVO> page(PartQuery query) {
        int pageNum = Math.max(query.pageNum(), 1);
        int pageSize = query.pageSize() <= 0 ? 10 : Math.min(query.pageSize(), 100);
        LambdaQueryWrapper<SpPart> wrapper = new LambdaQueryWrapper<SpPart>().eq(SpPart::getDeleted, 0);
        if (StringUtils.hasText(query.keyword())) {
            String kw = query.keyword().trim();
            wrapper.and(w -> w.like(SpPart::getName, kw).or().like(SpPart::getPartNo, kw)
                    .or().like(SpPart::getSpec, kw));
        }
        if (Boolean.TRUE.equals(query.lowStock())) {
            wrapper.apply("(stock_qty <= safety_stock OR stock_qty = 0)");
        }
        wrapper.orderByDesc(SpPart::getId);
        Page<SpPart> page = partMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<PartVO> list = page.getRecords().stream().map(this::toVO).toList();
        return PageResult.of(list, page.getTotal(), pageNum, pageSize);
    }

    @Transactional
    public PartVO create(PartCreateRequest request, UserContext user) {
        int stockQty = request.stockQty() == null ? 0 : request.stockQty();
        int safetyStock = request.safetyStock() == null ? 0 : request.safetyStock();
        BigDecimal price = request.price() == null ? BigDecimal.ZERO : request.price();
        validateNumbers(price, stockQty, safetyStock);

        LocalDateTime now = LocalDateTime.now();
        SpPart part = new SpPart();
        part.setName(request.name().trim());
        part.setSpec(trimToNull(request.spec()));
        part.setUnit(StringUtils.hasText(request.unit()) ? request.unit().trim() : "个");
        part.setPrice(price);
        part.setStockQty(stockQty);
        part.setSafetyStock(safetyStock);
        part.setDeleted(0);
        part.setCreatedAt(now);
        noGenerator.nextSequence("PJ", partMapper::selectMaxPartNoByPattern, candidate -> {
            part.setPartNo(candidate);
            partMapper.insert(part);
            return part;
        });
        if (stockQty > 0) {
            writeLog(part.getId(), StockChangeType.IN, stockQty, 0, stockQty, null, user.getUserId(), "初始库存", now);
        }
        return toVO(part);
    }

    @Transactional
    public PartVO update(Long id, PartUpdateRequest request) {
        SpPart part = requirePart(id);
        BigDecimal price = request.price() == null ? part.getPrice() : request.price();
        int safetyStock = request.safetyStock() == null ? part.getSafetyStock() : request.safetyStock();
        if (price.signum() < 0) {
            throw BizException.badRequest("单价不能为负");
        }
        if (safetyStock < 0) {
            throw BizException.badRequest("安全库存不能为负");
        }
        partMapper.update(null, new LambdaUpdateWrapper<SpPart>()
                .eq(SpPart::getId, id)
                .eq(SpPart::getDeleted, 0)
                .set(SpPart::getName, request.name().trim())
                .set(SpPart::getSpec, trimToNull(request.spec()))
                .set(SpPart::getUnit, StringUtils.hasText(request.unit()) ? request.unit().trim() : "个")
                .set(SpPart::getPrice, price)
                .set(SpPart::getSafetyStock, safetyStock));
        part.setName(request.name().trim());
        part.setSpec(trimToNull(request.spec()));
        part.setUnit(StringUtils.hasText(request.unit()) ? request.unit().trim() : "个");
        part.setPrice(price);
        part.setSafetyStock(safetyStock);
        return toVO(part);
    }

    @Transactional
    public void delete(Long id) {
        requirePart(id);
        Long usageCount = usageMapper.selectCount(new LambdaQueryWrapper<SpUsage>().eq(SpUsage::getPartId, id));
        if (usageCount != null && usageCount > 0) {
            throw BizException.badRequest("该备件存在领用记录，无法删除");
        }
        partMapper.update(null, new LambdaUpdateWrapper<SpPart>()
                .eq(SpPart::getId, id)
                .set(SpPart::getDeleted, 1));
    }

    @Transactional
    public StockAdjustVO adjustStock(Long id, StockAdjustRequest request, UserContext user) {
        SpPart part = requirePart(id);
        StockChangeType changeType;
        try {
            changeType = StockChangeType.valueOf(request.changeType().trim());
        } catch (IllegalArgumentException ex) {
            throw BizException.badRequest("调整类型仅支持入库或调整");
        }
        if (changeType == StockChangeType.OUT) {
            throw BizException.badRequest("调整类型仅支持入库或调整");
        }
        int quantity = request.quantity();
        if (changeType == StockChangeType.IN && quantity <= 0) {
            throw BizException.badRequest("入库数量必须大于 0");
        }
        if (changeType == StockChangeType.ADJUST && quantity == 0) {
            throw BizException.badRequest("调整数量不能为 0");
        }
        LocalDateTime now = LocalDateTime.now();
        int delta = quantity;
        int rows = partMapper.adjustStock(id, delta);
        if (rows == 0) {
            Integer current = partMapper.selectStock(id);
            if (current == null) {
                throw BizException.notFound("备件不存在");
            }
            throw BizException.badRequest(String.format("库存不足：%s 当前库存 %d，调整数量 %d",
                    part.getName(), current, delta));
        }
        Integer after = partMapper.selectStock(id);
        int afterQty = after == null ? 0 : after;
        int beforeQty = afterQty - delta;
        writeLog(id, changeType, Math.abs(delta), beforeQty, afterQty, null, user.getUserId(),
                request.remark().trim(), now);
        return new StockAdjustVO(id, afterQty);
    }

    public PageResult<StockLogVO> partLogs(Long partId, int pageNum, int pageSize) {
        SpPart part = partMapper.selectById(partId);
        if (part == null) {
            throw BizException.notFound("备件不存在");
        }
        return queryLogs(new StockLogQuery(pageNum, pageSize, partId, null, null, null));
    }

    public PageResult<StockLogVO> queryLogs(StockLogQuery query) {
        int pageNum = Math.max(query.pageNum(), 1);
        int pageSize = query.pageSize() <= 0 ? 10 : Math.min(query.pageSize(), 100);
        LambdaQueryWrapper<SpStockLog> wrapper = new LambdaQueryWrapper<>();
        if (query.partId() != null) {
            wrapper.eq(SpStockLog::getPartId, query.partId());
        }
        if (query.changeType() != null) {
            wrapper.eq(SpStockLog::getChangeType, query.changeType().name());
        }
        if (query.startDate() != null) {
            wrapper.ge(SpStockLog::getCreatedAt, query.startDate().atStartOfDay());
        }
        if (query.endDate() != null) {
            wrapper.lt(SpStockLog::getCreatedAt, query.endDate().plusDays(1).atStartOfDay());
        }
        wrapper.orderByDesc(SpStockLog::getId);
        Page<SpStockLog> page = stockLogMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<StockLogVO> list = toLogVOs(page.getRecords());
        return PageResult.of(list, page.getTotal(), pageNum, pageSize);
    }

    public SpPart requirePart(Long id) {
        SpPart part = partMapper.selectById(id);
        if (part == null || Integer.valueOf(1).equals(part.getDeleted())) {
            throw BizException.notFound("备件不存在");
        }
        return part;
    }

    public void writeLog(Long partId, StockChangeType changeType, int quantity, int beforeQty, int afterQty,
                         Long refId, Long operatorId, String remark, LocalDateTime createdAt) {
        SpStockLog log = new SpStockLog();
        log.setPartId(partId);
        log.setChangeType(changeType.name());
        log.setQuantity(quantity);
        log.setBeforeQty(beforeQty);
        log.setAfterQty(afterQty);
        log.setRefId(refId);
        log.setOperatorId(operatorId == null ? 0L : operatorId);
        log.setRemark(remark);
        log.setCreatedAt(createdAt == null ? LocalDateTime.now() : createdAt);
        stockLogMapper.insert(log);
    }

    private void validateNumbers(BigDecimal price, int stockQty, int safetyStock) {
        if (price.signum() < 0) {
            throw BizException.badRequest("单价不能为负");
        }
        if (stockQty < 0) {
            throw BizException.badRequest("库存数量不能为负");
        }
        if (safetyStock < 0) {
            throw BizException.badRequest("安全库存不能为负");
        }
    }

    private List<StockLogVO> toLogVOs(List<SpStockLog> logs) {
        if (logs.isEmpty()) {
            return List.of();
        }
        Set<Long> partIds = logs.stream().map(SpStockLog::getPartId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> operatorIds = logs.stream().map(SpStockLog::getOperatorId)
                .filter(id -> id != null && id > 0).collect(Collectors.toSet());
        Map<Long, SpPart> parts = partIds.isEmpty() ? Map.of()
                : partMapper.selectBatchIds(partIds).stream()
                .collect(Collectors.toMap(SpPart::getId, Function.identity(), (a, b) -> a));
        Map<Long, SysUser> operators = operatorIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(operatorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));
        return logs.stream().map(log -> {
            SpPart part = parts.get(log.getPartId());
            SysUser operator = log.getOperatorId() == null ? null : operators.get(log.getOperatorId());
            String label;
            try {
                label = StockChangeType.valueOf(log.getChangeType()).getLabel();
            } catch (IllegalArgumentException ex) {
                label = log.getChangeType();
            }
            return new StockLogVO(log.getId(), log.getPartId(),
                    part == null ? null : part.getPartNo(), part == null ? null : part.getName(),
                    log.getChangeType(), label, log.getQuantity(), log.getBeforeQty(), log.getAfterQty(),
                    log.getRefId(), log.getOperatorId(),
                    operator != null ? operator.getRealName()
                            : (log.getOperatorId() != null && log.getOperatorId() == 0L ? "系统" : null),
                    log.getRemark(), log.getCreatedAt());
        }).toList();
    }

    private PartVO toVO(SpPart part) {
        int stock = part.getStockQty() == null ? 0 : part.getStockQty();
        int safety = part.getSafetyStock() == null ? 0 : part.getSafetyStock();
        return new PartVO(part.getId(), part.getPartNo(), part.getName(), part.getSpec(), part.getUnit(),
                part.getPrice(), stock, safety, stock == 0 || stock <= safety, part.getCreatedAt());
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
