<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">设备台账</span>
            <span class="card-sub">
              {{ auth.user?.role === 'OPERATOR' ? '仅显示本车间设备（只读）' : '全厂设备台账' }}
            </span>
          </div>
          <el-button v-if="auth.isEquipManager" type="primary" :icon="Plus" @click="openCreate">
            新增设备
          </el-button>
        </div>
      </template>

      <el-form :inline="true" :model="filters" class="filter-form" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="filters.keyword"
            placeholder="设备编码 / 名称"
            clearable
            style="width: 180px"
            @keyup.enter="onSearch"
          />
        </el-form-item>
        <el-form-item label="车间">
          <el-select v-model="filters.deptId" placeholder="全部" clearable style="width: 140px">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="filters.categoryId" placeholder="全部" clearable style="width: 160px">
            <el-option v-for="opt in categoryOptions" :key="opt.id" :label="opt.label" :value="opt.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" placeholder="全部" clearable style="width: 130px">
            <el-option v-for="opt in statusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="code" label="设备编码" min-width="140" />
        <el-table-column prop="name" label="设备名称" min-width="150" />
        <el-table-column prop="locationPath" label="位置路径" min-width="200" show-overflow-tooltip />
        <el-table-column prop="categoryName" label="分类" min-width="110">
          <template #default="{ row }">{{ row.categoryName || '—' }}</template>
        </el-table-column>
        <el-table-column prop="deptName" label="车间" min-width="100">
          <template #default="{ row }">{{ row.deptName || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTagType(row.status)">
              {{ row.statusLabel || metaStore.labelOf('equipmentStatus', row.status) }}
            </el-tag>
            <el-tooltip v-if="row.manualMaintenance" content="设备待恢复确认" placement="top">
              <el-icon class="warn-icon"><Warning /></el-icon>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="model" label="型号" min-width="110">
          <template #default="{ row }">{{ row.model || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="goDetail(row as Equipment)">详情</el-button>
            <el-button link type="primary" size="small" @click="openQrCode(row as Equipment)">二维码</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无符合条件的设备" :image-size="80" />
        </template>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :page-sizes="[10, 20, 50]"
          @current-change="loadData"
          @size-change="onSizeChange"
        />
      </div>
    </el-card>

    <EquipmentFormDialog v-model="dialogVisible" @saved="onSaved" />

    <el-dialog v-model="qrVisible" :title="`设备二维码 · ${qrEquipment?.code ?? ''}`" width="420px" @closed="revokeQr">
      <div class="qr-body" v-loading="qrLoading">
        <template v-if="qrUrl">
          <img :src="qrUrl" alt="设备二维码" class="qr-image" />
          <div class="qr-name">{{ qrEquipment?.name }}</div>
          <div class="qr-tip">扫码后跳转 H5 报修页并自动带出设备信息（H5 页面将在 M2 接入）</div>
          <div class="qr-tip">访问地址：{{ qrContent }}</div>
        </template>
        <el-empty v-else-if="!qrLoading" description="二维码加载失败" :image-size="70" />
      </div>
      <template #footer>
        <el-button @click="qrVisible = false">关闭</el-button>
        <el-button v-if="qrUrl" type="primary" :icon="Download" @click="downloadQr">下载 PNG</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Download, Plus, Refresh, Search, Warning } from '@element-plus/icons-vue'
import {
  fetchCategoryTree,
  fetchEquipmentQrCode,
  pageEquipments
} from '@/api/equipment'
import { listDepartments } from '@/api/system'
import { useAuthStore } from '@/stores/auth'
import { useMetaStore } from '@/stores/meta'
import EquipmentFormDialog from '@/views/equipment/EquipmentFormDialog.vue'
import type {
  CategoryNode,
  Department,
  Equipment,
  EquipmentQuery,
  EquipmentStatusValue
} from '@/types'

const router = useRouter()
const auth = useAuthStore()
const metaStore = useMetaStore()

interface CategoryOption {
  id: number
  label: string
}

const loading = ref(false)
const rows = ref<Equipment[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({
  keyword: '',
  deptId: null as number | null,
  categoryId: null as number | null,
  status: '' as EquipmentStatusValue | ''
})
const departments = ref<Department[]>([])
const categoryOptions = ref<CategoryOption[]>([])
const statusOptions = computed(() => metaStore.options('equipmentStatus'))

const dialogVisible = ref(false)

const qrVisible = ref(false)
const qrLoading = ref(false)
const qrUrl = ref('')
const qrEquipment = ref<Equipment | null>(null)
const qrContent = computed(() =>
  qrEquipment.value ? `${import.meta.env.VITE_H5_BASE_URL || 'http://localhost:5173/h5/repair'}?code=${qrEquipment.value.code}` : ''
)

function flattenCategories(nodes: CategoryNode[], prefix: string[] = [], out: CategoryOption[] = []): CategoryOption[] {
  for (const node of nodes) {
    const path = [...prefix, node.name]
    out.push({ id: node.id, label: path.join(' / ') })
    if (node.children && node.children.length) {
      flattenCategories(node.children, path, out)
    }
  }
  return out
}

function statusTagType(status: string): 'success' | 'warning' | 'info' | 'danger' | 'primary' {
  switch (status) {
    case 'RUNNING':
      return 'success'
    case 'MAINTENANCE':
      return 'warning'
    case 'STOPPED':
      return 'info'
    case 'SCRAPPED':
      return 'danger'
    default:
      return 'primary'
  }
}

function buildParams(): EquipmentQuery {
  return {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
    keyword: filters.keyword.trim() || undefined,
    deptId: filters.deptId ?? null,
    categoryId: filters.categoryId ?? null,
    status: filters.status || ''
  }
}

async function loadData() {
  loading.value = true
  try {
    const page = await pageEquipments(buildParams())
    rows.value = page.list
    total.value = page.total
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.pageNum = 1
  loadData()
}

function onReset() {
  filters.keyword = ''
  filters.deptId = null
  filters.categoryId = null
  filters.status = ''
  query.pageNum = 1
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

function openCreate() {
  dialogVisible.value = true
}

function onSaved() {
  query.pageNum = 1
  loadData()
}

function goDetail(row: Equipment) {
  router.push(`/equipment/${row.id}`)
}

async function openQrCode(row: Equipment) {
  qrEquipment.value = row
  qrVisible.value = true
  qrLoading.value = true
  revokeQr()
  try {
    const blob = await fetchEquipmentQrCode(row.id)
    qrUrl.value = URL.createObjectURL(blob)
  } catch {
    ElMessage.error('二维码加载失败')
  } finally {
    qrLoading.value = false
  }
}

function revokeQr() {
  if (qrUrl.value) {
    URL.revokeObjectURL(qrUrl.value)
    qrUrl.value = ''
  }
}

function downloadQr() {
  if (!qrUrl.value || !qrEquipment.value) {
    return
  }
  const link = document.createElement('a')
  link.href = qrUrl.value
  link.download = `${qrEquipment.value.code}.png`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
}

onMounted(async () => {
  try {
    const [deptList, categories] = await Promise.all([
      listDepartments(),
      fetchCategoryTree(),
      metaStore.loadEnums()
    ])
    departments.value = deptList
    categoryOptions.value = flattenCategories(categories)
  } catch {
    // 拦截器已提示
  }
  await loadData()
})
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

.filter-form {
  margin-bottom: 4px;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.warn-icon {
  color: #e6a23c;
  margin-left: 4px;
  vertical-align: middle;
}

.qr-body {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-height: 260px;
  justify-content: center;
}

.qr-image {
  width: 240px;
  height: 240px;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}

.qr-name {
  margin-top: 10px;
  font-weight: 600;
  color: #303133;
}

.qr-tip {
  margin-top: 6px;
  font-size: 12px;
  color: #909399;
  text-align: center;
  word-break: break-all;
}
</style>
