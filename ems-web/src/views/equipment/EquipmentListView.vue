<template>
  <div class="page-container">
    <PageHeader
      title="设备管理"
      :description="auth.user?.role === 'OPERATOR' ? '仅显示本车间设备（只读）' : '全厂设备台账，集中查看设备编号、分类、位置与运行状态'"
    >
      <el-button v-if="auth.isEquipManager" type="primary" :icon="Plus" @click="openCreate">新增设备</el-button>
    </PageHeader>

    <div v-loading="statsLoading" class="stat-grid">
      <div class="stat-card stat-card--primary">
        <div class="stat-card__icon"><el-icon :size="20"><Box /></el-icon></div>
        <div class="stat-card__body">
          <div class="stat-card__label">设备总数</div>
          <div class="stat-card__value">{{ stats.total }}</div>
        </div>
      </div>
      <div class="stat-card stat-card--success">
        <div class="stat-card__icon"><el-icon :size="20"><CircleCheck /></el-icon></div>
        <div class="stat-card__body">
          <div class="stat-card__label">运行中</div>
          <div class="stat-card__value">{{ stats.running }}</div>
        </div>
      </div>
      <div class="stat-card stat-card--warning">
        <div class="stat-card__icon"><el-icon :size="20"><Tools /></el-icon></div>
        <div class="stat-card__body">
          <div class="stat-card__label">维修中</div>
          <div class="stat-card__value">{{ stats.maintenance }}</div>
        </div>
      </div>
      <div class="stat-card stat-card--danger">
        <div class="stat-card__icon"><el-icon :size="20"><Warning /></el-icon></div>
        <div class="stat-card__body">
          <div class="stat-card__label">停机 / 报废</div>
          <div class="stat-card__value">{{ stats.stopped }}</div>
        </div>
      </div>
    </div>

    <el-card shadow="never" class="list-card">
      <SearchPanel :model="filters">
        <el-form-item label="关键字">
          <el-input
            v-model="filters.keyword"
            placeholder="设备编码 / 名称"
            clearable
            style="width: 200px"
            @keyup.enter="onSearch"
          />
        </el-form-item>
        <el-form-item label="车间">
          <el-select v-model="filters.deptId" placeholder="全部" clearable style="width: 150px">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="filters.categoryId" placeholder="全部" clearable style="width: 180px">
            <el-option v-for="opt in categoryOptions" :key="opt.id" :label="opt.label" :value="opt.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" placeholder="全部" clearable style="width: 140px">
            <el-option v-for="opt in statusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <template #actions>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </template>
      </SearchPanel>

      <el-table v-loading="loading" :data="rows" border stripe class="equipment-table">
        <el-table-column prop="code" label="设备编码" min-width="150">
          <template #default="{ row }">
            <span class="equipment-code ems-mono">{{ row.code }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="设备名称" min-width="160">
          <template #default="{ row }">
            <span class="equipment-name">{{ row.name }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="locationPath" label="位置路径" min-width="200" show-overflow-tooltip />
        <el-table-column prop="categoryName" label="分类" min-width="110">
          <template #default="{ row }">{{ row.categoryName || '—' }}</template>
        </el-table-column>
        <el-table-column prop="deptName" label="车间" min-width="100">
          <template #default="{ row }">{{ row.deptName || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120" align="center">
          <template #default="{ row }">
            <StatusTag
              category="equipment"
              :value="row.status"
              :label="row.statusLabel || metaStore.labelOf('equipmentStatus', row.status)"
            />
            <el-tooltip v-if="row.manualMaintenance" content="设备待恢复确认" placement="top">
              <el-icon class="warn-icon"><Warning /></el-icon>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="model" label="型号" min-width="110">
          <template #default="{ row }">{{ row.model || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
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
          <div class="qr-tip">扫码后跳转 H5 报修页并自动带出设备信息</div>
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
import { Box, CircleCheck, Download, Plus, Refresh, Search, Tools, Warning } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import SearchPanel from '@/components/SearchPanel.vue'
import StatusTag from '@/components/StatusTag.vue'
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
const statsLoading = ref(false)
const stats = reactive({ total: 0, running: 0, maintenance: 0, stopped: 0 })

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

/** 统计卡片数据来自设备台账分页接口的 total，无任何模拟数据 */
async function loadStats() {
  statsLoading.value = true
  try {
    const [all, running, maintenance, stopped, scrapped] = await Promise.all([
      pageEquipments({ pageNum: 1, pageSize: 1 }),
      pageEquipments({ pageNum: 1, pageSize: 1, status: 'RUNNING' }),
      pageEquipments({ pageNum: 1, pageSize: 1, status: 'MAINTENANCE' }),
      pageEquipments({ pageNum: 1, pageSize: 1, status: 'STOPPED' }),
      pageEquipments({ pageNum: 1, pageSize: 1, status: 'SCRAPPED' })
    ])
    stats.total = all.total
    stats.running = running.total
    stats.maintenance = maintenance.total
    stats.stopped = stopped.total + scrapped.total
  } catch {
    // 拦截器已提示
  } finally {
    statsLoading.value = false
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
  loadStats()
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
  await Promise.all([loadData(), loadStats()])
})
</script>

<style scoped>
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--ems-space-4);
  margin-bottom: var(--ems-space-4);
}

.stat-card {
  display: flex;
  align-items: center;
  gap: var(--ems-space-3);
  padding: var(--ems-space-4) var(--ems-space-5);
  background-color: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
  box-shadow: var(--ems-shadow-card);
}

.stat-card__icon {
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  border-radius: var(--ems-radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
}

.stat-card__body {
  min-width: 0;
}

.stat-card__label {
  font-size: var(--ems-text-sm);
  color: var(--ems-text-secondary);
}

.stat-card__value {
  margin-top: 2px;
  font-size: var(--ems-text-2xl);
  font-weight: 700;
  line-height: 1.2;
  color: var(--ems-text);
}

.stat-card--primary .stat-card__icon { background-color: var(--ems-primary-soft); color: var(--ems-primary); }
.stat-card--success .stat-card__icon { background-color: var(--ems-success-soft); color: var(--ems-success); }
.stat-card--warning .stat-card__icon { background-color: var(--ems-warning-soft); color: var(--ems-warning); }
.stat-card--danger .stat-card__icon { background-color: var(--ems-danger-soft); color: var(--ems-danger); }

.list-card :deep(.el-card__body) {
  padding-top: 0;
}

.equipment-code {
  font-weight: 600;
  color: var(--ems-text-secondary);
}

.equipment-name {
  font-weight: 600;
  color: var(--ems-text);
}

.warn-icon {
  color: var(--ems-warning);
  margin-left: 4px;
  vertical-align: middle;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--ems-space-4);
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
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
}

.qr-name {
  margin-top: 10px;
  font-weight: 600;
  color: var(--ems-text);
}

.qr-tip {
  margin-top: 6px;
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
  text-align: center;
  word-break: break-all;
}

@media (max-width: 1400px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
