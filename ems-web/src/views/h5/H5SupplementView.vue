<template>
  <div class="h5-page">
    <div class="h5-header">
      <div class="h5-header-side" @click="goBack">返回</div>
      <div class="h5-header-title">补充报修</div>
      <div class="h5-header-side right" />

    </div>

    <div v-if="loading" class="h5-card">
      <el-skeleton :rows="5" animated />
    </div>

    <div v-else-if="loadError" class="h5-card">
      <el-result icon="warning" title="无法加载工单信息" :sub-title="loadError">
        <template #extra>
          <button class="h5-button" type="button" @click="router.replace('/h5/my')">返回我的报修</button>
        </template>
      </el-result>
    </div>

    <template v-else-if="successMessage">
      <div class="h5-card">
        <el-result icon="success" title="补充报修已提交">
          <template #extra>
            <div class="success-info">{{ successMessage }}</div>
          </template>
        </el-result>
        <button class="h5-button" type="button" @click="router.replace('/h5/my')">查看我的报修</button>
      </div>
    </template>

    <template v-else-if="order">
      <!-- 原工单摘要（只读） -->
      <div class="h5-card">
        <div class="h5-row">
          <div class="h5-card-title">{{ order.equipment?.name || '设备' }}</div>
          <el-tag size="small" type="warning" effect="plain">{{ order.statusLabel }}</el-tag>
        </div>
        <div class="h5-muted">{{ order.equipment?.code || '' }} · {{ order.deptName || '—' }}</div>
        <div class="summary-line"><span class="summary-label">工单号</span>{{ order.orderNo }}</div>
        <div class="summary-line"><span class="summary-label">主报修人</span>{{ order.request?.reporterName || '—' }}</div>
        <div class="summary-line"><span class="summary-label">技术员</span>{{ order.assigneeName || '待派工' }}</div>
        <div class="summary-line">
          <span class="summary-label">故障描述</span>{{ order.request?.faultDesc || '—' }}
        </div>
      </div>

      <div class="h5-card">
        <div class="h5-form-item">
          <label class="h5-label">补充说明<span class="h5-required">*</span></label>
          <textarea
            v-model="desc"
            class="h5-textarea"
            rows="4"
            maxlength="1000"
            placeholder="请描述补充发现的故障现象或需要说明的情况"
            @input="fieldError = ''"
          />
          <div v-if="fieldError" class="h5-field-error">{{ fieldError }}</div>
        </div>

        <div class="h5-form-item">
          <label class="h5-label">现场照片（最多 3 张）</label>
          <div class="h5-photo-grid">
            <div v-for="photo in photos" :key="photo" class="h5-photo-item">
              <el-image
                :src="urlOf(photo)"
                :preview-src-list="previewList(photos)"
                :initial-index="previewIndex(photos, photo)"
                fit="cover"
                preview-teleported
              />
              <div class="h5-photo-remove" @click="removePhoto(photos.indexOf(photo))">×</div>
            </div>
            <div v-if="photos.length < 3" class="h5-photo-add" @click="triggerUpload">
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
          {{ submitting ? '提交中...' : '提交补充报修' }}
        </button>
        <div class="h5-muted note-tip">提交后由主报修人确认，不会新建工单或改变当前工单进度</div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getWorkOrder } from '@/api/workorder'
import { submitSupplement } from '@/api/supplement'
import { uploadImage } from '@/api/file'
import { usePhotoUrls } from '@/composables/usePhotoUrls'
import type { WorkOrderDetail } from '@/types'

const route = useRoute()
const router = useRouter()
const workOrderId = computed(() => (typeof route.query.workOrderId === 'string' ? Number(route.query.workOrderId) : 0))

const loading = ref(true)
const loadError = ref('')
const order = ref<WorkOrderDetail | null>(null)
const desc = ref('')
const photos = ref<string[]>([])
const uploading = ref(false)
const submitting = ref(false)
const fieldError = ref('')
const submitError = ref('')
const successMessage = ref('')
const fileInput = ref<HTMLInputElement | null>(null)
const { urlOf, previewList, previewIndex } = usePhotoUrls()

onMounted(async () => {
  if (!workOrderId.value || Number.isNaN(workOrderId.value)) {
    loading.value = false
    loadError.value = '缺少工单编号，请从设备扫码页进入'
    return
  }
  try {
    order.value = await getWorkOrder(workOrderId.value)
  } catch (error) {
    order.value = null
    loadError.value = error instanceof Error ? error.message : '工单不存在或无权访问'
  } finally {
    loading.value = false
  }
})

function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    router.replace('/h5/my')
  }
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
  if (photos.value.length >= 3) {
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
    photos.value.push(uploaded.url)
  } catch {
    // 拦截器已提示
  } finally {
    uploading.value = false
  }
}

function removePhoto(index: number) {
  photos.value.splice(index, 1)
}

async function onSubmit() {
  if (!order.value) return
  submitError.value = ''
  if (!desc.value.trim()) {
    fieldError.value = '请填写补充说明'
    return
  }
  fieldError.value = ''
  submitting.value = true
  try {
    await submitSupplement({
      workOrderId: order.value.id,
      supplementDesc: desc.value.trim(),
      photos: [...photos.value]
    })
    const reporterName = order.value.request?.reporterName
    successMessage.value = `已提交，等待主报修人${reporterName ? ` ${reporterName} ` : ''}确认`
  } catch (error) {
    submitError.value = error instanceof Error ? error.message : '提交失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.success-info {
  color: #606266;
  font-size: 14px;
  line-height: 1.8;
  text-align: center;
}

.note-tip {
  margin-top: 10px;
  text-align: center;
  line-height: 1.6;
}
</style>
