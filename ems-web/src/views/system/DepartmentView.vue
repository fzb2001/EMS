<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span class="card-title">车间管理</span>
          <el-button type="primary" :icon="Plus" @click="openCreate">新增车间</el-button>
        </div>
      </template>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="name" label="车间名称" min-width="150" />
        <el-table-column prop="code" label="车间编码" min-width="140" />
        <el-table-column prop="sortOrder" label="排序" width="90" align="center" />
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">
              {{ row.status === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" min-width="170">
          <template #default="{ row }">{{ row.createdAt || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row as Department)">编辑</el-button>
            <el-button link type="danger" size="small" @click="onDelete(row as Department)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无车间，请点击右上角新增" :image-size="80" />
        </template>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogMode === 'create' ? '新增车间' : '编辑车间'" width="480px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="车间名称" prop="name">
          <el-input v-model="form.name" maxlength="64" placeholder="如：一车间 / 维修班组" />
        </el-form-item>
        <el-form-item label="车间编码" prop="code">
          <el-input v-model="form.code" maxlength="32" placeholder="唯一编码，如：WS01" />
        </el-form-item>
        <el-form-item label="排序" prop="sortOrder">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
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
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { createDepartment, deleteDepartment, listDepartments, updateDepartment } from '@/api/system'
import type { Department, DepartmentPayload } from '@/types'

const loading = ref(false)
const rows = ref<Department[]>([])
const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  id: 0,
  name: '',
  code: '',
  sortOrder: 0,
  status: 1
})

const rules: FormRules = {
  name: [{ required: true, message: '请输入车间名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入车间编码', trigger: 'blur' }]
}

async function loadData() {
  loading.value = true
  try {
    rows.value = await listDepartments()
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

function openCreate() {
  dialogMode.value = 'create'
  form.id = 0
  form.name = ''
  form.code = ''
  form.sortOrder = 0
  form.status = 1
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: Department) {
  dialogMode.value = 'edit'
  form.id = row.id
  form.name = row.name
  form.code = row.code
  form.sortOrder = row.sortOrder
  form.status = row.status
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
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
    const payload: DepartmentPayload = {
      name: form.name.trim(),
      code: form.code.trim(),
      sortOrder: form.sortOrder,
      status: form.status
    }
    if (dialogMode.value === 'create') {
      await createDepartment(payload)
      ElMessage.success('车间创建成功')
    } else {
      await updateDepartment(form.id, payload)
      ElMessage.success('车间已更新')
    }
    dialogVisible.value = false
    await loadData()
  } catch {
    // 保留弹窗与输入
  } finally {
    submitting.value = false
  }
}

async function onDelete(row: Department) {
  try {
    await ElMessageBox.confirm(
      `确认删除车间「${row.name}」吗？存在用户或设备引用时将被拒绝。`,
      '删除车间',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteDepartment(row.id)
    ElMessage.success('车间已删除')
    await loadData()
  } catch {
    // 引用保护提示由拦截器弹出
  }
}

onMounted(loadData)
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
}
</style>
