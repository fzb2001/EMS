<template>
  <div v-loading="loading" class="page-container">
    <template v-if="detail">
      <el-card shadow="never">
        <div class="detail-header">
          <div>
            <el-button link :icon="ArrowLeft" class="back-button" @click="goBack">返回{{ backLabel }}</el-button>
            <div class="title-row">
              <span class="detail-title">{{ detail.orderNo }}</span>
              <el-tag :type="statusTagType(detail.status)">{{ detail.statusLabel }}</el-tag>
              <el-tag :type="priorityTagType(detail.priority)">{{ detail.priorityLabel }}</el-tag>
              <el-tag v-if="overdue" type="danger" effect="dark">超时</el-tag>
              <el-tag v-if="detail.shortageFlag" type="warning">缺件待补</el-tag>
            </div>
          </div>
          <div class="header-actions">
            <el-button v-if="canAssign" type="primary" @click="openAssign('assign')">派工</el-button>
            <el-button v-if="canReassign" type="primary" @click="openAssign('reassign')">转派</el-button>
            <el-button v-if="canAccept" type="success" @click="onAccept">接单</el-button>
            <el-button v-if="canCancel" type="danger" plain @click="cancelVisible = true">
              {{ isManager ? '取消工单' : '撤销报修' }}
            </el-button>
          </div>
        </div>
      </el-card>

      <el-row :gutter="16" class="detail-row">
        <el-col :span="15">
          <el-card shadow="never">
            <template #header>
              <span class="section-title">基本信息</span>
            </template>
            <el-descriptions :column="2" border>
              <el-descriptions-item label="设备">
                {{ detail.equipment?.name || '—' }}
                <span v-if="detail.equipment?.code" class="muted">（{{ detail.equipment.code }}）</span>
              </el-descriptions-item>
              <el-descriptions-item label="所属车间">{{ detail.deptName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="工单类型">{{ detail.orderTypeLabel }}</el-descriptions-item>
              <el-descriptions-item label="当前状态">{{ detail.statusLabel }}</el-descriptions-item>
              <el-descriptions-item label="技术员">{{ detail.assigneeName || '未派工' }}</el-descriptions-item>
              <el-descriptions-item label="派工时间">{{ detail.assignedAt || '—' }}</el-descriptions-item>
              <el-descriptions-item label="接单时间">{{ detail.acceptedAt || '—' }}</el-descriptions-item>
              <el-descriptions-item label="创建时间">{{ detail.createdAt }}</el-descriptions-item>
              <el-descriptions-item v-if="detail.cancelledAt" label="取消时间">
                {{ detail.cancelledAt }}
              </el-descriptions-item>
              <el-descriptions-item v-if="detail.cancelReason" label="取消原因" :span="2">
                {{ detail.cancelReason }}
              </el-descriptions-item>
            </el-descriptions>

            <template v-if="detail.request">
              <el-divider content-position="left">报修信息</el-divider>
              <el-descriptions :column="2" border>
                <el-descriptions-item label="报修单号">{{ detail.request.requestNo }}</el-descriptions-item>
                <el-descriptions-item label="报修人">{{ detail.request.reporterName || '—' }}</el-descriptions-item>
                <el-descriptions-item label="优先级">{{ detail.request.priorityLabel }}</el-descriptions-item>
                <el-descriptions-item label="是否停机">
                  <el-tag size="small" :type="detail.request.isDowntime ? 'danger' : 'info'">
                    {{ detail.request.isDowntime ? '已停机' : '未停机' }}
                  </el-tag>
                </el-descriptions-item>
                <el-descriptions-item v-if="detail.request.isDowntime" label="停机开始时间" :span="2">
                  {{ detail.request.downtimeStart || '—' }}
                </el-descriptions-item>
                <el-descriptions-item label="故障描述" :span="2">
                  {{ detail.request.faultDesc }}
                </el-descriptions-item>
                <el-descriptions-item v-if="detail.request.photos.length" label="现场照片" :span="2">
                  <div class="photo-list">
                    <el-image
                      v-for="(photo, index) in detail.request.photos"
                      :key="photo"
                      :src="photo"
                      :preview-src-list="detail.request.photos"
                      :initial-index="index"
                      fit="cover"
                      class="photo-thumb"
                      preview-teleported
                    />
                  </div>
                </el-descriptions-item>
              </el-descriptions>
            </template>
          </el-card>

          <el-card shadow="never" class="detail-card">
            <template #header>
              <span class="section-title">维修记录</span>
            </template>
            <el-descriptions v-if="hasRepairRecord" :column="2" border>
              <el-descriptions-item label="故障原因" :span="2">{{ detail.faultCause || '—' }}</el-descriptions-item>
              <el-descriptions-item label="处理措施" :span="2">{{ detail.repairAction || '—' }}</el-descriptions-item>
              <el-descriptions-item label="实际工时">
                {{ detail.workHours != null ? `${detail.workHours} 小时` : '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="设备恢复时间">{{ detail.recoveryTime || '—' }}</el-descriptions-item>
              <el-descriptions-item label="停机时长">
                {{ detail.downtimeMinutes != null ? `${detail.downtimeMinutes} 分钟` : '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="驳回次数">{{ detail.rejectCount }}</el-descriptions-item>
              <el-descriptions-item v-if="detail.rejectReason" label="最近驳回原因" :span="2">
                {{ detail.rejectReason }}
              </el-descriptions-item>
            </el-descriptions>
            <el-empty v-else description="技术员尚未提交报完成" :image-size="70" />
          </el-card>

          <el-card shadow="never" class="detail-card">
            <template #header>
              <span class="section-title">时间线</span>
            </template>
            <el-timeline v-if="detail.logs.length">
              <el-timeline-item
                v-for="log in detail.logs"
                :key="log.id"
                :timestamp="log.createdAt"
                placement="top"
                :type="timelineType(log.action)"
              >
                <div class="timeline-item">
                  <span class="timeline-action">{{ log.actionLabel }}</span>
                  <span class="timeline-operator">{{ log.operatorName }}</span>
                  <span v-if="log.remark" class="timeline-remark">{{ log.remark }}</span>
                </div>
              </el-timeline-item>
            </el-timeline>
            <el-empty v-else description="暂无流转记录" :image-size="70" />
          </el-card>
        </el-col>

        <el-col :span="9">
          <el-card shadow="never">
            <template #header>
              <span class="section-title">设备信息</span>
            </template>
            <el-descriptions v-if="detail.equipment" :column="1" border>
              <el-descriptions-item label="设备名称">{{ detail.equipment.name }}</el-descriptions-item>
              <el-descriptions-item label="设备编码">{{ detail.equipment.code }}</el-descriptions-item>
              <el-descriptions-item label="设备分类">{{ detail.equipment.categoryName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="位置路径">{{ detail.equipment.locationPath || '—' }}</el-descriptions-item>
              <el-descriptions-item label="当前状态">
                {{ detail.equipment.statusLabel || detail.equipment.status }}
              </el-descriptions-item>
            </el-descriptions>
            <el-empty v-else description="设备信息不存在" :image-size="70" />
          </el-card>

          <el-card shadow="never" class="detail-card">
            <template #header>
              <span class="section-title">补充说明（{{ detail.supplements.length }}）</span>
            </template>
            <template v-if="detail.supplements.length">
              <div v-for="item in detail.supplements" :key="item.id" class="supplement-item">
                <div class="supplement-head">
                  <span class="supplement-no">{{ item.supplementNo }}</span>
                  <el-tag size="small" type="info">{{ item.status }}</el-tag>
                </div>
                <div class="supplement-desc">{{ item.supplementDesc }}</div>
                <div class="supplement-meta">
                  {{ item.applicantName || '—' }} · {{ item.createdAt }}
                  <span v-if="item.isProxy">（代行同意）</span>
                </div>
              </div>
            </template>
            <el-empty v-else description="暂无补充报修" :image-size="70" />
          </el-card>

          <el-card shadow="never" class="detail-card">
            <template #header>
              <span class="section-title">备件领用（{{ detail.usages.length }}）</span>
            </template>
            <template v-if="detail.usages.length">
              <div v-for="usage in detail.usages" :key="usage.id" class="usage-item">
                <span>{{ usage.partName || `备件#${usage.partId}` }} × {{ usage.quantity }}</span>
                <span class="muted">¥{{ Number(usage.amount).toFixed(2) }}</span>
              </div>
            </template>
            <el-empty v-else description="暂无备件领用记录" :image-size="70" />
          </el-card>
        </el-col>
      </el-row>
    </template>

    <el-card v-else-if="!loading" shadow="never">
      <el-empty :description="errorMessage || '工单不存在或无权访问'" :image-size="90">
        <el-button type="primary" @click="goBack">返回列表</el-button>
      </el-empty>
    </el-card>

    <el-dialog v-model="assignVisible" :title="assignMode === 'assign' ? '人工派工' : '转派工单'" width="460px">
      <el-form label-width="80px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ detail?.orderNo }}</span>
        </el-form-item>
        <el-form-item v-if="assignMode === 'reassign'" label="当前技术员">
          <span>{{ detail?.assigneeName || '—' }}</span>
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
        <el-button type="primary" :loading="submitting" @click="submitAssign">确定</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="cancelVisible" :title="isManager ? '取消工单' : '撤销报修'" width="460px">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ detail?.orderNo }}</span>
        </el-form-item>
        <el-form-item label="取消原因" required :error="cancelError">
          <el-input
            v-model="cancelReason"
            type="textarea"
            :rows="3"
            maxlength="255"
            show-word-limit
            placeholder="请填写取消原因"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="cancelVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="submitCancel">确认取消</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft } from '@element-plus/icons-vue'
import { fetchTechnicians } from '@/api/system'
import {
  acceptWorkOrder,
  assignWorkOrder,
  cancelWorkOrder,
  getWorkOrder,
  reassignWorkOrder
} from '@/api/workorder'
import { useAuthStore } from '@/stores/auth'
import { isOverdue } from '@/utils/workorder'
import type { UserOption, WorkOrderDetail } from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const detail = ref<WorkOrderDetail | null>(null)
const errorMessage = ref('')
const technicians = ref<UserOption[]>([])
const nowMs = ref(Date.now())
const submitting = ref(false)

let clockTimer: number | undefined

const isManager = computed(() => auth.role === 'EQUIP_MANAGER')
const isAssignee = computed(() => detail.value?.assigneeId === auth.user?.id)
const isReporter = computed(
  () => auth.role === 'OPERATOR' && detail.value?.request?.reporterId === auth.user?.id
)
const overdue = computed(() => (detail.value ? isOverdue(detail.value, nowMs.value) : false))
const canAssign = computed(() => isManager.value && detail.value?.status === 'PENDING')
const canReassign = computed(() => isManager.value && detail.value?.status === 'ASSIGNED')
const canAccept = computed(
  () => auth.role === 'TECHNICIAN' && detail.value?.status === 'ASSIGNED' && isAssignee.value
)
const canCancel = computed(() => {
  const status = detail.value?.status
  if (status !== 'PENDING' && status !== 'ASSIGNED') {
    return false
  }
  return isManager.value || isReporter.value
})
const backLabel = computed(() => (auth.role === 'TECHNICIAN' ? '我的工单' : '工单管理'))
const hasRepairRecord = computed(() => {
  const d = detail.value
  if (!d) return false
  return Boolean(d.faultCause || d.repairAction || d.workHours != null || d.recoveryTime || d.downtimeMinutes != null)
})

onMounted(() => {
  clockTimer = window.setInterval(() => {
    nowMs.value = Date.now()
  }, 30000)
  loadData()
  if (isManager.value) {
    fetchTechnicians()
      .then((list) => (technicians.value = list))
      .catch(() => undefined)
  }
})

onUnmounted(() => {
  if (clockTimer) {
    window.clearInterval(clockTimer)
  }
})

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

function timelineType(action: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  switch (action) {
    case 'CREATE':
      return 'primary'
    case 'ASSIGN':
    case 'REASSIGN':
      return 'info'
    case 'ACCEPT':
      return 'warning'
    case 'CONFIRM':
      return 'success'
    case 'REJECT':
    case 'CANCEL':
      return 'danger'
    default:
      return 'info'
  }
}

async function loadData() {
  loading.value = true
  errorMessage.value = ''
  try {
    detail.value = await getWorkOrder(Number(route.params.id))
  } catch (error) {
    detail.value = null
    errorMessage.value = error instanceof Error ? error.message : '工单加载失败'
  } finally {
    loading.value = false
  }
}

function goBack() {
  router.push(auth.role === 'TECHNICIAN' ? '/workorder/my' : '/workorder/list')
}

async function handleConflict(error: unknown) {
  if ((error as { code?: number })?.code === 409) {
    try {
      await ElMessageBox.confirm('工单已被他人更新，是否刷新？', '提示', {
        confirmButtonText: '刷新',
        cancelButtonText: '取消',
        type: 'warning'
      })
      await loadData()
    } catch {
      // 用户取消刷新
    }
  }
}

// ---------- 派工 / 转派 ----------
const assignVisible = ref(false)
const assignMode = ref<'assign' | 'reassign'>('assign')
const assignForm = reactive({
  assigneeId: null as number | null,
  remark: ''
})

function openAssign(mode: 'assign' | 'reassign') {
  assignMode.value = mode
  assignForm.assigneeId = null
  assignForm.remark = ''
  assignVisible.value = true
}

async function submitAssign() {
  if (!detail.value) return
  if (!assignForm.assigneeId) {
    ElMessage.warning('请选择技术员')
    return
  }
  submitting.value = true
  try {
    const payload = { assigneeId: assignForm.assigneeId, remark: assignForm.remark.trim() || undefined }
    if (assignMode.value === 'assign') {
      await assignWorkOrder(detail.value.id, payload)
      ElMessage.success('派工成功')
    } else {
      await reassignWorkOrder(detail.value.id, payload)
      ElMessage.success('转派成功')
    }
    assignVisible.value = false
    await loadData()
  } catch (error) {
    await handleConflict(error)
  } finally {
    submitting.value = false
  }
}

// ---------- 接单 ----------
async function onAccept() {
  if (!detail.value) return
  try {
    await ElMessageBox.confirm('确认接单并开始维修？', '接单确认', {
      confirmButtonText: '确认接单',
      cancelButtonText: '取消',
      type: 'info'
    })
  } catch {
    return
  }
  submitting.value = true
  try {
    await acceptWorkOrder(detail.value.id)
    ElMessage.success('接单成功，工单已进入维修中')
    await loadData()
  } catch (error) {
    await handleConflict(error)
  } finally {
    submitting.value = false
  }
}

// ---------- 取消 / 撤销 ----------
const cancelVisible = ref(false)
const cancelReason = ref('')
const cancelError = ref('')

async function submitCancel() {
  if (!detail.value) return
  if (!cancelReason.value.trim()) {
    cancelError.value = '请填写取消原因'
    return
  }
  cancelError.value = ''
  submitting.value = true
  try {
    await cancelWorkOrder(detail.value.id, { reason: cancelReason.value.trim() })
    ElMessage.success(isManager.value ? '工单已取消' : '报修已撤销')
    cancelVisible.value = false
    cancelReason.value = ''
    await loadData()
  } catch (error) {
    await handleConflict(error)
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.detail-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.back-button {
  padding: 0;
  margin-bottom: 6px;
}

.title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.detail-title {
  font-size: 20px;
  font-weight: 600;
}

.header-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.detail-row {
  margin-top: 16px;
}

.detail-card {
  margin-top: 16px;
}

.section-title {
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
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

.timeline-item {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.timeline-action {
  font-weight: 600;
}

.timeline-operator {
  color: #606266;
}

.timeline-remark {
  color: #909399;
  font-size: 12px;
}

.supplement-item + .supplement-item,
.usage-item + .usage-item {
  margin-top: 10px;
}

.supplement-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.supplement-no {
  font-weight: 600;
  font-size: 13px;
}

.supplement-desc {
  margin: 6px 0;
  color: #606266;
  font-size: 13px;
}

.supplement-meta {
  color: #909399;
  font-size: 12px;
}

.usage-item {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
}
</style>
