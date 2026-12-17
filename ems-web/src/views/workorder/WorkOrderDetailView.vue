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
              <el-tag v-if="detail.status === 'CLOSED' && detail.shortageFlag" type="warning" effect="plain">
                缺件关闭
              </el-tag>
            </div>
          </div>
          <div class="header-actions">
            <el-button v-if="canAssign" type="primary" @click="openAssign('assign')">派工</el-button>
            <el-button v-if="canReassign" type="primary" @click="openAssign('reassign')">转派</el-button>
            <el-button v-if="canAccept" type="success" @click="onAccept">接单</el-button>
            <el-button v-if="canComplete" type="primary" @click="openComplete">报完成</el-button>
            <el-button v-if="canUseParts" @click="openUsage">领用备件</el-button>
            <el-button v-if="canShortage" @click="openShortage">
              {{ detail.shortageFlag ? '取消缺件标记' : '标记缺件' }}
            </el-button>
            <el-button v-if="canConfirm" type="success" @click="onConfirm">确认关闭</el-button>
            <el-button v-if="canConfirm" type="danger" plain @click="openReject">驳回</el-button>
            <el-button v-if="canChangePriority" @click="openPriority">调整优先级</el-button>
            <el-button v-if="canCancel" type="danger" plain @click="openCancel">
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
              <el-descriptions-item v-if="detail.equipmentRestored != null && detail.cancelledAt" label="取消时设备状态" :span="2">
                <el-tag size="small" :type="detail.equipmentRestored === 1 ? 'success' : 'warning'">
                  {{ detail.equipmentRestored === 1 ? '设备已恢复运行' : '保持维修中' }}
                </el-tag>
              </el-descriptions-item>
            </el-descriptions>

            <template v-if="!detail.request && detail.orderType === 'PM'">
              <el-divider content-position="left">预防性维护</el-divider>
              <p class="muted pm-tip">本工单由 PM 计划到期自动生成，无报修单信息；确认人仅限设备管理员。</p>
            </template>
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
                  <el-tag size="small" :type="supplementTagType(item.status)">
                    {{ metaStore.labelOf('supplementStatus', item.status) }}
                  </el-tag>
                </div>
                <div class="supplement-desc">{{ item.supplementDesc }}</div>
                <div class="supplement-meta">
                  {{ item.applicantName || '—' }} · {{ item.createdAt }}
                  <span v-if="item.approvedByName"> · 处理人 {{ item.approvedByName }}</span>
                  <span v-if="item.isProxy">（代行同意）</span>
                </div>
              </div>
            </template>
            <el-empty v-else description="暂无补充报修" :image-size="70" />
          </el-card>

          <el-card shadow="never" class="detail-card">
            <template #header>
              <div class="usage-header">
                <span class="section-title">备件领用（{{ detail.usages.length }}）</span>
                <span v-if="detail.usages.length" class="usage-total">
                  合计 ¥{{ usageTotal.toFixed(2) }}
                </span>
              </div>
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

    <!-- 派工 / 转派 -->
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

    <!-- 取消 / 撤销 -->
    <el-dialog v-model="cancelVisible" :title="isManager ? '取消工单' : '撤销报修'" width="480px">
      <el-form label-width="110px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ detail?.orderNo }}</span>
        </el-form-item>
        <el-form-item v-if="cancelNeedsRestored" label="设备状态" required :error="cancelRestoredError">
          <el-radio-group v-model="cancelRestored" @change="cancelRestoredError = ''">
            <el-radio :value="true">设备已恢复运行</el-radio>
            <el-radio :value="false">保持维修中</el-radio>
          </el-radio-group>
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

    <!-- 报完成 -->
    <el-dialog v-model="completeVisible" title="报完成" width="560px" @closed="resetComplete">
      <el-form label-width="110px" @submit.prevent>
        <el-form-item label="故障原因" required :error="completeErrors.faultCause">
          <el-input
            v-model="completeForm.faultCause"
            type="textarea"
            :rows="2"
            maxlength="500"
            placeholder="至少 5 个字符，如：主轴前轴承磨损导致异响"
            @input="completeErrors.faultCause = ''"
          />
        </el-form-item>
        <el-form-item label="处理措施" required :error="completeErrors.repairAction">
          <el-input
            v-model="completeForm.repairAction"
            type="textarea"
            :rows="3"
            maxlength="1000"
            placeholder="至少 5 个字符，如：更换主轴前轴承并试运行"
            @input="completeErrors.repairAction = ''"
          />
        </el-form-item>
        <el-form-item label="实际工时(h)" required :error="completeErrors.workHours">
          <el-input-number
            v-model="completeForm.workHours"
            :min="0.1"
            :max="720"
            :step="0.5"
            :precision="1"
            style="width: 180px"
            @change="completeErrors.workHours = ''"
          />
        </el-form-item>
        <el-form-item
          v-if="detail?.request?.isDowntime"
          label="设备恢复时间"
          required
          :error="completeErrors.recoveryTime"
        >
          <el-date-picker
            v-model="completeForm.recoveryTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            format="YYYY-MM-DD HH:mm:ss"
            placeholder="选择设备恢复运行时间"
            :disabled-date="disabledRecoveryDate"
            style="width: 220px"
            @change="completeErrors.recoveryTime = ''"
          />
          <div class="muted field-tip">
            停机开始：{{ detail?.request?.downtimeStart || '—' }}，恢复时间不早于停机开始且不晚于当前时间
          </div>
        </el-form-item>
        <div v-if="completeErrors.form" class="form-error">{{ completeErrors.form }}</div>
      </el-form>
      <template #footer>
        <el-button @click="completeVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitComplete">提交报完成</el-button>
      </template>
    </el-dialog>

    <!-- 领用备件 -->
    <el-dialog v-model="usageVisible" title="领用备件" width="500px" @closed="resetUsage">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ detail?.orderNo }}</span>
        </el-form-item>
        <el-form-item label="备件" required :error="usageErrors.partId">
          <el-select
            v-model="usageForm.partId"
            filterable
            placeholder="选择备件"
            style="width: 100%"
            @change="onUsagePartChange"
          >
            <el-option
              v-for="part in parts"
              :key="part.id"
              :label="`${part.name}（${part.spec || '无规格'}） 库存 ${part.stockQty}`"
              :value="part.id"
              :disabled="part.stockQty <= 0"
            />
          </el-select>
          <div v-if="selectedPart" class="muted field-tip">
            当前库存 {{ selectedPart.stockQty }} {{ selectedPart.unit }} · 单价 ¥{{ Number(selectedPart.price).toFixed(2) }}
          </div>
        </el-form-item>
        <el-form-item label="数量" required :error="usageErrors.quantity">
          <el-input-number
            v-model="usageForm.quantity"
            :min="1"
            :step="1"
            style="width: 180px"
            @change="usageErrors.quantity = ''"
          />
        </el-form-item>
        <div v-if="usageErrors.form" class="form-error">{{ usageErrors.form }}</div>
      </el-form>
      <template #footer>
        <el-button @click="usageVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitUsage">确认领用</el-button>
      </template>
    </el-dialog>

    <!-- 缺件标记 -->
    <el-dialog v-model="shortageVisible" title="缺件标记" width="460px">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ detail?.orderNo }}</span>
        </el-form-item>
        <el-form-item label="标记">
          <el-switch
            v-model="shortageForm.flag"
            active-text="缺件待补"
            inactive-text="取消缺件标记"
          />
        </el-form-item>
        <el-form-item label="缺件说明">
          <el-input
            v-model="shortageForm.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            placeholder="如：缺少主轴轴承，已申请采购"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="shortageVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitShortage">确定</el-button>
      </template>
    </el-dialog>

    <!-- 驳回 -->
    <el-dialog v-model="rejectVisible" title="驳回工单" width="480px">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ detail?.orderNo }}</span>
        </el-form-item>
        <el-form-item label="驳回原因" required :error="rejectError">
          <el-input
            v-model="rejectReason"
            type="textarea"
            :rows="3"
            maxlength="255"
            placeholder="请填写驳回原因"
            @input="rejectError = ''"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rejectVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="submitReject">确认驳回</el-button>
      </template>
    </el-dialog>

    <!-- 调整优先级 -->
    <el-dialog v-model="priorityVisible" title="调整优先级" width="460px">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="工单号">
          <span>{{ detail?.orderNo }}</span>
        </el-form-item>
        <el-form-item label="新优先级" required :error="priorityErrors.priority">
          <el-radio-group v-model="priorityForm.priority" @change="priorityErrors.priority = ''">
            <el-radio-button v-for="opt in priorityOptions" :key="opt.value" :value="opt.value">
              {{ opt.label }}
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="调整原因" required :error="priorityErrors.reason">
          <el-input
            v-model="priorityForm.reason"
            type="textarea"
            :rows="2"
            maxlength="255"
            placeholder="如：影响整线生产"
            @input="priorityErrors.reason = ''"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="priorityVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitPriority">确认调整</el-button>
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
import { pageParts, useSparePart } from '@/api/spare'
import {
  acceptWorkOrder,
  assignWorkOrder,
  cancelWorkOrder,
  changeWorkOrderPriority,
  completeWorkOrder,
  confirmWorkOrder,
  getWorkOrder,
  reassignWorkOrder,
  rejectWorkOrder,
  shortageWorkOrder
} from '@/api/workorder'
import { useAuthStore } from '@/stores/auth'
import { useMetaStore } from '@/stores/meta'
import { isOverdue } from '@/utils/workorder'
import type { Part, PriorityValue, UserOption, WorkOrderDetail } from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const metaStore = useMetaStore()

const loading = ref(false)
const detail = ref<WorkOrderDetail | null>(null)
const errorMessage = ref('')
const technicians = ref<UserOption[]>([])
const parts = ref<Part[]>([])
const nowMs = ref(Date.now())
const submitting = ref(false)

let clockTimer: number | undefined

const isManager = computed(() => auth.role === 'EQUIP_MANAGER')
const isAssignee = computed(() => detail.value?.assigneeId === auth.user?.id)
const isReporter = computed(
  () => auth.role === 'OPERATOR' && detail.value?.request?.reporterId === auth.user?.id
)
const isSupervisorOfDept = computed(
  () =>
    auth.role === 'OPERATOR' &&
    Boolean(auth.user?.isSupervisor) &&
    detail.value?.deptId != null &&
    detail.value?.deptId === auth.user?.deptId
)
const overdue = computed(() => (detail.value ? isOverdue(detail.value, nowMs.value) : false))
const priorityOptions = computed(() => metaStore.options('priority'))
const canAssign = computed(() => isManager.value && detail.value?.status === 'PENDING')
const canReassign = computed(() => isManager.value && detail.value?.status === 'ASSIGNED')
const canAccept = computed(
  () => auth.role === 'TECHNICIAN' && detail.value?.status === 'ASSIGNED' && isAssignee.value
)
const canComplete = computed(
  () => auth.role === 'TECHNICIAN' && detail.value?.status === 'IN_PROGRESS' && isAssignee.value
)
const canUseParts = computed(
  () =>
    auth.role === 'TECHNICIAN' &&
    isAssignee.value &&
    (detail.value?.status === 'IN_PROGRESS' || detail.value?.status === 'WAITING_CONFIRM')
)
const canShortage = computed(() => canUseParts.value)
const canConfirm = computed(() => {
  if (detail.value?.status !== 'WAITING_CONFIRM') {
    return false
  }
  // PM 工单仅设备管理员可确认/驳回；生产主管仅可确认本车间故障工单
  if (isManager.value) {
    return true
  }
  return detail.value.orderType === 'FAULT' && isSupervisorOfDept.value
})
const canChangePriority = computed(() => {
  const status = detail.value?.status
  return (
    isManager.value &&
    (status === 'PENDING' || status === 'ASSIGNED' || status === 'IN_PROGRESS' || status === 'WAITING_CONFIRM')
  )
})
const canCancel = computed(() => {
  const status = detail.value?.status
  if (!status || status === 'CLOSED' || status === 'CANCELLED') {
    return false
  }
  if (isManager.value) {
    return true
  }
  return isReporter.value && (status === 'PENDING' || status === 'ASSIGNED')
})
const cancelNeedsRestored = computed(() => {
  const status = detail.value?.status
  return (
    isManager.value &&
    (status === 'IN_PROGRESS' || status === 'WAITING_CONFIRM') &&
    Boolean(detail.value?.request?.isDowntime)
  )
})
const backLabel = computed(() => (auth.role === 'TECHNICIAN' ? '我的工单' : '工单管理'))
const hasRepairRecord = computed(() => {
  const d = detail.value
  if (!d) return false
  return Boolean(d.faultCause || d.repairAction || d.workHours != null || d.recoveryTime || d.downtimeMinutes != null)
})
const usageTotal = computed(() =>
  (detail.value?.usages ?? []).reduce((sum, item) => sum + Number(item.amount || 0), 0)
)

onMounted(() => {
  clockTimer = window.setInterval(() => {
    nowMs.value = Date.now()
  }, 30000)
  loadData()
  metaStore.loadEnums().catch(() => undefined)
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

function supplementTagType(status: string): 'warning' | 'success' | 'danger' | 'info' {
  if (status === 'PENDING_APPROVAL') return 'warning'
  if (status === 'MERGED') return 'success'
  if (status === 'REJECTED') return 'danger'
  return 'info'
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
    case 'COMPLETE':
      return 'primary'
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
    return true
  }
  return false
}

function errorMessageOf(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback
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

// ---------- 报完成 ----------
const completeVisible = ref(false)
const completeForm = reactive({
  faultCause: '',
  repairAction: '',
  workHours: 1 as number | undefined,
  recoveryTime: '' as string
})
const completeErrors = reactive({
  faultCause: '',
  repairAction: '',
  workHours: '',
  recoveryTime: '',
  form: ''
})

function resetComplete() {
  completeForm.faultCause = ''
  completeForm.repairAction = ''
  completeForm.workHours = 1
  completeForm.recoveryTime = ''
  completeErrors.faultCause = ''
  completeErrors.repairAction = ''
  completeErrors.workHours = ''
  completeErrors.recoveryTime = ''
  completeErrors.form = ''
}

function openComplete() {
  resetComplete()
  // 驳回后重新报完成时带出上次填写内容
  if (detail.value?.faultCause) completeForm.faultCause = detail.value.faultCause
  if (detail.value?.repairAction) completeForm.repairAction = detail.value.repairAction
  if (detail.value?.workHours != null) completeForm.workHours = Number(detail.value.workHours)
  completeVisible.value = true
}

function disabledRecoveryDate(date: Date): boolean {
  const startText = detail.value?.request?.downtimeStart
  if (startText) {
    const start = new Date(startText.replace(' ', 'T'))
    if (!Number.isNaN(start.getTime())) {
      const startDay = new Date(start.getFullYear(), start.getMonth(), start.getDate()).getTime()
      if (date.getTime() < startDay) return true
    }
  }
  const today = new Date()
  const nowDay = new Date(today.getFullYear(), today.getMonth(), today.getDate()).getTime()
  return date.getTime() > nowDay
}

function parseDateTime(text: string): number {
  const value = new Date(text.replace(' ', 'T')).getTime()
  return Number.isNaN(value) ? NaN : value
}

async function submitComplete() {
  if (!detail.value) return
  completeErrors.faultCause = ''
  completeErrors.repairAction = ''
  completeErrors.workHours = ''
  completeErrors.recoveryTime = ''
  completeErrors.form = ''
  const faultCause = completeForm.faultCause.trim()
  const repairAction = completeForm.repairAction.trim()
  if (faultCause.length < 5) {
    completeErrors.faultCause = '故障原因不能少于 5 个字符'
  }
  if (repairAction.length < 5) {
    completeErrors.repairAction = '处理措施不能少于 5 个字符'
  }
  const workHours = completeForm.workHours
  if (workHours == null || workHours <= 0 || workHours > 720) {
    completeErrors.workHours = '工时必须大于 0 且不超过 720 小时'
  }
  const isDowntime = Boolean(detail.value.request?.isDowntime)
  if (isDowntime) {
    if (!completeForm.recoveryTime) {
      completeErrors.recoveryTime = '请填写设备恢复时间'
    } else {
      const recovery = parseDateTime(completeForm.recoveryTime)
      const startText = detail.value.request?.downtimeStart
      if (startText) {
        const start = parseDateTime(startText)
        if (!Number.isNaN(start) && recovery < start) {
          completeErrors.recoveryTime = '恢复时间不能早于停机开始时间'
        }
      }
      if (!completeErrors.recoveryTime && recovery > Date.now()) {
        completeErrors.recoveryTime = '恢复时间不能晚于当前时间'
      }
    }
  }
  if (
    completeErrors.faultCause ||
    completeErrors.repairAction ||
    completeErrors.workHours ||
    completeErrors.recoveryTime
  ) {
    return
  }
  submitting.value = true
  try {
    await completeWorkOrder(detail.value.id, {
      faultCause,
      repairAction,
      workHours: workHours as number,
      recoveryTime: isDowntime ? completeForm.recoveryTime : undefined
    })
    ElMessage.success('已提交报完成，等待确认')
    completeVisible.value = false
    await loadData()
  } catch (error) {
    if (!(await handleConflict(error))) {
      completeErrors.form = errorMessageOf(error, '提交失败，请稍后重试')
    }
  } finally {
    submitting.value = false
  }
}

// ---------- 领用备件 ----------
const usageVisible = ref(false)
const usageForm = reactive({ partId: null as number | null, quantity: 1 as number | undefined })
const usageErrors = reactive({ partId: '', quantity: '', form: '' })
const selectedPart = computed(() => parts.value.find((item) => item.id === usageForm.partId) ?? null)

function resetUsage() {
  usageForm.partId = null
  usageForm.quantity = 1
  usageErrors.partId = ''
  usageErrors.quantity = ''
  usageErrors.form = ''
}

async function openUsage() {
  resetUsage()
  usageVisible.value = true
  try {
    const page = await pageParts({ pageNum: 1, pageSize: 100 })
    parts.value = page.list
  } catch {
    parts.value = []
  }
}

function onUsagePartChange() {
  usageErrors.partId = ''
  usageErrors.form = ''
}

async function submitUsage() {
  if (!detail.value) return
  usageErrors.partId = ''
  usageErrors.quantity = ''
  usageErrors.form = ''
  if (!usageForm.partId) {
    usageErrors.partId = '请选择备件'
    return
  }
  if (usageForm.quantity == null || usageForm.quantity <= 0) {
    usageErrors.quantity = '领用数量必须大于 0'
    return
  }
  submitting.value = true
  try {
    const result = await useSparePart({
      workOrderId: detail.value.id,
      partId: usageForm.partId,
      quantity: usageForm.quantity
    })
    ElMessage.success(`领用成功，库存剩余 ${result.stockQtyAfter}`)
    usageVisible.value = false
    await loadData()
  } catch (error) {
    // 库存不足等失败：保留弹窗与已填内容，展示后端 message
    usageErrors.form = errorMessageOf(error, '领用失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

// ---------- 缺件标记 ----------
const shortageVisible = ref(false)
const shortageForm = reactive({ flag: true, remark: '' })

function openShortage() {
  shortageForm.flag = !detail.value?.shortageFlag
  shortageForm.remark = ''
  shortageVisible.value = true
}

async function submitShortage() {
  if (!detail.value) return
  submitting.value = true
  try {
    await shortageWorkOrder(detail.value.id, {
      flag: shortageForm.flag,
      remark: shortageForm.remark.trim() || undefined
    })
    ElMessage.success(shortageForm.flag ? '已标记缺件待补' : '已取消缺件标记')
    shortageVisible.value = false
    await loadData()
  } catch (error) {
    await handleConflict(error)
  } finally {
    submitting.value = false
  }
}

// ---------- 确认 / 驳回 ----------
async function onConfirm() {
  if (!detail.value) return
  try {
    await ElMessageBox.confirm(
      '确认该工单已修复并关闭？确认后将释放设备锁并恢复设备状态。',
      '确认关闭',
      { confirmButtonText: '确认关闭', cancelButtonText: '取消', type: 'success' }
    )
  } catch {
    return
  }
  submitting.value = true
  try {
    await confirmWorkOrder(detail.value.id)
    ElMessage.success('工单已确认关闭')
    await loadData()
  } catch (error) {
    await handleConflict(error)
  } finally {
    submitting.value = false
  }
}

const rejectVisible = ref(false)
const rejectReason = ref('')
const rejectError = ref('')

function openReject() {
  rejectReason.value = ''
  rejectError.value = ''
  rejectVisible.value = true
}

async function submitReject() {
  if (!detail.value) return
  if (!rejectReason.value.trim()) {
    rejectError.value = '请填写驳回原因'
    return
  }
  rejectError.value = ''
  submitting.value = true
  try {
    await rejectWorkOrder(detail.value.id, rejectReason.value.trim())
    ElMessage.success('工单已驳回，退回维修中')
    rejectVisible.value = false
    await loadData()
  } catch (error) {
    if (!(await handleConflict(error))) {
      rejectError.value = errorMessageOf(error, '驳回失败，请稍后重试')
    }
  } finally {
    submitting.value = false
  }
}

// ---------- 调整优先级 ----------
const priorityVisible = ref(false)
const priorityForm = reactive({ priority: 'NORMAL' as PriorityValue, reason: '' })
const priorityErrors = reactive({ priority: '', reason: '' })

function openPriority() {
  priorityForm.priority = detail.value?.priority ?? 'NORMAL'
  priorityForm.reason = ''
  priorityErrors.priority = ''
  priorityErrors.reason = ''
  priorityVisible.value = true
}

async function submitPriority() {
  if (!detail.value) return
  priorityErrors.priority = ''
  priorityErrors.reason = ''
  if (!priorityForm.priority) {
    priorityErrors.priority = '请选择优先级'
    return
  }
  if (!priorityForm.reason.trim()) {
    priorityErrors.reason = '请填写调整原因'
    return
  }
  submitting.value = true
  try {
    await changeWorkOrderPriority(detail.value.id, {
      priority: priorityForm.priority,
      reason: priorityForm.reason.trim()
    })
    ElMessage.success('优先级已调整')
    priorityVisible.value = false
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
const cancelRestored = ref<boolean | null>(null)
const cancelRestoredError = ref('')

function openCancel() {
  cancelReason.value = ''
  cancelError.value = ''
  cancelRestored.value = null
  cancelRestoredError.value = ''
  cancelVisible.value = true
}

async function submitCancel() {
  if (!detail.value) return
  cancelError.value = ''
  cancelRestoredError.value = ''
  if (!cancelReason.value.trim()) {
    cancelError.value = '请填写取消原因'
  }
  if (cancelNeedsRestored.value && cancelRestored.value == null) {
    cancelRestoredError.value = '请选择设备是否已恢复运行'
  }
  if (cancelError.value || cancelRestoredError.value) {
    return
  }
  submitting.value = true
  try {
    const payload: { reason: string; equipmentRestored?: boolean } = {
      reason: cancelReason.value.trim()
    }
    if (cancelNeedsRestored.value && cancelRestored.value != null) {
      payload.equipmentRestored = cancelRestored.value
    }
    await cancelWorkOrder(detail.value.id, payload)
    ElMessage.success(isManager.value ? '工单已取消' : '报修已撤销')
    cancelVisible.value = false
    await loadData()
  } catch (error) {
    if (!(await handleConflict(error))) {
      cancelError.value = errorMessageOf(error, '取消失败，请稍后重试')
    }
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
  justify-content: flex-end;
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

.usage-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.usage-total {
  font-size: 12px;
  color: #606266;
}

.usage-item {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
}

.field-tip {
  width: 100%;
  margin-top: 4px;
  line-height: 1.5;
}

.form-error {
  margin-left: 110px;
  color: #f56c6c;
  font-size: 12px;
}
</style>
