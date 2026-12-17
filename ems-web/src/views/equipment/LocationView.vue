<template>
  <div class="page-container">
    <PageHeader
      title="位置管理"
      description="三级位置：厂区 → 车间 → 产线；设备只能挂在产线节点下"
    >
      <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreateRoot">新增厂区</el-button>
    </PageHeader>

    <el-alert
      v-if="!canManage"
      class="readonly-tip"
      type="info"
      :closable="false"
      show-icon
      title="管理员为只读视图，位置树维护由设备管理员操作。"
    />

    <div class="tree-toolbar">
      <div class="level-legend">
        <span class="level-legend__item">
          <span class="level-legend__icon level-legend__icon--l1"><el-icon :size="13"><OfficeBuilding /></el-icon></span>
          厂区
        </span>
        <span class="level-legend__item">
          <span class="level-legend__icon level-legend__icon--l2"><el-icon :size="13"><HomeFilled /></el-icon></span>
          车间
        </span>
        <span class="level-legend__item">
          <span class="level-legend__icon level-legend__icon--l3"><el-icon :size="13"><Connection /></el-icon></span>
          产线
        </span>
      </div>
      <div class="tree-toolbar__actions">
        <el-button link type="primary" size="small" @click="setAllExpanded(true)">展开全部</el-button>
        <el-button link type="primary" size="small" @click="setAllExpanded(false)">收起全部</el-button>
      </div>
    </div>

    <el-card shadow="never" class="tree-card">
      <div v-loading="loading" class="tree-wrap">
        <el-tree
          v-if="tree.length > 0"
          ref="treeRef"
          :data="tree"
          node-key="id"
          default-expand-all
          :expand-on-click-node="false"
          :indent="14"
          :props="{ label: 'name', children: 'children' }"
          class="location-tree"
        >
          <template #default="{ data }">
            <div class="loc-node">
              <span class="loc-node__icon" :class="`loc-node__icon--l${data.level}`">
                <el-icon :size="14">
                  <OfficeBuilding v-if="data.level === 1" />
                  <HomeFilled v-else-if="data.level === 2" />
                  <Connection v-else />
                </el-icon>
              </span>
              <span class="loc-node__name">{{ data.name }}</span>
              <span class="loc-node__code ems-mono">{{ data.code }}</span>
              <span class="loc-node__level" :class="`loc-node__level--l${data.level}`">
                {{ levelLabel(data.level) }}
              </span>
              <span v-if="data.children && data.children.length" class="loc-node__count">
                {{ data.children.length }} 个下级
              </span>
              <span v-if="canManage" class="loc-node__actions">
                <el-button v-if="data.level < 3" link type="primary" size="small" @click.stop="openCreateChild(data as LocationNode)">
                  新增下级
                </el-button>
                <el-button link type="primary" size="small" @click.stop="openEdit(data as LocationNode)">编辑</el-button>
                <el-button link type="danger" size="small" @click.stop="onDelete(data as LocationNode)">删除</el-button>
              </span>
            </div>
          </template>
        </el-tree>
        <el-empty v-else-if="!loading" description="暂无位置数据，请先新增厂区" :image-size="90" />
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.mode === 'create' ? '新增位置' : '编辑位置'" width="480px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="上级位置">
          <el-input :model-value="form.parentLabel" disabled />
        </el-form-item>
        <el-form-item label="位置名称" prop="name">
          <el-input v-model="form.name" maxlength="64" placeholder="如：一号厂区 / 一车间 / 精密加工线" />
        </el-form-item>
        <el-form-item v-if="form.mode === 'create'" label="位置编码" prop="code">
          <el-input v-model="form.code" maxlength="32" placeholder="全厂唯一编码，如：PLANT01" />
        </el-form-item>
        <el-form-item v-else label="位置编码">
          <el-input :model-value="form.code" disabled />
        </el-form-item>
        <el-form-item label="排序" prop="sortOrder">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="onSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Connection, HomeFilled, OfficeBuilding, Plus } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import { createLocation, deleteLocation, fetchLocationTree, updateLocation } from '@/api/equipment'
import { useAuthStore } from '@/stores/auth'
import type { LocationNode, LocationPayload } from '@/types'

const auth = useAuthStore()
const canManage = computed(() => auth.user?.role === 'EQUIP_MANAGER')

const loading = ref(false)
const tree = ref<LocationNode[]>([])
const treeRef = ref<{ store?: { nodesMap?: Record<string, { expanded: boolean }> } }>()
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  mode: 'create' as 'create' | 'edit',
  id: 0,
  parentId: 0,
  parentLabel: '顶级（厂区）',
  name: '',
  code: '',
  sortOrder: 0
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入位置名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入位置编码', trigger: 'blur' }]
}

const LEVEL_LABELS: Record<number, string> = { 1: '厂区', 2: '车间', 3: '产线' }

function levelLabel(level: number): string {
  return LEVEL_LABELS[level] ?? `L${level}`
}

function setAllExpanded(expanded: boolean) {
  const nodesMap = treeRef.value?.store?.nodesMap
  if (!nodesMap) {
    return
  }
  Object.values(nodesMap).forEach((node) => {
    node.expanded = expanded
  })
}

async function loadTree() {
  loading.value = true
  try {
    tree.value = await fetchLocationTree()
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

function openDialogReset() {
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openCreateRoot() {
  form.mode = 'create'
  form.id = 0
  form.parentId = 0
  form.parentLabel = '顶级（厂区）'
  form.name = ''
  form.code = ''
  form.sortOrder = 0
  openDialogReset()
}

function openCreateChild(parent: LocationNode) {
  form.mode = 'create'
  form.id = 0
  form.parentId = parent.id
  form.parentLabel = `${parent.name}（${levelLabel(parent.level)}）`
  form.name = ''
  form.code = ''
  form.sortOrder = 0
  openDialogReset()
}

function openEdit(node: LocationNode) {
  form.mode = 'edit'
  form.id = node.id
  form.parentId = node.parentId
  form.parentLabel = levelLabel(node.level)
  form.name = node.name
  form.code = node.code
  form.sortOrder = node.sortOrder
  openDialogReset()
}

async function onSubmit() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  submitting.value = true
  try {
    if (form.mode === 'create') {
      const payload: LocationPayload = {
        parentId: form.parentId,
        name: form.name.trim(),
        code: form.code.trim(),
        sortOrder: form.sortOrder
      }
      await createLocation(payload)
      ElMessage.success('位置创建成功')
    } else {
      await updateLocation(form.id, { name: form.name.trim(), sortOrder: form.sortOrder })
      ElMessage.success('位置已更新')
    }
    dialogVisible.value = false
    await loadTree()
  } catch {
    // 保留弹窗与输入
  } finally {
    submitting.value = false
  }
}

async function onDelete(node: LocationNode) {
  try {
    await ElMessageBox.confirm(
      `确认删除位置「${node.name}」吗？存在下级位置或设备引用时将被拒绝。`,
      '删除位置',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteLocation(node.id)
    ElMessage.success('位置已删除')
    await loadTree()
  } catch {
    // 引用保护提示由拦截器弹出
  }
}

onMounted(loadTree)
</script>

<style scoped>
.readonly-tip {
  margin-bottom: var(--ems-space-4);
}

.tree-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--ems-space-4);
  margin-bottom: var(--ems-space-4);
  padding: var(--ems-space-3) var(--ems-space-5);
  background-color: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
  box-shadow: var(--ems-shadow-card);
}

.level-legend {
  display: flex;
  align-items: center;
  gap: var(--ems-space-6);
}

.level-legend__item {
  display: inline-flex;
  align-items: center;
  gap: var(--ems-space-2);
  font-size: var(--ems-text-sm);
  color: var(--ems-text-secondary);
}

.level-legend__icon {
  width: 22px;
  height: 22px;
  border-radius: var(--ems-radius-xs);
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.level-legend__icon--l1 {
  background-color: var(--ems-primary-soft);
  color: var(--ems-primary);
}

.level-legend__icon--l2 {
  background-color: var(--ems-success-soft);
  color: var(--ems-success);
}

.level-legend__icon--l3 {
  background-color: var(--ems-warning-soft);
  color: var(--ems-warning);
}

.tree-toolbar__actions {
  display: flex;
  align-items: center;
  gap: var(--ems-space-1);
}

.tree-card :deep(.el-card__body) {
  padding: var(--ems-space-3) var(--ems-space-4);
}

.tree-wrap {
  min-height: 260px;
}

.location-tree :deep(.el-tree-node__content) {
  height: 44px;
  margin: 2px 0;
  padding-right: var(--ems-space-3);
  border: 1px solid transparent;
}

.location-tree :deep(.el-tree-node__content:hover) {
  background-color: var(--ems-surface-hover);
  border-color: var(--ems-border-light);
}

.location-tree :deep(.el-tree-node__children) {
  margin-left: 18px;
  border-left: 1px dashed var(--ems-border);
}

.loc-node {
  display: flex;
  align-items: center;
  gap: var(--ems-space-3);
  flex: 1;
  min-width: 0;
  padding-right: var(--ems-space-2);
}

.loc-node__icon {
  width: 26px;
  height: 26px;
  flex-shrink: 0;
  border-radius: var(--ems-radius-xs);
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.loc-node__icon--l1 {
  background-color: var(--ems-primary-soft);
  color: var(--ems-primary);
}

.loc-node__icon--l2 {
  background-color: var(--ems-success-soft);
  color: var(--ems-success);
}

.loc-node__icon--l3 {
  background-color: var(--ems-warning-soft);
  color: var(--ems-warning);
}

.loc-node__name {
  font-size: var(--ems-text-base);
  font-weight: 600;
  color: var(--ems-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.loc-node__code {
  padding: 1px 8px;
  border-radius: var(--ems-radius-xs);
  background-color: var(--ems-surface-alt);
  border: 1px solid var(--ems-border-light);
  font-size: var(--ems-text-xs);
  color: var(--ems-text-secondary);
  flex-shrink: 0;
}

.loc-node__level {
  padding: 1px 8px;
  border-radius: var(--ems-radius-pill);
  font-size: var(--ems-text-xs);
  font-weight: 500;
  line-height: 18px;
  flex-shrink: 0;
}

.loc-node__level--l1 {
  color: var(--ems-primary);
  background-color: var(--ems-primary-soft);
}

.loc-node__level--l2 {
  color: var(--ems-success);
  background-color: var(--ems-success-soft);
}

.loc-node__level--l3 {
  color: var(--ems-warning);
  background-color: var(--ems-warning-soft);
}

.loc-node__count {
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
  flex-shrink: 0;
}

.loc-node__actions {
  display: flex;
  align-items: center;
  gap: var(--ems-space-1);
  margin-left: auto;
  flex-shrink: 0;
  opacity: 0;
  transition: opacity var(--ems-transition);
}

.location-tree :deep(.el-tree-node__content:hover .loc-node__actions) {
  opacity: 1;
}

.loc-node__actions .el-button {
  margin: 0;
  padding: 4px 6px;
  font-size: var(--ems-text-xs);
}
</style>
