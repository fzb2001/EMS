package com.ems.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ems.common.web.BizException;
import com.ems.equipment.dto.CategoryRequest;
import com.ems.equipment.entity.EqCategory;
import com.ems.equipment.entity.EqEquipment;
import com.ems.equipment.mapper.EqCategoryMapper;
import com.ems.equipment.mapper.EqEquipmentMapper;
import com.ems.equipment.vo.CategoryNodeVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * T14 设备分类树维护：分类编码 2~8 位大写字母数字、创建后不可修改，删除校验子分类与设备引用。
 */
@Service
public class CategoryService {

    private final EqCategoryMapper categoryMapper;
    private final EqEquipmentMapper equipmentMapper;

    public CategoryService(EqCategoryMapper categoryMapper, EqEquipmentMapper equipmentMapper) {
        this.categoryMapper = categoryMapper;
        this.equipmentMapper = equipmentMapper;
    }

    public List<CategoryNodeVO> tree() {
        List<EqCategory> all = categoryMapper.selectList(new LambdaQueryWrapper<EqCategory>()
                .orderByAsc(EqCategory::getSortOrder).orderByAsc(EqCategory::getId));
        Map<Long, List<EqCategory>> byParent = all.stream()
                .collect(Collectors.groupingBy(EqCategory::getParentId, LinkedHashMap::new, Collectors.toList()));
        return toNodes(0L, byParent);
    }

    @Transactional
    public CategoryNodeVO create(CategoryRequest request) {
        String code = request.code().trim();
        if (codeExists(code, null)) {
            throw BizException.conflict("分类编码已存在");
        }
        long parentId = request.parentId() == null ? 0L : request.parentId();
        if (parentId != 0L && categoryMapper.selectById(parentId) == null) {
            throw BizException.badRequest("父级分类不存在");
        }
        EqCategory category = new EqCategory();
        category.setParentId(parentId);
        category.setName(request.name().trim());
        category.setCode(code);
        category.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        categoryMapper.insert(category);
        return toNode(category, List.of());
    }

    @Transactional
    public CategoryNodeVO update(Long id, CategoryRequest request) {
        EqCategory existing = requireCategory(id);
        if (request.code() != null && !request.code().trim().equals(existing.getCode())) {
            throw BizException.badRequest("分类编码不可修改");
        }
        long parentId = request.parentId() == null ? existing.getParentId() : request.parentId();
        if (parentId == id) {
            throw BizException.badRequest("父级分类不能为自身");
        }
        if (parentId != 0L) {
            if (categoryMapper.selectById(parentId) == null) {
                throw BizException.badRequest("父级分类不存在");
            }
            if (isDescendant(parentId, id)) {
                throw BizException.badRequest("父级分类不能为自身下级");
            }
        }
        EqCategory update = new EqCategory();
        update.setId(id);
        update.setParentId(parentId);
        update.setName(request.name().trim());
        if (request.sortOrder() != null) {
            update.setSortOrder(request.sortOrder());
        }
        categoryMapper.updateById(update);
        EqCategory reloaded = categoryMapper.selectById(id);
        return toNode(reloaded, List.of());
    }

    @Transactional
    public void delete(Long id) {
        requireCategory(id);
        boolean hasChildren = categoryMapper.selectCount(new LambdaQueryWrapper<EqCategory>()
                .eq(EqCategory::getParentId, id)) > 0;
        if (hasChildren) {
            throw BizException.badRequest("存在下级分类，无法删除");
        }
        boolean hasEquipments = equipmentMapper.selectCount(new LambdaQueryWrapper<EqEquipment>()
                .eq(EqEquipment::getCategoryId, id)) > 0;
        if (hasEquipments) {
            throw BizException.badRequest("该分类下存在设备，无法删除");
        }
        categoryMapper.deleteById(id);
    }

    public EqCategory requireCategory(Long id) {
        EqCategory category = categoryMapper.selectById(id);
        if (category == null) {
            throw BizException.notFound("分类不存在");
        }
        return category;
    }

    private boolean codeExists(String code, Long excludeId) {
        LambdaQueryWrapper<EqCategory> wrapper = new LambdaQueryWrapper<EqCategory>().eq(EqCategory::getCode, code);
        if (excludeId != null) {
            wrapper.ne(EqCategory::getId, excludeId);
        }
        return categoryMapper.selectCount(wrapper) > 0;
    }

    /** 判断 candidateAncestor 是否位于 nodeId 的下级链中（防止把父级设为自身下级形成环） */
    private boolean isDescendant(Long candidateAncestor, Long nodeId) {
        Set<Long> visited = new HashSet<>();
        Long cursor = candidateAncestor;
        while (cursor != null && cursor != 0L && visited.add(cursor)) {
            if (cursor.equals(nodeId)) {
                return true;
            }
            EqCategory parent = categoryMapper.selectById(cursor);
            cursor = parent == null ? null : parent.getParentId();
        }
        return false;
    }

    private List<CategoryNodeVO> toNodes(Long parentId, Map<Long, List<EqCategory>> byParent) {
        return byParent.getOrDefault(parentId, List.of()).stream()
                .map(cat -> toNode(cat, toNodes(cat.getId(), byParent)))
                .toList();
    }

    private CategoryNodeVO toNode(EqCategory cat, List<CategoryNodeVO> children) {
        return new CategoryNodeVO(cat.getId(), cat.getParentId(), cat.getName(), cat.getCode(),
                cat.getSortOrder(), children);
    }
}
