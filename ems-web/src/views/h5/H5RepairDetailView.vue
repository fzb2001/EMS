<template>
  <div class="h5-page">
    <div class="h5-header">
      <div class="h5-header-side" @click="router.replace('/h5/my')">返回</div>
      <div class="h5-header-title">报修详情</div>
      <div class="h5-header-side right" />
    </div>

    <div v-if="loading" class="h5-card">
      <el-skeleton :rows="5" animated />
    </div>

    <div v-else-if="!detail" class="h5-card">
      <el-result icon="warning" title="无法加载报修详情" :sub-title="errorMessage">
        <template #extra>
          <button class="h5-button" type="button" @click="router.replace('/h5/my')">返回我的报修</button>
        </template>
      </el-result>
    </div>

    <template v-else>
      <div class="h5-card">
        <div class="h5-row">
          <div class="h5-card-title">{{ detail.requestNo }}</div>
          <el-tag size="small" :type="detail.status === 'CANCELLED' ? 'info' : 'success'">
            {{ detail.statusLabel }}
          </el-tag>
        </div>
        <div class="info-line"><span class="info-label">设备</span>{{ detail.equipmentName || '—' }}（{{ detail.equipmentCode || '—' }}）</div>
        <div class="info-line"><span class="info-label">车间</span>{{ detail.deptName || '—' }}</div>
        <div class="info-line"><span class="info-label">报修人</span>{{ detail.reporterName || '—' }}</div>
        <div class="info-line"><span class="info-label">优先级</span>{{ detail.priorityLabel }}</div>
        <div class="info-line">
          <span class="info-label">是否停机</span>{{ detail.isDowntime ? `是（${detail.downtimeStart || '—'} 起）` : '否' }}
        </div>
        <div class="info-line"><span class="info-label">提交时间</span>{{ detail.createdAt }}</div>
        <div class="info-line"><span class="info-label">故障描述</span>{{ detail.faultDesc }}</div>
        <div v-if="detail.cancelReason" class="info-line">
          <span class="info-label">撤销原因</span>{{ detail.cancelReason }}（{{ detail.cancelledAt }}）
        </div>
        <div v-if="detail.photos.length" class="photo-block">
          <div class="h5-label">现场照片</div>
          <div class="h5-photo-grid">
            <div v-for="photo in detail.photos" :key="photo" class="h5-photo-item">
              <el-image
                :src="urlOf(photo)"
                :preview-src-list="previewList(detail.photos)"
                :initial-index="previewIndex(detail.photos, photo)"
                fit="cover"
                preview-teleported
              />
            </div>
          </div>
        </div>
      </div>

      <div v-if="detail.workOrder" class="h5-card">
        <div class="h5-row">
          <div class="h5-card-title">维修工单</div>
          <el-tag size="small" :type="statusTagType(detail.workOrder.status)">
            {{ detail.workOrder.statusLabel }}
          </el-tag>
        </div>
        <div class="info-line"><span class="info-label">工单号</span>{{ detail.workOrder.orderNo }}</div>
        <div class="info-line">
          <span class="info-label">技术员</span>{{ detail.workOrder.assigneeName || '待派工' }}
        </div>
        <div v-if="detail.workOrder.assignedAt" class="info-line">
          <span class="info-label">派工时间</span>{{ detail.workOrder.assignedAt }}
        </div>
        <div v-if="detail.workOrder.acceptedAt" class="info-line">
          <span class="info-label">接单时间</span>{{ detail.workOrder.acceptedAt }}
        </div>
        <div v-if="detail.workOrder.completedAt" class="info-line">
          <span class="info-label">报完成时间</span>{{ detail.workOrder.completedAt }}
        </div>
        <div v-if="detail.workOrder.cancelReason" class="info-line">
          <span class="info-label">取消原因</span>{{ detail.workOrder.cancelReason }}
        </div>

        <template v-if="detail.workOrder.logs.length">
          <div class="h5-label timeline-title">处理时间线</div>
          <div v-for="log in detail.workOrder.logs" :key="log.id" class="log-item">
            <div class="log-dot" />
            <div class="log-content">
              <div class="log-head">
                <span class="log-action">{{ log.actionLabel }}</span>
                <span class="h5-muted">{{ log.createdAt }}</span>
              </div>
              <div class="h5-muted">
                {{ log.operatorName }}<span v-if="log.remark"> · {{ log.remark }}</span>
              </div>
            </div>
          </div>
        </template>
      </div>
      <div v-else class="h5-card h5-muted">暂无关联维修工单</div>

      <div v-if="detail.canCancel" class="h5-action">
        <button class="h5-button danger" type="button" @click="onCancel">撤销报修</button>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cancelRepair, getRepair } from '@/api/repair'
import { usePhotoUrls } from '@/composables/usePhotoUrls'
import type { RepairDetail } from '@/types'

const route = useRoute()
const router = useRouter()

const loading = ref(false)
const detail = ref<RepairDetail | null>(null)
const errorMessage = ref('')
const { urlOf, previewList, previewIndex } = usePhotoUrls()

onMounted(() => {
  loadData()
})

async function loadData() {
  loading.value = true
  errorMessage.value = ''
  try {
    detail.value = await getRepair(Number(route.params.id))
  } catch (error) {
    detail.value = null
    errorMessage.value = error instanceof Error ? error.message : '加载失败'
  } finally {
    loading.value = false
  }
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

async function onCancel() {
  if (!detail.value) return
  try {
    await ElMessageBox.confirm(`确定撤销报修 ${detail.value.requestNo} 吗？`, '撤销报修', {
      confirmButtonText: '确认撤销',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await cancelRepair(detail.value.id, '报修人撤销')
    ElMessage.success('报修已撤销')
    await loadData()
  } catch {
    // 拦截器已提示
  }
}
</script>

<style scoped>
.info-line {
  display: flex;
  gap: 8px;
  font-size: 13px;
  line-height: 1.9;
  color: #303133;
  word-break: break-all;
}

.info-label {
  flex-shrink: 0;
  width: 78px;
  color: #909399;
}

.photo-block {
  margin-top: 10px;
}

.timeline-title {
  margin-top: 14px;
}

.log-item {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}

.log-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background-color: #409eff;
  margin-top: 6px;
  flex-shrink: 0;
}

.log-content {
  flex: 1;
}

.log-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.log-action {
  font-weight: 600;
  font-size: 13px;
}

.h5-action {
  padding: 0 12px;
}
</style>
