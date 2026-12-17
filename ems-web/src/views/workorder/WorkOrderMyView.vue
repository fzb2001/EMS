<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">我的工单</span>
            <span class="card-sub">仅显示指派给本人的工单</span>
          </div>
          <el-button :icon="Refresh" @click="loadData">刷新</el-button>
        </div>
      </template>

      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="状态">
          <el-select v-model="statusFilter" multiple collapse-tags placeholder="全部" clearable style="width: 220px">
            <el-option v-for="opt in statusOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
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
      >
        <el-table-column label="" width="42" align="center">
          <template #default="{ row }">
            <el-tooltip v-if="displayOverdue(row)" content="紧急工单已派工超过 2 小时未接单" placement="top">
              <span class="overdue-icon">❗</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column prop="orderNo" label="工单号" min-width="170" />
        <el-table-column label="设备 / 故障" min-width="230">
          <template #default="{ row }">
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
          </template>
        </el-table-column>
        <el-table-column label="优先级" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="priorityTagType(row.priority)">
              {{ row.priorityLabel }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="140" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTagType(row.status)">{{ row.statusLabel }}</el-tag>
            <el-tag v-if="displayOverdue(row)" size="small" type="danger" effect="dark" class="overdue-tag">
              超时
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="派工时间" width="170">
          <template #default="{ row }">{{ row.assignedAt || '—' }}</template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170" />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="goDetail(row)">详情</el-button>
            <el-button
              v-if="row.status === 'ASSIGNED' && row.assigneeId === auth.user?.id"
              link
              type="success"
              size="small"
              @click="onAccept(row)"
            >
              接单
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无指派给您的工单" :image-size="80" />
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
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import { acceptWorkOrder, pageMyWorkOrders } from '@/api/workorder'
import { useAuthStore } from '@/stores/auth'
import { useMetaStore } from '@/stores/meta'
import { isOverdue } from '@/utils/workorder'
import type { WorkOrderItem, WorkOrderStatusValue } from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const metaStore = useMetaStore()

const statusOptions = computed(() => metaStore.options('workOrderStatus'))
const loading = ref(false)
const rows = ref<WorkOrderItem[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10 })
const statusFilter = ref<WorkOrderStatusValue[]>([])
const nowMs = ref(Date.now())

function initStatusFromUrl() {
  const raw = route.query.status
  if (typeof raw !== 'string' || !raw) return
  statusFilter.value = raw.split(',').filter(Boolean) as WorkOrderStatusValue[]
}

initStatusFromUrl()

let clockTimer: number | undefined
onMounted(() => {
  clockTimer = window.setInterval(() => {
    nowMs.value = Date.now()
  }, 30000)
  loadData()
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

async function loadData() {
  loading.value = true
  try {
    const page = await pageMyWorkOrders({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      status: statusFilter.value.length ? statusFilter.value : undefined
    })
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
  statusFilter.value = []
  query.pageNum = 1
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

function goDetail(row: WorkOrderItem) {
  router.push(`/workorder/${row.id}`)
}

async function onAccept(row: WorkOrderItem) {
  try {
    await ElMessageBox.confirm(`确认接单并开始维修工单 ${row.orderNo}？`, '接单确认', {
      confirmButtonText: '确认接单',
      cancelButtonText: '取消',
      type: 'info'
    })
  } catch {
    return
  }
  try {
    await acceptWorkOrder(row.id)
    ElMessage.success('接单成功，工单已进入维修中')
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

.equipment-name {
  font-weight: 500;
  line-height: 1.5;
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
