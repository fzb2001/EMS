<template>
  <div class="cat-card" :class="{ 'cat-card--child': depth > 0 }">
    <div class="cat-card__head">
      <div class="cat-card__icon">
        <el-icon :size="18"><CollectionTag /></el-icon>
      </div>
      <div class="cat-card__title">
        <div class="cat-card__name">{{ node.name }}</div>
        <div class="cat-card__meta">
          <span class="cat-card__code ems-mono">{{ node.code }}</span>
          <span class="cat-card__dot">·</span>
          <span>排序 {{ node.sortOrder }}</span>
        </div>
      </div>
      <div class="cat-card__count">
        <strong>{{ ready ? (counts[node.id] ?? 0) : '—' }}</strong>
        <span>台设备</span>
      </div>
    </div>

    <div class="cat-card__example">
      <span>设备编码示例</span>
      <code>EQ-{{ node.code }}-0001</code>
    </div>

    <div v-if="node.children && node.children.length" class="cat-card__children">
      <CategoryCard
        v-for="child in node.children"
        :key="child.id"
        :node="child"
        :depth="depth + 1"
        :counts="counts"
        :ready="ready"
        :can-manage="canManage"
      />
    </div>

    <div v-if="canManage" class="cat-card__actions">
      <el-button link type="primary" size="small" @click="actions.createChild(node)">新增下级</el-button>
      <el-button link type="primary" size="small" @click="actions.edit(node)">编辑</el-button>
      <el-button link type="danger" size="small" @click="actions.remove(node)">删除</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { inject } from 'vue'
import { CollectionTag } from '@element-plus/icons-vue'
import type { CategoryNode } from '@/types'

defineProps<{
  node: CategoryNode
  depth: number
  counts: Record<number, number>
  ready: boolean
  canManage: boolean
}>()

interface CategoryCardActions {
  createChild: (node: CategoryNode) => void
  edit: (node: CategoryNode) => void
  remove: (node: CategoryNode) => void
}

const actions = inject<CategoryCardActions>('categoryCardActions', {
  createChild: () => undefined,
  edit: () => undefined,
  remove: () => undefined
})
</script>

<style scoped>
.cat-card {
  padding: var(--ems-space-4);
  background-color: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
  box-shadow: var(--ems-shadow-card);
  transition: border-color var(--ems-transition), box-shadow var(--ems-transition);
  min-width: 0;
}

.cat-card:hover {
  border-color: var(--ems-primary-border);
  box-shadow: var(--ems-shadow-hover);
}

.cat-card--child {
  background-color: var(--ems-surface-alt);
  box-shadow: none;
  border-style: dashed;
  padding: var(--ems-space-3);
}

.cat-card__head {
  display: flex;
  align-items: center;
  gap: var(--ems-space-3);
  min-width: 0;
}

.cat-card__icon {
  width: 38px;
  height: 38px;
  flex-shrink: 0;
  border-radius: var(--ems-radius-sm);
  display: flex;
  align-items: center;
  justify-content: center;
  background-color: var(--ems-primary-soft);
  color: var(--ems-primary);
}

.cat-card--child .cat-card__icon {
  width: 30px;
  height: 30px;
  background-color: var(--ems-surface);
}

.cat-card__title {
  flex: 1;
  min-width: 0;
}

.cat-card__name {
  font-size: var(--ems-text-base);
  font-weight: 600;
  color: var(--ems-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cat-card__meta {
  display: flex;
  align-items: center;
  gap: var(--ems-space-2);
  margin-top: 3px;
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
}

.cat-card__code {
  font-weight: 600;
  color: var(--ems-primary);
}

.cat-card__dot {
  color: var(--ems-border);
}

.cat-card__count {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  flex-shrink: 0;
  line-height: 1.2;
}

.cat-card__count strong {
  font-size: var(--ems-text-xl);
  font-weight: 700;
  color: var(--ems-text);
}

.cat-card__count span {
  margin-top: 2px;
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
}

.cat-card__example {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--ems-space-2);
  margin-top: var(--ems-space-3);
  padding: 7px 10px;
  border-radius: var(--ems-radius-sm);
  background-color: var(--ems-surface-alt);
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
}

.cat-card--child .cat-card__example {
  background-color: var(--ems-surface);
}

.cat-card__example code {
  font-family: var(--ems-font-mono);
  color: var(--ems-text-secondary);
  letter-spacing: 0.3px;
}

.cat-card__children {
  display: flex;
  flex-direction: column;
  gap: var(--ems-space-2);
  margin-top: var(--ems-space-3);
  padding-left: var(--ems-space-3);
  border-left: 2px solid var(--ems-primary-border);
}

.cat-card__actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--ems-space-1);
  margin-top: var(--ems-space-3);
  padding-top: var(--ems-space-2);
  border-top: 1px solid var(--ems-border-light);
}

.cat-card__actions .el-button {
  margin: 0;
  padding: 4px 6px;
  font-size: var(--ems-text-xs);
}
</style>
