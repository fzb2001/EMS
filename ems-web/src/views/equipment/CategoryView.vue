<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">设备分类</span>
            <span class="card-sub">分类编码（2~8 位大写字母/数字）同时作为设备编号的分类码片段，创建后不可修改</span>
          </div>
          <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreateRoot">新增分类</el-button>
        </div>
      </template>

      <el-alert
        v-if="!canManage"
        class="readonly-tip"
        type="info"
        :closable="false"
        show-icon
        title="管理员为只读视图，设备分类维护由设备管理员操作。"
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
              <el-tag size="small" type="primary" effect="plain">{{ data.code }}</el-tag>
              <span class="node-hint">设备编码示例：EQ-{{ data.code }}-0001</span>
              <span class="node-actions" v-if="canManage">
                <el-button link type="primary" size="small" @click.stop="openCreateChild(data as CategoryNode)">
                  新增下级
                </el-button>
                <el-button link type="primary" size="small" @click.stop="openEdit(data as CategoryNode)">编辑</el-button>
                <el-button link type="danger" size="small" @click.stop="onDelete(data as CategoryNode)">删除</el-button>
              </span>
            </div>
          </template>
        </el-tree>
        <el-empty v-else-if="!loading" description="暂无设备分类，请先新增分类" :image-size="90" />
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="form.mode === 'create' ? '新增分类' : '编辑分类'" width="500px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="上级分类">
          <el-input :model-value="form.parentLabel" disabled />
        </el-form-item>
        <el-form-item label="分类名称" prop="name">
          <el-input v-model="form.name" maxlength="64" placeholder="如：数控机床" />
        </el-form-item>
        <el-form-item label="分类编码" prop="code">
          <el-input
            v-model="form.code"
            :disabled="form.mode === 'edit'"
            maxlength="8"
            placeholder="2~8 位大写字母或数字，如：CNC"
          />
          <div v-if="form.mode === 'edit'" class="form-tip">分类编码创建后不可修改</div>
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
import { createCategory, deleteCategory, fetchCategoryTree, updateCategory } from '@/api/equipment'
import { useAuthStore } from '@/stores/auth'
import type { CategoryNode, CategoryPayload } from '@/types'

const auth = useAuthStore()
const canManage = computed(() => auth.user?.role === 'EQUIP_MANAGER')

const loading = ref(false)
const tree = ref<CategoryNode[]>([])
const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  mode: 'create' as 'create' | 'edit',
  id: 0,
  parentId: 0,
  parentLabel: '顶级分类',
  name: '',
  code: '',
  sortOrder: 0
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入分类名称', trigger: 'blur' }],
  code: [
    { required: true, message: '请输入分类编码', trigger: 'blur' },
    { pattern: /^[A-Z0-9]{2,8}$/, message: '分类编码需为 2~8 位大写字母或数字', trigger: 'blur' }
  ]
}

async function loadTree() {
  loading.value = true
  try {
    tree.value = await fetchCategoryTree()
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
  form.parentLabel = '顶级分类'
  form.name = ''
  form.code = ''
  form.sortOrder = 0
  openDialogReset()
}

function openCreateChild(parent: CategoryNode) {
  form.mode = 'create'
  form.id = 0
  form.parentId = parent.id
  form.parentLabel = `${parent.name}（${parent.code}）`
  form.name = ''
  form.code = ''
  form.sortOrder = 0
  openDialogReset()
}

function openEdit(node: CategoryNode) {
  form.mode = 'edit'
  form.id = node.id
  form.parentId = node.parentId
  form.parentLabel = node.parentId === 0 ? '顶级分类' : `上级分类 #${node.parentId}`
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
    const payload: CategoryPayload = {
      name: form.name.trim(),
      code: form.code.trim(),
      parentId: form.parentId,
      sortOrder: form.sortOrder
    }
    if (form.mode === 'create') {
      await createCategory(payload)
      ElMessage.success('分类创建成功')
    } else {
      await updateCategory(form.id, payload)
      ElMessage.success('分类已更新')
    }
    dialogVisible.value = false
    await loadTree()
  } catch {
    // 保留弹窗与输入
  } finally {
    submitting.value = false
  }
}

async function onDelete(node: CategoryNode) {
  try {
    await ElMessageBox.confirm(
      `确认删除分类「${node.name}（${node.code}）」吗？存在下级分类或设备引用时将被拒绝。`,
      '删除分类',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteCategory(node.id)
    ElMessage.success('分类已删除')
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

.node-hint {
  font-size: 12px;
  color: #a8abb2;
}

.node-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
}

.form-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}
</style>
