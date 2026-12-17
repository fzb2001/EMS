<template>
  <div class="h5-page">
    <div class="h5-header">
      <div class="h5-header-side" @click="goBack">返回</div>
      <div class="h5-header-title">补充报修</div>
      <div class="h5-header-side right" />
    </div>

    <div class="h5-card">
      <el-result icon="info" title="补充报修功能即将开放" sub-title="M3 里程碑将支持提交补充说明并等待主报修人确认">
        <template #extra>
          <div v-if="workOrderId" class="h5-muted">关联工单 ID：{{ workOrderId }}</div>
          <button class="h5-button" type="button" style="margin-top: 12px" @click="router.replace('/h5/my')">
            返回我的报修
          </button>
        </template>
      </el-result>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const route = useRoute()
const router = useRouter()
const workOrderId = computed(() => (typeof route.query.workOrderId === 'string' ? route.query.workOrderId : ''))

function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    router.replace('/h5/my')
  }
}
</script>
