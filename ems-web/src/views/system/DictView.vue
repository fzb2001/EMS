<template>
  <div class="page-container">
    <PageHeader title="数据字典" description="维护可配置的业务字典项" />

    <el-row :gutter="16">
      <el-col :span="6">
        <el-card shadow="never" class="type-card">
          <template #header>
            <div class="card-header"><span class="card-title">字典类型</span></div>
          </template>
          <div v-loading="loadingTypes">
            <div
              class="type-item"
              :class="{ active: selectedType === '' }"
              @click="selectType('')"
            >
              <span>全部类型</span>
              <el-tag size="small" type="info" round>{{ allCount }}</el-tag>
            </div>
            <div
              v-for="type in types"
              :key="type.typeCode"
              class="type-item"
              :class="{ active: selectedType === type.typeCode }"
              @click="selectType(type.typeCode)"
            >
              <div class="type-text">
                <div class="type-name">{{ type.typeName }}</div>
                <div class="type-code">{{ type.typeCode }}</div>
              </div>
              <el-tag size="small" type="info" round>{{ type.count }}</el-tag>
            </div>
            <el-empty v-if="types.length === 0" description="暂无字典数据" :image-size="60" />
          </div>
        </el-card>
      </el-col>

      <el-col :span="18">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <span class="card-title">
                字典项{{ selectedTypeName ? ` · ${selectedTypeName}` : '' }}
              </span>
              <el-button type="primary" :icon="Plus" @click="openCreate">新增字典项</el-button>
            </div>
          </template>

          <el-table v-loading="loadingItems" :data="items" border stripe>
            <el-table-column prop="typeCode" label="类型编码" min-width="120" />
            <el-table-column prop="typeName" label="类型名称" min-width="110" />
            <el-table-column prop="itemCode" label="字典项编码" min-width="120" />
            <el-table-column prop="itemLabel" label="字典项名称" min-width="130" />
            <el-table-column prop="sortOrder" label="排序" width="70" align="center" />
            <el-table-column label="状态" width="80" align="center">
              <template #default="{ row }">
                <StatusTag :tone="row.status === 1 ? 'success' : 'neutral'" :value="row.status === 1 ? '启用' : '停用'" />
              </template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="140">
              <template #default="{ row }">{{ row.remark || '—' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openEdit(row as DictItem)">编辑</el-button>
                <el-button link type="danger" size="small" @click="onDelete(row as DictItem)">删除</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="暂无符合条件的字典项" :image-size="80" />
            </template>
          </el-table>

          <div class="pagination">
            <el-pagination
              v-model:current-page="pageNum"
              v-model:page-size="pageSize"
              background
              layout="total, sizes, prev, pager, next"
              :total="total"
              :page-sizes="[10, 20, 50]"
              @current-change="loadItems"
              @size-change="onSizeChange"
            />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-dialog v-model="dialogVisible" :title="dialogMode === 'create' ? '新增字典项' : '编辑字典项'" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="类型编码" prop="typeCode">
          <el-input v-model="form.typeCode" maxlength="32" placeholder="如：FAULT_TYPE" />
        </el-form-item>
        <el-form-item label="类型名称" prop="typeName">
          <el-input v-model="form.typeName" maxlength="64" placeholder="如：故障类型" />
        </el-form-item>
        <el-form-item label="字典项编码" prop="itemCode">
          <el-input v-model="form.itemCode" maxlength="32" placeholder="如：POWER" />
        </el-form-item>
        <el-form-item label="字典项名称" prop="itemLabel">
          <el-input v-model="form.itemLabel" maxlength="64" placeholder="如：电源故障" />
        </el-form-item>
        <el-form-item label="排序" prop="sortOrder">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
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
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { createDict, deleteDict, pageDicts, updateDict } from '@/api/system'
import type { DictItem, DictItemPayload } from '@/types'

interface DictTypeSummary {
  typeCode: string
  typeName: string
  count: number
}

const loadingTypes = ref(false)
const loadingItems = ref(false)
const types = ref<DictTypeSummary[]>([])
const allCount = ref(0)
const selectedType = ref('')
const items = ref<DictItem[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)

const selectedTypeName = computed(
  () => types.value.find((t) => t.typeCode === selectedType.value)?.typeName ?? ''
)

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  id: 0,
  typeCode: '',
  typeName: '',
  itemCode: '',
  itemLabel: '',
  sortOrder: 0,
  status: 1,
  remark: ''
})

const rules: FormRules = {
  typeCode: [{ required: true, message: '请输入类型编码', trigger: 'blur' }],
  typeName: [{ required: true, message: '请输入类型名称', trigger: 'blur' }],
  itemCode: [{ required: true, message: '请输入字典项编码', trigger: 'blur' }],
  itemLabel: [{ required: true, message: '请输入字典项名称', trigger: 'blur' }]
}

async function loadTypes() {
  loadingTypes.value = true
  try {
    const page = await pageDicts({ pageNum: 1, pageSize: 100 })
    const map = new Map<string, DictTypeSummary>()
    for (const item of page.list) {
      const existing = map.get(item.typeCode)
      if (existing) {
        existing.count += 1
      } else {
        map.set(item.typeCode, { typeCode: item.typeCode, typeName: item.typeName, count: 1 })
      }
    }
    types.value = Array.from(map.values())
    allCount.value = page.total
  } catch {
    // 拦截器已提示
  } finally {
    loadingTypes.value = false
  }
}

async function loadItems() {
  loadingItems.value = true
  try {
    const page = await pageDicts({
      typeCode: selectedType.value || undefined,
      pageNum: pageNum.value,
      pageSize: pageSize.value
    })
    items.value = page.list
    total.value = page.total
  } catch {
    // 拦截器已提示
  } finally {
    loadingItems.value = false
  }
}

function selectType(typeCode: string) {
  selectedType.value = typeCode
  pageNum.value = 1
  loadItems()
}

function onSizeChange() {
  pageNum.value = 1
  loadItems()
}

function openCreate() {
  dialogMode.value = 'create'
  form.id = 0
  form.typeCode = selectedType.value
  const matched = types.value.find((t) => t.typeCode === selectedType.value)
  form.typeName = matched?.typeName ?? ''
  form.itemCode = ''
  form.itemLabel = ''
  form.sortOrder = 0
  form.status = 1
  form.remark = ''
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: DictItem) {
  dialogMode.value = 'edit'
  form.id = row.id
  form.typeCode = row.typeCode
  form.typeName = row.typeName
  form.itemCode = row.itemCode
  form.itemLabel = row.itemLabel
  form.sortOrder = row.sortOrder
  form.status = row.status
  form.remark = row.remark ?? ''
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
    const payload: DictItemPayload = {
      typeCode: form.typeCode.trim(),
      typeName: form.typeName.trim(),
      itemCode: form.itemCode.trim(),
      itemLabel: form.itemLabel.trim(),
      sortOrder: form.sortOrder,
      status: form.status,
      remark: form.remark.trim()
    }
    if (dialogMode.value === 'create') {
      await createDict(payload)
      ElMessage.success('字典项创建成功')
    } else {
      await updateDict(form.id, payload)
      ElMessage.success('字典项已更新')
    }
    dialogVisible.value = false
    await Promise.all([loadTypes(), loadItems()])
  } catch {
    // 保留弹窗与输入
  } finally {
    submitting.value = false
  }
}

async function onDelete(row: DictItem) {
  try {
    await ElMessageBox.confirm(
      `确认删除字典项「${row.itemLabel}（${row.typeCode}/${row.itemCode}）」吗？`,
      '删除字典项',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteDict(row.id)
    ElMessage.success('字典项已删除')
    await Promise.all([loadTypes(), loadItems()])
  } catch {
    // 拦截器已提示
  }
}

onMounted(async () => {
  await loadTypes()
  await loadItems()
})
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

.type-card {
  min-height: 420px;
}

.type-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 10px;
  margin-bottom: 4px;
  border-radius: 6px;
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.type-item:hover {
  background-color: var(--ems-surface-hover);
}

.type-item.active {
  background-color: var(--ems-primary-soft);
  color: var(--ems-primary);
}

.type-name {
  font-size: 14px;
  font-weight: 500;
}

.type-code {
  font-size: 12px;
  color: var(--ems-text-muted);
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
