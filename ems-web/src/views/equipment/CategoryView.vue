<template>
  <div class="page-container">
    <PageHeader
      title="设备分类"
      description="分类编码（2~8 位大写字母/数字）同时作为设备编号的分类码片段，创建后不可修改"
    >
      <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreateRoot">新增分类</el-button>
    </PageHeader>

    <el-alert
      v-if="!canManage"
      class="readonly-tip"
      type="info"
      :closable="false"
      show-icon
      title="管理员为只读视图，设备分类维护由设备管理员操作。"
    />

    <div class="category-summary">
      <div class="category-summary__item">
        <span>分类总数</span>
        <strong>{{ totalCategories }}</strong>
      </div>
      <span class="category-summary__divider" />
      <div class="category-summary__item">
        <span>已分类设备</span>
        <strong>{{ totalEquipment }}</strong>
      </div>
      <span class="category-summary__hint">设备数量取自设备台账实时统计</span>
    </div>

    <div v-loading="loading" class="category-grid">
      <CategoryCard
        v-for="node in tree"
        :key="node.id"
        :node="node"
        :depth="0"
        :counts="counts"
        :ready="countReady"
        :can-manage="canManage"
      />
      <div v-if="!loading && tree.length === 0" class="category-empty">
        <el-empty description="暂无设备分类，请先新增分类" :image-size="90" />
      </div>
    </div>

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
import { computed, nextTick, onMounted, provide, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import CategoryCard from '@/views/equipment/components/CategoryCard.vue'
import { createCategory, deleteCategory, fetchCategoryTree, pageEquipments, updateCategory } from '@/api/equipment'
import { useAuthStore } from '@/stores/auth'
import type { CategoryNode, CategoryPayload } from '@/types'

const auth = useAuthStore()
const canManage = computed(() => auth.user?.role === 'EQUIP_MANAGER')

const loading = ref(false)
const tree = ref<CategoryNode[]>([])
const counts = ref<Record<number, number>>({})
const countReady = ref(false)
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

const totalCategories = computed(() => flattenCategories(tree.value).length)
const totalEquipment = computed(() => Object.values(counts.value).reduce((sum, n) => sum + n, 0))

function flattenCategories(nodes: CategoryNode[], out: CategoryNode[] = []): CategoryNode[] {
  for (const node of nodes) {
    out.push(node)
    if (node.children && node.children.length) {
      flattenCategories(node.children, out)
    }
  }
  return out
}

/** 设备数量来自现有设备分页接口的 total（后端按 categoryId 精确过滤），不引入任何模拟数据 */
async function loadCounts(nodes: CategoryNode[]) {
  const all = flattenCategories(nodes)
  const entries = await Promise.all(
    all.map(async (node) => {
      try {
        const page = await pageEquipments({ pageNum: 1, pageSize: 1, categoryId: node.id })
        return [node.id, page.total] as const
      } catch {
        return [node.id, 0] as const
      }
    })
  )
  counts.value = Object.fromEntries(entries)
}

async function loadTree() {
  loading.value = true
  countReady.value = false
  try {
    tree.value = await fetchCategoryTree()
    await loadCounts(tree.value)
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
    countReady.value = true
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

provide('categoryCardActions', {
  createChild: openCreateChild,
  edit: openEdit,
  remove: onDelete
})

onMounted(loadTree)
</script>

<style scoped>
.readonly-tip {
  margin-bottom: var(--ems-space-4);
}

.category-summary {
  display: flex;
  align-items: center;
  gap: var(--ems-space-6);
  margin-bottom: var(--ems-space-4);
  padding: var(--ems-space-3) var(--ems-space-5);
  background-color: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
  box-shadow: var(--ems-shadow-card);
}

.category-summary__item {
  display: flex;
  align-items: baseline;
  gap: var(--ems-space-2);
}

.category-summary__item span {
  font-size: var(--ems-text-sm);
  color: var(--ems-text-secondary);
}

.category-summary__item strong {
  font-size: var(--ems-text-xl);
  font-weight: 700;
  color: var(--ems-primary);
}

.category-summary__divider {
  width: 1px;
  height: 20px;
  background-color: var(--ems-border);
}

.category-summary__hint {
  margin-left: auto;
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
}

.category-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: var(--ems-space-4);
  align-items: start;
  min-height: 240px;
}

.category-empty {
  grid-column: 1 / -1;
  background-color: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
}

.form-tip {
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
  line-height: 1.6;
}
</style>
