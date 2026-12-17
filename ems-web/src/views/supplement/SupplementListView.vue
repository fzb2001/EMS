<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">补充报修</span>
            <span class="card-sub">待我处理（主报修人待同意 + 可代行）与全部记录</span>
          </div>
          <el-button :icon="Refresh" @click="refreshAll">刷新</el-button>
        </div>
      </template>

      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <el-tab-pane name="pending">
          <template #label>
            <span>待我处理</span>
            <el-badge v-if="pending.length" :value="pending.length" type="danger" class="tab-badge" />
          </template>
          <div v-loading="pendingLoading" class="pending-list">
            <template v-if="pending.length">
              <div v-for="item in pending" :key="item.id" class="pending-card">
                <div class="pending-head">
                  <div class="pending-title">
                    <span class="supplement-no">{{ item.supplementNo }}</span>
                    <el-tag size="small" type="warning">{{ item.statusLabel }}</el-tag>
                    <el-tag v-if="item.canProxy" size="small" type="warning" effect="dark">代行处理</el-tag>
                    <span v-if="item.proxyReason" class="proxy-reason">{{ proxyText(item.proxyReason) }}</span>
                  </div>
                  <span class="waiting">已等待 {{ waitingText(item.createdAt) }}</span>
                </div>
                <div class="pending-meta">
                  <span>申请人：{{ item.applicantName || '—' }}</span>
                  <span>设备：{{ item.equipmentName || '—' }}</span>
                  <span>
                    关联工单：
                    <el-button link type="primary" size="small" @click="goOrder(item)">
                      {{ item.orderNo || `#${item.workOrderId}` }}
                    </el-button>
                  </span>
                  <span>主报修人：{{ item.reporterName || '—' }}</span>
                </div>
                <div class="pending-desc">{{ item.supplementDesc }}</div>
                <div v-if="item.photos.length" class="photo-list">
                  <el-image
                    v-for="(photo, index) in item.photos"
                    :key="photo"
                    :src="photo"
                    :preview-src-list="item.photos"
                    :initial-index="index"
                    fit="cover"
                    class="photo-thumb"
                    preview-teleported
                  />
                </div>
                <div class="pending-actions">
                  <el-button v-if="item.canWithdraw" size="small" @click="onWithdraw(item)">撤回</el-button>
                  <template v-if="item.canApprove">
                    <el-button size="small" type="danger" plain @click="onReject(item)">拒绝</el-button>
                    <el-button size="small" type="primary" @click="onApprove(item)">同意并入</el-button>
                  </template>
                  <span v-else-if="!item.canWithdraw" class="muted">当前账号不可处理该补充报修</span>
                </div>
              </div>
            </template>
            <el-empty v-else-if="!pendingLoading" description="暂无待处理的补充报修" :image-size="80" />
          </div>
        </el-tab-pane>

        <el-tab-pane name="all" label="全部记录">
          <el-form :inline="true" class="filter-form" @submit.prevent>
            <el-form-item label="状态">
              <el-select v-model="filters.status" placeholder="全部" clearable style="width: 140px">
                <el-option
                  v-for="opt in statusOptions"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="关键字">
              <el-input
                v-model="filters.keyword"
                placeholder="单号 / 说明 / 设备 / 申请人"
                clearable
                style="width: 220px"
                @keyup.enter="onSearch"
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
              <el-button :icon="Refresh" @click="onReset">重置</el-button>
            </el-form-item>
          </el-form>

          <el-table v-loading="allLoading" :data="rows" border stripe>
            <el-table-column prop="supplementNo" label="补充单号" width="170" />
            <el-table-column label="关联工单" width="170">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="goOrder(row as SupplementRecord)">
                  {{ row.orderNo || `#${row.workOrderId}` }}
                </el-button>
              </template>
            </el-table-column>
            <el-table-column label="设备" min-width="140">
              <template #default="{ row }">
                <div>{{ row.equipmentName || '—' }}</div>
                <div class="muted">{{ row.equipmentCode || '' }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="applicantName" label="申请人" width="100" />
            <el-table-column prop="supplementDesc" label="补充说明" min-width="200" show-overflow-tooltip />
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tooltip
                  v-if="row.status === 'INVALID'"
                  content="原工单已关闭或取消"
                  placement="top"
                >
                  <el-tag size="small" type="info" class="invalid-tag">{{ row.statusLabel }}</el-tag>
                </el-tooltip>
                <el-tag v-else size="small" :type="statusTagType(row.status)">{{ row.statusLabel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="处理人" width="150">
              <template #default="{ row }">
                <template v-if="row.approvedByName">
                  <span>{{ row.approvedByName }}</span>
                  <el-tag v-if="row.isProxy" size="small" type="warning" class="proxy-tag">代行</el-tag>
                </template>
                <span v-else>—</span>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="提交时间" width="170" />
            <el-table-column label="操作" width="80" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openDetail(row as SupplementRecord)">
                  详情
                </el-button>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="暂无补充报修记录" :image-size="80" />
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
              @current-change="loadAll"
              @size-change="onSizeChange"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="detailVisible" title="补充报修详情" width="560px">
      <template v-if="current">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="补充单号">{{ current.supplementNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ current.statusLabel }}</el-descriptions-item>
          <el-descriptions-item label="申请人">{{ current.applicantName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="设备">{{ current.equipmentName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="关联工单">{{ current.orderNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="主报修人">{{ current.reporterName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="补充说明" :span="2">{{ current.supplementDesc }}</el-descriptions-item>
          <el-descriptions-item v-if="current.approvedByName" label="处理人">
            {{ current.approvedByName }}
            <el-tag v-if="current.isProxy" size="small" type="warning" class="proxy-tag">代行</el-tag>
          </el-descriptions-item>
          <el-descriptions-item v-if="current.approvedAt" label="处理时间">
            {{ current.approvedAt }}
          </el-descriptions-item>
          <el-descriptions-item v-if="current.rejectReason" label="拒绝原因" :span="2">
            {{ current.rejectReason }}
          </el-descriptions-item>
          <el-descriptions-item v-if="current.photos.length" label="照片" :span="2">
            <div class="photo-list">
              <el-image
                v-for="(photo, index) in current.photos"
                :key="photo"
                :src="photo"
                :preview-src-list="current.photos"
                :initial-index="index"
                fit="cover"
                class="photo-thumb"
                preview-teleported
              />
            </div>
          </el-descriptions-item>
        </el-descriptions>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import {
  approveSupplement,
  fetchPendingSupplements,
  pageSupplements,
  rejectSupplement,
  withdrawSupplement
} from '@/api/supplement'
import { useMetaStore } from '@/stores/meta'
import type { SupplementRecord, SupplementStatusValue } from '@/types'

const router = useRouter()
const metaStore = useMetaStore()
const statusOptions = computed(() => metaStore.options('supplementStatus'))

const activeTab = ref<'pending' | 'all'>('pending')
const pendingLoading = ref(false)
const pending = ref<SupplementRecord[]>([])
const allLoading = ref(false)
const rows = ref<SupplementRecord[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({ status: '' as SupplementStatusValue | '', keyword: '' })
const detailVisible = ref(false)
const current = ref<SupplementRecord | null>(null)

function statusTagType(status: string): 'warning' | 'success' | 'danger' | 'info' | 'primary' {
  switch (status) {
    case 'PENDING_APPROVAL':
      return 'warning'
    case 'MERGED':
      return 'success'
    case 'REJECTED':
      return 'danger'
    case 'WITHDRAWN':
    case 'INVALID':
      return 'info'
    default:
      return 'primary'
  }
}

function proxyText(reason: string): string {
  return reason === 'REPORTER_INACTIVE' ? '主报修人已停用' : '主报修人超过 4 小时未处理'
}

function waitingText(createdAt: string): string {
  const created = new Date(createdAt.replace(' ', 'T')).getTime()
  if (Number.isNaN(created)) return '—'
  const minutes = Math.max(0, Math.floor((Date.now() - created) / 60000))
  if (minutes < 60) return `${minutes} 分钟`
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  return rest > 0 ? `${hours} 小时 ${rest} 分钟` : `${hours} 小时`
}

async function loadPending() {
  pendingLoading.value = true
  try {
    pending.value = await fetchPendingSupplements()
  } catch {
    pending.value = []
  } finally {
    pendingLoading.value = false
  }
}

async function loadAll() {
  allLoading.value = true
  try {
    const page = await pageSupplements({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      status: filters.status || undefined,
      keyword: filters.keyword.trim() || undefined
    })
    rows.value = page.list
    total.value = page.total
  } catch {
    // 拦截器已提示
  } finally {
    allLoading.value = false
  }
}

function onTabChange() {
  if (activeTab.value === 'pending') {
    loadPending()
  } else {
    loadAll()
  }
}

function onSearch() {
  query.pageNum = 1
  loadAll()
}

function onReset() {
  filters.status = ''
  filters.keyword = ''
  query.pageNum = 1
  loadAll()
}

function onSizeChange() {
  query.pageNum = 1
  loadAll()
}

async function refreshAll() {
  await loadPending()
  if (activeTab.value === 'all') {
    await loadAll()
  } else {
    loadAll()
  }
}

function goOrder(item: SupplementRecord) {
  router.push(`/workorder/${item.workOrderId}`)
}

function openDetail(item: SupplementRecord) {
  current.value = item
  detailVisible.value = true
}

async function onApprove(item: SupplementRecord) {
  const proxyNote = item.canProxy ? `（代 ${item.reporterName || '主报修人'} 同意）` : ''
  try {
    await ElMessageBox.confirm(
      `确认将该补充报修并入工单 ${item.orderNo || ''} 吗？${proxyNote}`,
      '同意并入',
      { confirmButtonText: '同意并入', cancelButtonText: '取消', type: 'info' }
    )
  } catch {
    return
  }
  try {
    await approveSupplement(item.id)
    ElMessage.success('已同意并入工单')
    await refreshAll()
  } catch {
    // 拦截器已提示
  }
}

async function onReject(item: SupplementRecord) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('请填写拒绝原因', '拒绝补充报修', {
      confirmButtonText: '确认拒绝',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPlaceholder: '请说明拒绝原因',
      inputValidator: (value) => (value && value.trim() ? true : '请填写拒绝原因')
    })
    reason = result.value.trim()
  } catch {
    return
  }
  try {
    await rejectSupplement(item.id, reason)
    ElMessage.success('已拒绝该补充报修')
    await refreshAll()
  } catch {
    // 拦截器已提示
  }
}

async function onWithdraw(item: SupplementRecord) {
  try {
    await ElMessageBox.confirm('确定撤回这条补充报修吗？撤回后可重新提交。', '撤回补充报修', {
      confirmButtonText: '撤回',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await withdrawSupplement(item.id)
    ElMessage.success('已撤回')
    await refreshAll()
  } catch {
    // 拦截器已提示
  }
}

onMounted(() => {
  metaStore.loadEnums().catch(() => undefined)
  loadPending()
  loadAll()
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

.tab-badge {
  margin-left: 6px;
  transform: translateY(-2px);
}

.pending-list {
  min-height: 160px;
}

.pending-card {
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 14px 16px;
  margin-bottom: 12px;
  background: #fff;
}

.pending-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.pending-title {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.supplement-no {
  font-weight: 600;
  font-size: 15px;
}

.proxy-reason {
  font-size: 12px;
  color: #e6a23c;
}

.waiting {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.pending-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  margin-top: 10px;
  font-size: 13px;
  color: #606266;
}

.pending-desc {
  margin-top: 10px;
  padding: 10px 12px;
  background: #f5f7fa;
  border-radius: 6px;
  line-height: 1.7;
  color: #303133;
  white-space: pre-wrap;
  word-break: break-word;
}

.pending-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 12px;
}

.photo-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}

.photo-thumb {
  width: 72px;
  height: 72px;
  border-radius: 6px;
  border: 1px solid #ebeef5;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.invalid-tag {
  color: #909399;
}

.proxy-tag {
  margin-left: 4px;
}
</style>
