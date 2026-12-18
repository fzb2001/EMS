<template>
  <div class="h5-page">
    <div class="h5-header">
      <div class="h5-header-side" @click="goMy">我的报修</div>
      <div class="h5-header-title">设备报修</div>
      <div class="h5-header-side right" />

    </div>

    <div v-if="scanning" class="h5-card">
      <el-skeleton :rows="4" animated />
    </div>

    <div v-else-if="loadError" class="h5-card">
      <el-result icon="warning" title="无法获取设备信息" :sub-title="loadError">
        <template #extra>
          <button class="h5-button" type="button" @click="loadScan">重试</button>
        </template>
      </el-result>
    </div>

    <template v-else-if="successResult">
      <div class="h5-card success-card">
        <el-result icon="success" title="报修成功">
          <template #extra>
            <div class="success-info">
              <div>报修单号：{{ successResult.requestNo }}</div>
              <div>工单号：{{ successResult.orderNo }}</div>
              <div>当前状态：{{ successResult.statusLabel }}</div>
              <div>
                {{ successResult.assigneeName ? `已派给：${successResult.assigneeName}` : '待调度：今日无值班人员，设备管理员会尽快安排' }}
              </div>
            </div>
          </template>
        </el-result>
        <button class="h5-button" type="button" @click="goMy">查看我的报修</button>
      </div>
    </template>

    <template v-else-if="scan">
      <!-- 设备信息卡 -->
      <div class="h5-card">
        <div class="h5-row">
          <div class="h5-card-title">{{ scan.equipment.name }}</div>
          <el-tag size="small" :type="equipmentTagType(scan.equipment.status)" effect="plain">
            {{ scan.equipment.statusLabel }}
          </el-tag>
        </div>
        <div class="h5-muted">
          {{ scan.equipment.code }} · {{ scan.equipment.categoryName || '未分类' }}
        </div>
        <div class="h5-muted location-line">{{ scan.equipment.locationPath || '—' }}</div>
      </div>

      <!-- 设备停用/报废 -->
      <div v-if="deviceUnavailable" class="h5-card">
        <el-result icon="error" title="该设备已停用/报废，无法报修" sub-title="请联系设备管理员处理" />
      </div>

      <!-- 已有活动工单：摘要 + 补充报修入口 -->
      <template v-else-if="scan.activeOrder">
        <div class="h5-card">
          <div class="h5-row">
            <div class="h5-card-title">已有报修在处理中</div>
            <el-tag size="small" type="warning">{{ scan.activeOrder.statusLabel }}</el-tag>
          </div>
          <div class="summary-line"><span class="summary-label">工单号</span>{{ scan.activeOrder.orderNo }}</div>
          <div class="summary-line">
            <span class="summary-label">优先级</span>{{ scan.activeOrder.priorityLabel }}
          </div>
          <div class="summary-line">
            <span class="summary-label">报修人</span>{{ scan.activeOrder.reporterName || '—' }}
          </div>
          <div class="summary-line">
            <span class="summary-label">技术员</span>{{ scan.activeOrder.assigneeName || '待派工' }}
          </div>
          <div class="summary-line">
            <span class="summary-label">故障描述</span>{{ scan.activeOrder.faultDesc || '—' }}
          </div>
          <div class="summary-line">
            <span class="summary-label">提交时间</span>{{ scan.activeOrder.createdAt }}
          </div>
        </div>
        <div class="h5-action">
          <button class="h5-button" type="button" @click="goSupplement(scan.activeOrder.id)">提交补充报修</button>
        </div>
        <div class="h5-link-row">
          <span class="h5-link" @click="goMy">查看我的报修</span>
        </div>
      </template>

      <!-- 报修表单 -->
      <template v-else>
        <div class="h5-card">
          <div class="h5-form-item">
            <label class="h5-label">故障描述<span class="h5-required">*</span></label>
            <textarea
              v-model="form.faultDesc"
              class="h5-textarea"
              rows="4"
              maxlength="1000"
              placeholder="请描述故障现象，如：主轴运转时有明显异响"
              @input="fieldError = ''"
            />
            <div v-if="fieldError" class="h5-field-error">{{ fieldError }}</div>
          </div>

          <div class="h5-form-item">
            <label class="h5-label">紧急程度</label>
            <el-radio-group v-model="form.priority" size="large">
              <el-radio-button v-for="opt in priorityOptions" :key="opt.value" :value="opt.value">
                {{ opt.label }}
              </el-radio-button>
            </el-radio-group>
          </div>

          <div class="h5-form-item">
            <el-checkbox v-model="form.isDowntime" size="large">设备已停机</el-checkbox>
          </div>

          <div class="h5-form-item">
            <label class="h5-label">现场照片（最多 3 张）</label>
            <div class="h5-photo-grid">
              <div v-for="photo in form.photos" :key="photo" class="h5-photo-item">
                <el-image
                  :src="urlOf(photo)"
                  :preview-src-list="previewList(form.photos)"
                  :initial-index="previewIndex(form.photos, photo)"
                  fit="cover"
                  preview-teleported
                />
                <div class="h5-photo-remove" @click="removePhoto(form.photos.indexOf(photo))">×</div>
              </div>
              <div v-if="form.photos.length < 3" class="h5-photo-add" @click="triggerUpload">
                {{ uploading ? '…' : '+' }}
              </div>
            </div>
            <input
              ref="fileInput"
              type="file"
              accept="image/jpeg,image/png"
              class="hidden-input"
              @change="onFileChange"
            />
          </div>

          <div v-if="submitError" class="h5-field-error submit-error">{{ submitError }}</div>
          <button class="h5-button" type="button" :disabled="submitting || uploading" @click="onSubmit">
            {{ submitting ? '提交中...' : '提交报修' }}
          </button>
        </div>
      </template>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchScan, submitRepair } from '@/api/repair'
import { uploadImage } from '@/api/file'
import { usePhotoUrls } from '@/composables/usePhotoUrls'
import { useMetaStore } from '@/stores/meta'
import type { PriorityValue, RepairConflictData, ScanResult, SubmitRepairResult } from '@/types'

const route = useRoute()
const router = useRouter()
const metaStore = useMetaStore()

const code = computed(() => (typeof route.query.code === 'string' ? route.query.code.trim() : ''))
const priorityOptions = computed(() => metaStore.options('priority'))

const scanning = ref(true)
const loadError = ref('')
const scan = ref<ScanResult | null>(null)
const uploading = ref(false)
const submitting = ref(false)
const fieldError = ref('')
const submitError = ref('')
const successResult = ref<SubmitRepairResult | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const { urlOf, previewList, previewIndex } = usePhotoUrls()

const form = reactive({
  faultDesc: '',
  priority: 'NORMAL' as PriorityValue,
  isDowntime: false,
  photos: [] as string[]
})

const deviceUnavailable = computed(() => {
  const status = scan.value?.equipment.status
  return status === 'STOPPED' || status === 'SCRAPPED'
})

onMounted(() => {
  metaStore.loadEnums().catch(() => undefined)
  if (!code.value) {
    scanning.value = false
    loadError.value = '缺少设备编码，请重新扫描设备二维码'
    return
  }
  loadScan()
})

async function loadScan() {
  if (!code.value) return
  scanning.value = true
  loadError.value = ''
  try {
    scan.value = await fetchScan(code.value)
  } catch (error) {
    scan.value = null
    loadError.value = error instanceof Error ? error.message : '设备不存在或加载失败'
  } finally {
    scanning.value = false
  }
}

function equipmentTagType(status: string): 'success' | 'warning' | 'info' | 'danger' {
  if (status === 'RUNNING') return 'success'
  if (status === 'MAINTENANCE') return 'warning'
  if (status === 'STOPPED') return 'info'
  return 'danger'
}

function goMy() {
  router.replace('/h5/my')
}

function goSupplement(workOrderId: number) {
  router.push({ path: '/h5/supplement', query: { workOrderId: String(workOrderId) } })
}

function triggerUpload() {
  if (uploading.value) return
  fileInput.value?.click()
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (form.photos.length >= 3) {
    ElMessage.warning('最多上传 3 张照片')
    return
  }
  if (!['image/jpeg', 'image/png'].includes(file.type)) {
    ElMessage.error('仅支持 JPG/PNG 格式图片')
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('单张图片不能超过 5MB')
    return
  }
  uploading.value = true
  try {
    const uploaded = await uploadImage(file)
    form.photos.push(uploaded.url)
  } catch {
    // 拦截器已提示
  } finally {
    uploading.value = false
  }
}

function removePhoto(index: number) {
  form.photos.splice(index, 1)
}

async function onSubmit() {
  if (!scan.value) return
  submitError.value = ''
  if (!form.faultDesc.trim()) {
    fieldError.value = '请填写故障描述'
    return
  }
  fieldError.value = ''
  submitting.value = true
  try {
    successResult.value = await submitRepair({
      equipmentId: scan.value.equipment.id,
      faultDesc: form.faultDesc.trim(),
      priority: form.priority,
      isDowntime: form.isDowntime,
      photos: [...form.photos]
    })
    scan.value = null
  } catch (error) {
    const err = error as { code?: number; data?: RepairConflictData; message?: string }
    if (err.code === 409 && err.data?.conflictType === 'EQUIPMENT_OCCUPIED') {
      const conflict = err.data
      const orderNoText = conflict.orderNo ? `（单号 ${conflict.orderNo}）` : ''
      submitError.value = `该设备已有报修在处理中${orderNoText}，您可以提交补充报修`
      try {
        await ElMessageBox.confirm(
          `该设备已有报修在处理中${orderNoText}，您可以提交补充报修。`,
          '设备已占用',
          {
            confirmButtonText: '去补充报修',
            cancelButtonText: '留在此页',
            type: 'warning'
          }
        )
        if (conflict.activeOrderId) {
          goSupplement(conflict.activeOrderId)
          return
        }
      } catch {
        // 留在此页，刷新设备摘要引导补充报修
      }
      await loadScan()
    } else {
      submitError.value = err.message || '提交失败，请稍后重试'
    }
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.location-line {
  margin-top: 4px;
}

.summary-line {
  display: flex;
  gap: 8px;
  font-size: 13px;
  line-height: 1.8;
  color: #303133;
  word-break: break-all;
}

.summary-label {
  flex-shrink: 0;
  width: 64px;
  color: #909399;
}

.h5-action {
  padding: 0 12px;
}

.h5-link-row {
  text-align: center;
  margin-top: 14px;
}

.h5-link {
  color: #409eff;
  font-size: 13px;
  cursor: pointer;
}

.success-info {
  text-align: left;
  line-height: 1.9;
  font-size: 13px;
  color: #606266;
  margin-bottom: 10px;
}

.hidden-input {
  display: none;
}

.submit-error {
  margin-bottom: 10px;
}
</style>
