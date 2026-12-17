<template>
  <div v-loading="loading" class="page-container">
    <template v-if="detail">
      <el-card shadow="never">
        <div class="detail-header">
          <div>
            <el-button link :icon="ArrowLeft" class="back-button" @click="router.push('/equipment/list')">
              返回设备台账
            </el-button>
            <div class="title-row">
              <span class="detail-title">{{ detail.name }}</span>
              <el-tag effect="plain">{{ detail.code }}</el-tag>
              <el-tag :type="statusTagType(detail.status)">{{ detail.statusLabel }}</el-tag>
              <el-tag v-if="detail.manualMaintenance" type="warning">待恢复确认</el-tag>
            </div>
          </div>
          <div v-if="auth.isEquipManager" class="header-actions">
            <el-button :icon="Edit" @click="editVisible = true">编辑</el-button>
            <el-tooltip :content="stopReason" :disabled="!stopReason" placement="top">
              <span>
                <el-button :disabled="Boolean(stopReason)" @click="openStatusDialog('STOPPED')">停用</el-button>
              </span>
            </el-tooltip>
            <el-tooltip :content="scrapReason" :disabled="!scrapReason" placement="top">
              <span>
                <el-button type="danger" plain :disabled="Boolean(scrapReason)" @click="openStatusDialog('SCRAPPED')">
                  报废
                </el-button>
              </span>
            </el-tooltip>
            <el-tooltip :content="recoverReason" :disabled="!recoverReason" placement="top">
              <span>
                <el-button type="success" plain :disabled="Boolean(recoverReason)" @click="openStatusDialog('RUNNING')">
                  恢复运行
                </el-button>
              </span>
            </el-tooltip>
          </div>
        </div>
      </el-card>

      <el-alert
        v-if="detail.manualMaintenance"
        class="manual-alert"
        type="warning"
        show-icon
        :closable="false"
        title="设备待恢复确认：当前无活动工单但设备仍处于维修中，请确认设备已恢复后点击「恢复运行」。"
      />

      <el-row :gutter="16" class="detail-row">
        <el-col :span="15">
          <el-card shadow="never">
            <template #header>
              <span class="section-title">基础信息</span>
            </template>
            <el-descriptions :column="2" border>
              <el-descriptions-item label="设备编码">{{ detail.code }}</el-descriptions-item>
              <el-descriptions-item label="设备名称">{{ detail.name }}</el-descriptions-item>
              <el-descriptions-item label="设备分类">{{ detail.categoryName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="所属车间">{{ detail.deptName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="位置路径" :span="2">{{ detail.locationPath || '—' }}</el-descriptions-item>
              <el-descriptions-item label="型号">{{ detail.model || '—' }}</el-descriptions-item>
              <el-descriptions-item label="制造商">{{ detail.manufacturer || '—' }}</el-descriptions-item>
              <el-descriptions-item label="购置日期">{{ detail.purchaseDate || '—' }}</el-descriptions-item>
              <el-descriptions-item label="设备状态">
                <el-tag size="small" :type="statusTagType(detail.status)">{{ detail.statusLabel }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="待恢复确认">
                <el-tag v-if="detail.manualMaintenance" size="small" type="warning">是</el-tag>
                <span v-else>否</span>
              </el-descriptions-item>
              <el-descriptions-item label="创建时间">{{ formatDateTime(detail.createdAt) }}</el-descriptions-item>
              <el-descriptions-item label="备注" :span="2">{{ detail.remark || '—' }}</el-descriptions-item>
            </el-descriptions>
          </el-card>
        </el-col>

        <el-col :span="9">
          <el-card shadow="never">
            <template #header>
              <div class="section-header">
                <span class="section-title">当前活动工单</span>
                <el-tag v-if="detail.activeOrder" size="small" type="warning">
                  {{ detail.activeOrder.statusLabel }}
                </el-tag>
                <el-tag v-else size="small" type="success">空闲</el-tag>
              </div>
            </template>
            <template v-if="detail.activeOrder">
              <el-descriptions :column="1" border size="small">
                <el-descriptions-item label="工单号">{{ detail.activeOrder.orderNo }}</el-descriptions-item>
                <el-descriptions-item label="状态">{{ detail.activeOrder.statusLabel }}</el-descriptions-item>
                <el-descriptions-item label="优先级">{{ detail.activeOrder.priorityLabel }}</el-descriptions-item>
                <el-descriptions-item label="报修人">{{ detail.activeOrder.reporterName }}</el-descriptions-item>
                <el-descriptions-item label="技术员">{{ detail.activeOrder.assigneeName || '待派工' }}</el-descriptions-item>
                <el-descriptions-item label="提交时间">{{ formatDateTime(detail.activeOrder.createdAt) }}</el-descriptions-item>
                <el-descriptions-item label="故障描述">{{ detail.activeOrder.faultDesc }}</el-descriptions-item>
              </el-descriptions>
              <p class="muted-tip">工单详情与流转操作将在 M2 接入。</p>
            </template>
            <el-empty v-else description="当前无活动工单" :image-size="70" />
          </el-card>
        </el-col>
      </el-row>
    </template>

    <el-card v-else-if="!loading" shadow="never">
      <el-result icon="warning" title="无法查看该设备" sub-title="设备不存在，或当前账号无权访问其他车间设备">
        <template #extra>
          <el-button type="primary" @click="router.push('/equipment/list')">返回设备台账</el-button>
        </template>
      </el-result>
    </el-card>

    <EquipmentFormDialog v-model="editVisible" :equipment="detail" @saved="onEdited" />

    <el-dialog v-model="statusDialog.visible" :title="statusDialogTitle" width="460px" destroy-on-close>
      <p class="confirm-text">{{ statusDialogText }}</p>
      <el-form v-if="statusDialog.target !== 'RUNNING'" label-width="70px">
        <el-form-item label="备注">
          <el-input
            v-model="statusDialog.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="选填，如：设备大修外送"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="statusDialog.visible = false">取消</el-button>
        <el-button
          :type="statusDialog.target === 'SCRAPPED' ? 'danger' : 'primary'"
          :loading="statusDialog.submitting"
          @click="confirmStatus"
        >
          确认{{ statusDialogTitle }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, Edit } from '@element-plus/icons-vue'
import { changeEquipmentStatus, getEquipment } from '@/api/equipment'
import { useAuthStore } from '@/stores/auth'
import EquipmentFormDialog from '@/views/equipment/EquipmentFormDialog.vue'
import type { Equipment, EquipmentStatusValue } from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const detail = ref<Equipment | null>(null)
const editVisible = ref(false)

const statusDialog = reactive({
  visible: false,
  target: 'STOPPED' as EquipmentStatusValue,
  remark: '',
  submitting: false
})

const equipmentId = computed(() => Number(route.params.id))

function formatDateTime(value: string | null | undefined): string {
  if (!value) {
    return '—'
  }
  return value.replace('T', ' ')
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

function activeBlockReason(): string {
  const order = detail.value?.activeOrder
  return order ? `该设备有未关闭工单 ${order.orderNo}，请先关闭或取消工单` : ''
}

const stopReason = computed(() => {
  if (!detail.value) return ''
  const blocked = activeBlockReason()
  if (blocked) return blocked
  if (detail.value.status === 'STOPPED') return '设备已处于停用状态'
  if (detail.value.status === 'SCRAPPED') return '报废设备不可操作'
  return ''
})

const scrapReason = computed(() => {
  if (!detail.value) return ''
  const blocked = activeBlockReason()
  if (blocked) return blocked
  if (detail.value.status === 'SCRAPPED') return '设备已报废，不可重复操作'
  return ''
})

const recoverReason = computed(() => {
  if (!detail.value) return ''
  const blocked = activeBlockReason()
  if (blocked) return blocked
  const { status, manualMaintenance } = detail.value
  if (status === 'RUNNING') return '设备已处于运行中'
  if (status === 'SCRAPPED') return '报废设备不可恢复'
  if (status === 'STOPPED') return ''
  if (status === 'MAINTENANCE' && manualMaintenance) return ''
  return '仅停用设备或待恢复确认的维修中设备可恢复运行'
})

const statusDialogTitle = computed(() => {
  switch (statusDialog.target) {
    case 'STOPPED':
      return '停用设备'
    case 'SCRAPPED':
      return '报废设备'
    default:
      return '恢复运行'
  }
})

const statusDialogText = computed(() => {
  const name = detail.value?.name ?? ''
  switch (statusDialog.target) {
    case 'STOPPED':
      return `确认将设备「${name}」置为停用吗？停用后设备不可报修与补充报修。`
    case 'SCRAPPED':
      return `确认将设备「${name}」置为报废吗？报废不可恢复，且不可再报修。`
    default:
      return `确认设备「${name}」已恢复生产并置为运行中吗？`
  }
})

async function loadDetail() {
  loading.value = true
  try {
    detail.value = await getEquipment(equipmentId.value)
  } catch {
    detail.value = null
  } finally {
    loading.value = false
  }
}

function onEdited(saved: Equipment) {
  detail.value = saved
}

function openStatusDialog(target: EquipmentStatusValue) {
  statusDialog.target = target
  statusDialog.remark = ''
  statusDialog.submitting = false
  statusDialog.visible = true
}

async function confirmStatus() {
  if (!detail.value) {
    return
  }
  statusDialog.submitting = true
  try {
    const updated = await changeEquipmentStatus(
      detail.value.id,
      statusDialog.target,
      statusDialog.remark.trim()
    )
    detail.value = updated
    ElMessage.success(`设备状态已更新为「${updated.statusLabel}」`)
    statusDialog.visible = false
  } catch {
    // 保留弹窗，错误提示由拦截器处理
  } finally {
    statusDialog.submitting = false
  }
}

watch(equipmentId, () => {
  loadDetail()
})

onMounted(loadDetail)
</script>

<style scoped>
.detail-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.back-button {
  margin-bottom: 8px;
  padding-left: 0;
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
  color: #303133;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.manual-alert {
  margin-top: 12px;
}

.detail-row {
  margin-top: 12px;
}

.section-title {
  font-size: 15px;
  font-weight: 600;
}

.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.muted-tip {
  margin: 10px 0 0;
  font-size: 12px;
  color: #909399;
}

.confirm-text {
  margin: 0 0 14px;
  color: #606266;
  line-height: 1.7;
}
</style>
