<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">报修单</span>
            <span class="card-sub">
              {{ auth.role === 'OPERATOR' ? '仅显示本车间报修记录' : '全厂报修记录' }}
            </span>
          </div>
          <el-button :icon="Refresh" @click="loadData">刷新</el-button>
        </div>
      </template>

      <el-form :inline="true" :model="filters" class="filter-form" @submit.prevent>
        <el-form-item label="设备">
          <el-input
            v-model="filters.keyword"
            placeholder="设备编码 / 名称"
            clearable
            style="width: 170px"
            @keyup.enter="onSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" placeholder="全部" clearable style="width: 120px">
            <el-option v-for="opt in statusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="优先级">
          <el-select v-model="filters.priority" placeholder="全部" clearable style="width: 110px">
            <el-option v-for="opt in priorityOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="canFilterByDept" label="车间">
          <el-select v-model="filters.deptId" placeholder="全部" clearable style="width: 130px">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="提交日期">
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 240px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="requestNo" label="报修单号" min-width="170" />
        <el-table-column label="设备" min-width="160">
          <template #default="{ row }">
            <div class="equipment-name">{{ row.equipmentName || '—' }}</div>
            <div class="equipment-code">{{ row.equipmentCode || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="reporterName" label="报修人" width="100" />
        <el-table-column prop="faultDesc" label="故障描述" min-width="200" show-overflow-tooltip />
        <el-table-column label="优先级" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="priorityTagType(row.priority)">{{ row.priorityLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="停机" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.isDowntime ? 'danger' : 'info'">
              {{ row.isDowntime ? '是' : '否' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'CANCELLED' ? 'info' : 'success'">
              {{ row.statusLabel }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="提交时间" width="170" />
        <el-table-column label="对应工单" min-width="170">
          <template #default="{ row }">
            <template v-if="row.workOrderId">
              <el-button link type="primary" size="small" @click="goWorkOrder(row.workOrderId)">
                {{ row.orderNo }}
              </el-button>
              <el-tag size="small" :type="statusTagType(row.orderStatus)" class="order-tag">
                {{ row.orderStatusLabel }}
              </el-tag>
            </template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
            <el-button v-if="row.canCancel" link type="danger" size="small" @click="onCancel(row)">撤销</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无符合条件的报修单" :image-size="80" />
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

    <el-dialog v-model="detailVisible" title="报修详情" width="760px">
      <div v-loading="detailLoading" class="detail-body">
        <template v-if="detail">
          <el-descriptions :column="2" border>
            <el-descriptions-item label="报修单号">{{ detail.requestNo }}</el-descriptions-item>
            <el-descriptions-item label="状态">{{ detail.statusLabel }}</el-descriptions-item>
            <el-descriptions-item label="设备">
              {{ detail.equipmentName || '—' }}
              <span v-if="detail.equipmentCode" class="muted">（{{ detail.equipmentCode }}）</span>
            </el-descriptions-item>
            <el-descriptions-item label="车间">{{ detail.deptName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="报修人">{{ detail.reporterName || '—' }}</el-descriptions-item>
            <el-descriptions-item label="优先级">{{ detail.priorityLabel }}</el-descriptions-item>
            <el-descriptions-item label="是否停机">{{ detail.isDowntime ? '是' : '否' }}</el-descriptions-item>
            <el-descriptions-item label="停机开始">{{ detail.downtimeStart || '—' }}</el-descriptions-item>
            <el-descriptions-item label="提交时间" :span="2">{{ detail.createdAt }}</el-descriptions-item>
            <el-descriptions-item label="故障描述" :span="2">{{ detail.faultDesc }}</el-descriptions-item>
            <el-descriptions-item v-if="detail.photos.length" label="现场照片" :span="2">
              <div class="photo-list">
                <el-image
                  v-for="(photo, index) in detail.photos"
                  :key="photo"
                  :src="photo"
                  :preview-src-list="detail.photos"
                  :initial-index="index"
                  fit="cover"
                  class="photo-thumb"
                  preview-teleported
                />
              </div>
            </el-descriptions-item>
            <el-descriptions-item v-if="detail.cancelReason" label="撤销原因" :span="2">
              {{ detail.cancelReason }}（{{ detail.cancelledAt }}）
            </el-descriptions-item>
          </el-descriptions>

          <el-divider content-position="left">关联工单</el-divider>
          <template v-if="detail.workOrder">
            <el-descriptions :column="2" border>
              <el-descriptions-item label="工单号">
                <el-button link type="primary" @click="goWorkOrder(detail.workOrder.id)">
                  {{ detail.workOrder.orderNo }}
                </el-button>
              </el-descriptions-item>
              <el-descriptions-item label="状态">{{ detail.workOrder.statusLabel }}</el-descriptions-item>
              <el-descriptions-item label="技术员">{{ detail.workOrder.assigneeName || '未派工' }}</el-descriptions-item>
              <el-descriptions-item label="优先级">{{ detail.workOrder.priorityLabel }}</el-descriptions-item>
              <el-descriptions-item label="派工时间">{{ detail.workOrder.assignedAt || '—' }}</el-descriptions-item>
              <el-descriptions-item label="接单时间">{{ detail.workOrder.acceptedAt || '—' }}</el-descriptions-item>
            </el-descriptions>
            <div v-if="detail.workOrder.logs.length" class="timeline-box">
              <el-timeline>
                <el-timeline-item
                  v-for="log in detail.workOrder.logs"
                  :key="log.id"
                  :timestamp="log.createdAt"
                  placement="top"
                >
                  {{ log.actionLabel }} · {{ log.operatorName }}
                  <span v-if="log.remark" class="muted">（{{ log.remark }}）</span>
                </el-timeline-item>
              </el-timeline>
            </div>
          </template>
          <el-empty v-else description="暂无关联工单" :image-size="60" />
        </template>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button v-if="detail?.canCancel" type="danger" @click="onCancelFromDetail">撤销报修</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import { listDepartments } from '@/api/system'
import { cancelRepair, getRepair, pageRepairs } from '@/api/repair'
import { useAuthStore } from '@/stores/auth'
import { useMetaStore } from '@/stores/meta'
import type {
  Department,
  PriorityValue,
  RepairDetail,
  RepairItem,
  RepairQuery,
  RequestStatusValue
} from '@/types'

const router = useRouter()
const auth = useAuthStore()
const metaStore = useMetaStore()

const statusOptions = computed(() => metaStore.options('requestStatus'))
const priorityOptions = computed(() => metaStore.options('priority'))
const canFilterByDept = computed(() => auth.role === 'ADMIN' || auth.role === 'EQUIP_MANAGER')

const loading = ref(false)
const rows = ref<RepairItem[]>([])
const total = ref(0)
const departments = ref<Department[]>([])
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({
  keyword: '',
  status: '' as RequestStatusValue | '',
  priority: '' as PriorityValue | '',
  deptId: null as number | null,
  dateRange: [] as string[]
})

onMounted(() => {
  loadData()
  if (canFilterByDept.value) {
    listDepartments()
      .then((list) => (departments.value = list))
      .catch(() => undefined)
  }
})

function statusTagType(status: string | null): 'success' | 'warning' | 'info' | 'danger' | 'primary' {
  switch (status) {
    case 'PENDING':
      return 'info'
    case 'ASSIGNED':
      return 'primary'
    case 'IN_PROGRESS':
      return 'warning'
    case 'WAITING_CONFIRM':
      return 'primary'
    case 'CLOSED':
      return 'success'
    case 'CANCELLED':
      return 'info'
    default:
      return 'primary'
  }
}

function priorityTagType(priority: string): 'danger' | 'primary' | 'info' {
  if (priority === 'URGENT') return 'danger'
  if (priority === 'NORMAL') return 'primary'
  return 'info'
}

function buildQuery(): RepairQuery {
  return {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
    keyword: filters.keyword.trim() || undefined,
    status: filters.status || '',
    priority: filters.priority || '',
    deptId: filters.deptId ?? null,
    startDate: filters.dateRange?.[0] || undefined,
    endDate: filters.dateRange?.[1] || undefined
  }
}

async function loadData() {
  loading.value = true
  try {
    const page = await pageRepairs(buildQuery())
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
  filters.status = ''
  filters.priority = ''
  filters.deptId = null
  filters.dateRange = []
  query.pageNum = 1
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

function goWorkOrder(id?: number | null) {
  if (id) {
    router.push(`/workorder/${id}`)
  }
}

// ---------- 详情 ----------
const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<RepairDetail | null>(null)

async function openDetail(row: RepairItem) {
  detailVisible.value = true
  detail.value = null
  detailLoading.value = true
  try {
    detail.value = await getRepair(row.id)
  } catch {
    detailVisible.value = false
  } finally {
    detailLoading.value = false
  }
}

async function loadDetail(id: number) {
  try {
    detail.value = await getRepair(id)
  } catch {
    detailVisible.value = false
  }
}

// ---------- 撤销 ----------
async function doCancel(repair: { id: number; requestNo?: string; workOrderId?: number | null }) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt(
      `确定撤销报修 ${repair.requestNo || ''} 吗？撤销后对应工单将取消并释放设备。`,
      '撤销报修',
      {
        confirmButtonText: '确认撤销',
        cancelButtonText: '取消',
        inputPlaceholder: '撤销原因（可选，如：设备误报）',
        inputValidator: () => true,
        type: 'warning'
      }
    )
    reason = (result as { value?: string }).value?.trim() || ''
  } catch {
    return
  }
  try {
    const orderId = repair.workOrderId
    await cancelRepair(repair.id, reason || undefined)
    ElMessage.success('报修已撤销')
    await loadData()
    if (detailVisible.value && detail.value?.id === repair.id) {
      await loadDetail(repair.id)
    }
    if (!orderId) {
      return
    }
  } catch {
    // 拦截器已提示
  }
}

function onCancel(row: RepairItem) {
  doCancel({ id: row.id, requestNo: row.requestNo, workOrderId: row.workOrderId })
}

function onCancelFromDetail() {
  if (!detail.value) return
  doCancel({ id: detail.value.id, requestNo: detail.value.requestNo, workOrderId: detail.value.workOrder?.id })
}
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

.card-sub {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}

.equipment-name {
  font-weight: 500;
}

.equipment-code {
  color: #909399;
  font-size: 12px;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.order-tag {
  margin-left: 4px;
}

.photo-list {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.photo-thumb {
  width: 76px;
  height: 76px;
  border-radius: 4px;
  border: 1px solid #ebeef5;
}

.timeline-box {
  margin-top: 12px;
}

.detail-body {
  min-height: 120px;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
