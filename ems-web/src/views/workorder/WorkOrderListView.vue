<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">工单查询</span>
            <span class="card-sub">
              {{ scopeText }}
            </span>
          </div>
          <el-button :icon="Refresh" @click="loadData">刷新</el-button>
        </div>
      </template>

      <el-form :inline="true" :model="filters" class="filter-form" @submit.prevent>
        <el-form-item label="工单号">
          <el-input v-model="filters.orderNo" placeholder="GD-..." clearable style="width: 170px" @keyup.enter="onSearch" />
        </el-form-item>
        <el-form-item label="设备">
          <el-input
            v-model="filters.equipmentKeyword"
            placeholder="设备编码 / 名称"
            clearable
            style="width: 160px"
            @keyup.enter="onSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" multiple collapse-tags placeholder="全部" clearable style="width: 190px">
            <el-option v-for="opt in statusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="优先级">
          <el-select v-model="filters.priority" placeholder="全部" clearable style="width: 110px">
            <el-option v-for="opt in priorityOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="canFilterByAssignee" label="技术员">
          <el-select v-model="filters.assigneeId" placeholder="全部" clearable style="width: 140px">
            <el-option v-for="tech in technicians" :key="tech.id" :label="tech.realName" :value="tech.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="canFilterByDept" label="车间">
          <el-select v-model="filters.deptId" placeholder="全部" clearable style="width: 130px">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="创建日期">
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
          <el-checkbox v-model="filters.overdueOnly">仅超时</el-checkbox>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table
        v-loading="loading"
        :data="rows"
        border
        stripe
        :row-class-name="rowClassName"
        @sort-change="onSortChange"
      >
        <el-table-column label="" width="42" align="center">
          <template #default="{ row }">
            <el-tooltip v-if="displayOverdue(row)" content="紧急工单已派工超过 2 小时未接单" placement="top">
              <span class="overdue-icon">❗</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="orderNo" label="工单号" min-width="170" sortable="custom" />
        <el-table-column label="设备 / 故障" min-width="230">
          <template #default="{ row }">
            <div class="equipment-cell">
              <div class="equipment-name">
                {{ row.equipmentName || '—' }}
                <span class="equipment-code">{{ row.equipmentCode || '' }}</span>
              </div>
              <div class="fault-desc">
              <el-tag
                v-if="row.orderType === 'PM'"
                size="small"
                type="warning"
                effect="plain"
                class="pm-type-tag"
              >
                预防性维护
              </el-tag>
              {{ row.faultDesc || (row.orderType === 'PM' ? '' : '—') }}
            </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="110" align="center" sortable="custom">
          <template #default="{ row }">
            <el-tag size="small" :type="priorityTagType(row.priority)">
              {{ row.priorityLabel || metaStore.labelOf('priority', row.priority) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="140" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTagType(row.status)">
              {{ row.statusLabel || metaStore.labelOf('workOrderStatus', row.status) }}
            </el-tag>
            <el-tag v-if="displayOverdue(row)" size="small" type="danger" effect="dark" class="overdue-tag">
              超时
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="技术员" width="110">
          <template #default="{ row }">{{ row.assigneeName || '未派工' }}</template>
        </el-table-column>
        <el-table-column prop="assignedAt" label="派工时间" width="170" sortable="custom">
          <template #default="{ row }">{{ row.assignedAt || '—' }}</template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170" sortable="custom" />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="goDetail(row)">详情</el-button>
            <el-button
              v-if="auth.role === 'EQUIP_MANAGER' && row.status === 'PENDING'"
              link
              type="primary"
              size="small"
              @click="openAssign(row, 'assign')"
            >
              派工
            </el-button>
            <el-button
              v-if="auth.role === 'EQUIP_MANAGER' && row.status === 'ASSIGNED'"
              link
              type="primary"
              size="small"
              @click="openAssign(row, 'reassign')"
            >
              转派
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无符合条件的工单" :image-size="80" />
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

    <el-dialog v-model="assignVisible" :title="assignMode === 'assign' ? '人工派工' : '转派工单'" width="460px">
      <el-form label-width="80px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ assignForm.orderNo }}</span>
        </el-form-item>
        <el-form-item label="技术员" required>
          <el-select v-model="assignForm.assigneeId" placeholder="选择启用状态的维修技术员" style="width: 100%">
            <el-option
              v-for="tech in technicians"
              :key="tech.id"
              :label="`${tech.realName}（${tech.username}）`"
              :value="tech.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="assignForm.remark" maxlength="255" placeholder="可选" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="assignVisible = false">取消</el-button>
        <el-button type="primary" :loading="assignSubmitting" @click="submitAssign">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import { fetchTechnicians, listDepartments } from '@/api/system'
import { assignWorkOrder, pageWorkOrders, reassignWorkOrder } from '@/api/workorder'
import { useAuthStore } from '@/stores/auth'
import { useMetaStore } from '@/stores/meta'
import { isOverdue } from '@/utils/workorder'
import type {
  Department,
  PriorityValue,
  UserOption,
  WorkOrderItem,
  WorkOrderQuery,
  WorkOrderStatusValue
} from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const metaStore = useMetaStore()

const statusOptions = computed(() => metaStore.options('workOrderStatus'))
const priorityOptions = computed(() => metaStore.options('priority'))
const canFilterByAssignee = computed(() => auth.role !== 'OPERATOR')
const canFilterByDept = computed(() => auth.role === 'ADMIN' || auth.role === 'EQUIP_MANAGER')

const scopeText = computed(() => {
  if (auth.role === 'OPERATOR') {
    return '仅显示本车间工单（只读）'
  }
  if (auth.role === 'ADMIN') {
    return '全厂工单（只读）'
  }
  if (auth.role === 'TECHNICIAN') {
    return '仅显示指派给本人的工单'
  }
  return '全厂工单调度 · 超时工单置顶标红'
})

const loading = ref(false)
const rows = ref<WorkOrderItem[]>([])
const total = ref(0)
const technicians = ref<UserOption[]>([])
const departments = ref<Department[]>([])
const query = reactive({ pageNum: 1, pageSize: 10 })
const sortParam = ref('')
const nowMs = ref(Date.now())

const filters = reactive({
  orderNo: '',
  equipmentKeyword: '',
  status: [] as WorkOrderStatusValue[],
  priority: '' as PriorityValue | '',
  assigneeId: null as number | null,
  deptId: null as number | null,
  dateRange: [] as string[],
  overdueOnly: false
})

let clockTimer: number | undefined
onMounted(() => {
  initFromUrl()
  clockTimer = window.setInterval(() => {
    nowMs.value = Date.now()
  }, 30000)
  loadData()
  if (canFilterByAssignee.value) {
    fetchTechnicians()
      .then((list) => (technicians.value = list))
      .catch(() => undefined)
  }
  if (canFilterByDept.value) {
    listDepartments()
      .then((list) => (departments.value = list))
      .catch(() => undefined)
  }
})

onUnmounted(() => {
  if (clockTimer) {
    window.clearInterval(clockTimer)
  }
})

function displayOverdue(row: WorkOrderItem): boolean {
  return isOverdue(row, nowMs.value)
}

function statusTagType(status: string): 'success' | 'warning' | 'info' | 'danger' | 'primary' {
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

function rowClassName({ row }: { row: WorkOrderItem }): string {
  return displayOverdue(row) ? 'overdue-row' : ''
}

function buildQuery(): WorkOrderQuery {
  return {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
    orderNo: filters.orderNo.trim() || undefined,
    equipmentKeyword: filters.equipmentKeyword.trim() || undefined,
    status: filters.status.length ? filters.status : undefined,
    priority: filters.priority || '',
    assigneeId: filters.assigneeId ?? null,
    deptId: filters.deptId ?? null,
    startDate: filters.dateRange?.[0] || undefined,
    endDate: filters.dateRange?.[1] || undefined,
    overdueOnly: filters.overdueOnly || undefined,
    sort: sortParam.value || undefined
  }
}

async function loadData() {
  loading.value = true
  try {
    const page = await pageWorkOrders(buildQuery())
    rows.value = page.list
    total.value = page.total
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

function initFromUrl() {
  const q = route.query
  if (typeof q.orderNo === 'string') filters.orderNo = q.orderNo
  if (typeof q.equipmentKeyword === 'string') filters.equipmentKeyword = q.equipmentKeyword
  if (typeof q.status === 'string' && q.status) {
    filters.status = q.status.split(',').filter(Boolean) as WorkOrderStatusValue[]
  }
  if (typeof q.priority === 'string') filters.priority = q.priority as PriorityValue | ''
  if (typeof q.deptId === 'string' && q.deptId) filters.deptId = Number(q.deptId)
  if (typeof q.assigneeId === 'string' && q.assigneeId) filters.assigneeId = Number(q.assigneeId)
  if (typeof q.overdueOnly === 'string' && q.overdueOnly === '1') filters.overdueOnly = true
  if (typeof q.startDate === 'string' && typeof q.endDate === 'string') {
    filters.dateRange = [q.startDate, q.endDate]
  }
  if (typeof q.sort === 'string') sortParam.value = q.sort
  if (typeof q.pageNum === 'string' && Number(q.pageNum) > 0) query.pageNum = Number(q.pageNum)
}

function syncUrl() {
  const queryObj: Record<string, string> = {}
  if (filters.orderNo.trim()) queryObj.orderNo = filters.orderNo.trim()
  if (filters.equipmentKeyword.trim()) queryObj.equipmentKeyword = filters.equipmentKeyword.trim()
  if (filters.status.length) queryObj.status = filters.status.join(',')
  if (filters.priority) queryObj.priority = filters.priority
  if (filters.assigneeId) queryObj.assigneeId = String(filters.assigneeId)
  if (filters.deptId) queryObj.deptId = String(filters.deptId)
  if (filters.dateRange?.[0]) queryObj.startDate = filters.dateRange[0]
  if (filters.dateRange?.[1]) queryObj.endDate = filters.dateRange[1]
  if (filters.overdueOnly) queryObj.overdueOnly = '1'
  if (sortParam.value) queryObj.sort = sortParam.value
  router.replace({ path: route.path, query: queryObj }).catch(() => undefined)
}

function onSearch() {
  query.pageNum = 1
  syncUrl()
  loadData()
}

function onReset() {
  filters.orderNo = ''
  filters.equipmentKeyword = ''
  filters.status = []
  filters.priority = ''
  filters.assigneeId = null
  filters.deptId = null
  filters.dateRange = []
  filters.overdueOnly = false
  sortParam.value = ''
  query.pageNum = 1
  syncUrl()
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

function onSortChange({ prop, order }: { prop: string; order: 'ascending' | 'descending' | null }) {
  if (!order || !prop) {
    sortParam.value = ''
  } else {
    sortParam.value = `${prop},${order === 'ascending' ? 'asc' : 'desc'}`
  }
  query.pageNum = 1
  syncUrl()
  loadData()
}

function goDetail(row: WorkOrderItem) {
  router.push(`/workorder/${row.id}`)
}

// ---------- 派工 / 转派 ----------
const assignVisible = ref(false)
const assignMode = ref<'assign' | 'reassign'>('assign')
const assignSubmitting = ref(false)
const assignForm = reactive({
  orderId: 0,
  orderNo: '',
  assigneeId: null as number | null,
  remark: ''
})

function openAssign(row: WorkOrderItem, mode: 'assign' | 'reassign') {
  assignMode.value = mode
  assignForm.orderId = row.id
  assignForm.orderNo = row.orderNo
  assignForm.assigneeId = null
  assignForm.remark = ''
  assignVisible.value = true
}

async function submitAssign() {
  if (!assignForm.assigneeId) {
    ElMessage.warning('请选择技术员')
    return
  }
  assignSubmitting.value = true
  try {
    const payload = { assigneeId: assignForm.assigneeId, remark: assignForm.remark.trim() || undefined }
    if (assignMode.value === 'assign') {
      await assignWorkOrder(assignForm.orderId, payload)
      ElMessage.success('派工成功')
    } else {
      await reassignWorkOrder(assignForm.orderId, payload)
      ElMessage.success('转派成功')
    }
    assignVisible.value = false
    await loadData()
  } catch (error) {
    if ((error as { code?: number })?.code === 409) {
      await ElMessageBox.confirm('工单已被他人更新，是否刷新列表？', '提示', {
        confirmButtonText: '刷新',
        cancelButtonText: '取消'
      })
        .then(() => loadData())
        .catch(() => undefined)
    }
  } finally {
    assignSubmitting.value = false
  }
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

.equipment-cell {
  line-height: 1.5;
}

.equipment-name {
  font-weight: 500;
}

.equipment-code {
  margin-left: 6px;
  color: #909399;
  font-size: 12px;
}

.fault-desc {
  color: #606266;
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 240px;
}

.overdue-icon {
  color: #f56c6c;
  font-size: 16px;
}

.overdue-tag {
  margin-left: 4px;
}

:deep(.el-table .overdue-row) {
  --el-table-tr-bg-color: #fef0f0;
}

:deep(.el-table .overdue-row td.el-table__cell) {
  background-color: #fef0f0;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.pm-type-tag {
  margin-right: 4px;
}
</style>
