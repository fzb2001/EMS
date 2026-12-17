<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">位置管理</span>
            <span class="card-sub">三级位置：厂区 → 车间 → 产线；设备只能挂在产线节点下</span>
          </div>
          <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreateRoot">新增厂区</el-button>
        </div>
      </template>

      <el-alert
        v-if="!canManage"
        class="readonly-tip"
        type="info"
        :closable="false"
        show-icon
        title="管理员为只读视图，位置树维护由设备管理员操作。"
      />

      <div v-loading="loading" class="tree-wrap">
        <el-tree
          v-if="tree.length > 0"
          :data="tree"
          node-key="id"
          default-expand-all
          :expand-on-click-node="false"
          :props="{ label: 'name', children: 'children' }"
        >
          <template #default="{ data }">
            <div class="tree-node">
              <span class="node-name">{{ data.name }}</span>
              <el-tag size="small" type="info" effect="plain">{{ data.code }}</el-tag>
              <el-tag size="small" :type="levelTagType(data.level)">{{ levelLabel(data.level) }}</el-tag>
              <span v-if="data.children && data.children.length" class="node-count">
                {{ data.children.length }} 个下级
              </span>
              <span class="node-actions" v-if="canManage">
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
import { Plus } from '@element-plus/icons-vue'
import { createLocation, deleteLocation, fetchLocationTree, updateLocation } from '@/api/equipment'
import { useAuthStore } from '@/stores/auth'
import type { LocationNode, LocationPayload } from '@/types'

const auth = useAuthStore()
const canManage = computed(() => auth.user?.role === 'EQUIP_MANAGER')

const loading = ref(false)
const tree = ref<LocationNode[]>([])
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

function levelTagType(level: number): 'primary' | 'success' | 'warning' | 'info' {
  if (level === 1) return 'primary'
  if (level === 2) return 'success'
  return 'warning'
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
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
}

.card-sub {
  margin-left: 12px;
  font-size: 12px;
  color: #909399;
  font-weight: 400;
}

.readonly-tip {
  margin-bottom: 12px;
}

.tree-wrap {
  min-height: 240px;
}

.tree-node {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  padding-right: 8px;
}

.node-name {
  font-size: 14px;
  color: #303133;
}

.node-count {
  font-size: 12px;
  color: #a8abb2;
}

.node-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
}
</style>
