package com.ems.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ems.common.web.BizException;
import com.ems.common.web.PageResult;
import com.ems.system.dto.DictItemRequest;
import com.ems.system.entity.SysDictItem;
import com.ems.system.mapper.SysDictItemMapper;
import com.ems.system.vo.DictItemVO;
import com.ems.system.vo.DictOptionVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * T10 业务字典 CRUD 与元数据字典读取。
 */
@Service
public class DictService {

    private final SysDictItemMapper dictItemMapper;

    public DictService(SysDictItemMapper dictItemMapper) {
        this.dictItemMapper = dictItemMapper;
    }

    public PageResult<DictItemVO> page(String typeCode, int pageNum, int pageSize) {
        int safePageNum = Math.max(pageNum, 1);
        int safePageSize = pageSize <= 0 ? 10 : Math.min(pageSize, 100);
        LambdaQueryWrapper<SysDictItem> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(typeCode)) {
            wrapper.eq(SysDictItem::getTypeCode, typeCode.trim());
        }
        wrapper.orderByAsc(SysDictItem::getTypeCode).orderByAsc(SysDictItem::getSortOrder).orderByAsc(SysDictItem::getId);
        Page<SysDictItem> page = dictItemMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        return PageResult.of(page.getRecords().stream().map(this::toVO).toList(),
                page.getTotal(), safePageNum, safePageSize);
    }

    @Transactional
    public DictItemVO create(DictItemRequest request) {
        String typeCode = request.typeCode().trim();
        String itemCode = request.itemCode().trim();
        if (exists(typeCode, itemCode, null)) {
            throw BizException.conflict("该字典类型下字典项编码已存在");
        }
        SysDictItem item = new SysDictItem();
        item.setTypeCode(typeCode);
        item.setTypeName(request.typeName().trim());
        item.setItemCode(itemCode);
        item.setItemLabel(request.itemLabel().trim());
        item.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        item.setStatus(request.status() == null ? 1 : request.status());
        item.setRemark(request.remark());
        dictItemMapper.insert(item);
        return get(item.getId());
    }

    @Transactional
    public DictItemVO update(Long id, DictItemRequest request) {
        requireItem(id);
        String typeCode = request.typeCode().trim();
        String itemCode = request.itemCode().trim();
        if (exists(typeCode, itemCode, id)) {
            throw BizException.conflict("该字典类型下字典项编码已存在");
        }
        SysDictItem update = new SysDictItem();
        update.setId(id);
        update.setTypeCode(typeCode);
        update.setTypeName(request.typeName().trim());
        update.setItemCode(itemCode);
        update.setItemLabel(request.itemLabel().trim());
        if (request.sortOrder() != null) {
            update.setSortOrder(request.sortOrder());
        }
        if (request.status() != null) {
            update.setStatus(request.status());
        }
        update.setRemark(request.remark());
        dictItemMapper.updateById(update);
        return get(id);
    }

    @Transactional
    public void delete(Long id) {
        requireItem(id);
        dictItemMapper.deleteById(id);
    }

    public List<DictOptionVO> listEnabled(String typeCode) {
        LambdaQueryWrapper<SysDictItem> wrapper = new LambdaQueryWrapper<SysDictItem>()
                .eq(SysDictItem::getStatus, 1);
        if (StringUtils.hasText(typeCode)) {
            wrapper.eq(SysDictItem::getTypeCode, typeCode.trim());
        }
        wrapper.orderByAsc(SysDictItem::getTypeCode).orderByAsc(SysDictItem::getSortOrder).orderByAsc(SysDictItem::getId);
        return dictItemMapper.selectList(wrapper).stream()
                .map(item -> new DictOptionVO(item.getTypeCode(), item.getTypeName(),
                        item.getItemCode(), item.getItemLabel(), item.getSortOrder()))
                .toList();
    }

    private DictItemVO get(Long id) {
        return toVO(requireItem(id));
    }

    private SysDictItem requireItem(Long id) {
        SysDictItem item = dictItemMapper.selectById(id);
        if (item == null) {
            throw BizException.notFound("字典项不存在");
        }
        return item;
    }

    private boolean exists(String typeCode, String itemCode, Long excludeId) {
        LambdaQueryWrapper<SysDictItem> wrapper = new LambdaQueryWrapper<SysDictItem>()
                .eq(SysDictItem::getTypeCode, typeCode)
                .eq(SysDictItem::getItemCode, itemCode);
        if (excludeId != null) {
            wrapper.ne(SysDictItem::getId, excludeId);
        }
        return dictItemMapper.selectCount(wrapper) > 0;
    }

    private DictItemVO toVO(SysDictItem item) {
        return new DictItemVO(item.getId(), item.getTypeCode(), item.getTypeName(), item.getItemCode(),
                item.getItemLabel(), item.getSortOrder(), item.getStatus(), item.getRemark(), item.getCreatedAt());
    }
}
