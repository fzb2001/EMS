<template>
  <div class="h5-page">
    <div class="h5-header">
      <div class="h5-header-side" />
      <div class="h5-header-title">我的报修</div>
      <div class="h5-header-side right" @click="onLogout">退出</div>
    </div>

    <div class="user-bar">
      <span>{{ auth.user?.realName || auth.user?.username }}</span>
      <span class="h5-muted">{{ auth.user?.roleLabel }}<template v-if="auth.user?.deptName"> · {{ auth.user.deptName }}</template></span>
    </div>

    <div v-if="loading" class="h5-card">
      <el-skeleton :rows="4" animated />
    </div>

    <div v-else-if="list.length === 0" class="h5-card h5-empty">
      <div class="empty-icon">📷</div>
      <div class="empty-title">还没有报修记录</div>
      <div class="h5-muted">扫描设备上的二维码即可进入报修页面</div>
    </div>

    <template v-else>
      <div
        v-for="item in list"
        :key="item.id"
        class="h5-card request-card"
        @click="goDetail(item)"
      >
        <div class="h5-row">
          <span class="request-no">{{ item.requestNo }}</span>
          <el-tag size="small" :type="item.orderStatus ? statusTagType(item.orderStatus) : 'info'">
            {{ item.orderStatusLabel || item.statusLabel }}
          </el-tag>
        </div>
        <div class="request-equipment">{{ item.equipmentName || '未知设备' }}</div>
        <div class="request-desc">{{ item.faultDesc }}</div>
        <div class="request-meta">
          <span>{{ item.createdAt }}</span>
          <span v-if="item.orderNo">工单 {{ item.orderNo }}</span>
        </div>
        <div class="request-footer">
          <span class="h5-muted">
            <template v-if="item.assigneeName">技术员：{{ item.assigneeName }}</template>
            <template v-else-if="item.orderStatus === 'PENDING'">待调度</template>
          </span>
          <button
            v-if="item.canCancel"
            class="cancel-button"
            type="button"
            @click.stop="onCancel(item)"
          >
            撤销
          </button>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cancelRepair, fetchMyRepairs } from '@/api/repair'
import { useAuthStore } from '@/stores/auth'
import type { RepairItem } from '@/types'

const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const list = ref<RepairItem[]>([])

onMounted(() => {
  loadData()
})

async function loadData() {
  loading.value = true
  try {
    list.value = await fetchMyRepairs()
  } catch {
    // 拦截器已提示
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

function goDetail(item: RepairItem) {
  router.push(`/h5/my/${item.id}`)
}

async function onCancel(item: RepairItem) {
  try {
    await ElMessageBox.confirm(`确定撤销报修 ${item.requestNo} 吗？`, '撤销报修', {
      confirmButtonText: '确认撤销',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await cancelRepair(item.id, '报修人撤销')
    ElMessage.success('报修已撤销')
    await loadData()
  } catch {
    // 拦截器已提示
  }
}

async function onLogout() {
  try {
    await ElMessageBox.confirm('确定退出登录吗？', '退出登录', {
      confirmButtonText: '退出',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  await auth.logout()
  await router.replace('/h5/login')
}
</script>

<style scoped>
.user-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 16px 0;
  font-size: 13px;
}

.request-card {
  cursor: pointer;
}

.request-no {
  font-weight: 600;
  font-size: 14px;
}

.request-equipment {
  margin-top: 8px;
  font-weight: 500;
}

.request-desc {
  margin-top: 4px;
  color: #606266;
  font-size: 13px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.request-meta {
  display: flex;
  justify-content: space-between;
  margin-top: 8px;
  color: #909399;
  font-size: 12px;
  gap: 8px;
}

.request-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid #f2f3f5;
}

.cancel-button {
  border: 1px solid #f56c6c;
  color: #f56c6c;
  background-color: #fff;
  border-radius: 14px;
  padding: 4px 14px;
  font-size: 12px;
  cursor: pointer;
}

.empty-icon {
  font-size: 40px;
  margin-bottom: 8px;
}

.empty-title {
  font-size: 15px;
  color: #606266;
  margin-bottom: 6px;
}
</style>
