<template>
  <div class="page-container dashboard">
    <el-card shadow="never" class="welcome-card">
      <div class="welcome-title">{{ greeting }}，{{ auth.user?.realName }}</div>
      <div class="welcome-meta">
        <el-tag size="small">{{ auth.user?.roleLabel }}</el-tag>
        <el-tag v-if="auth.user?.isSupervisor" size="small" type="warning">生产主管</el-tag>
        <span v-if="auth.user?.deptName">所属：{{ auth.user.deptName }}</span>
        <span class="welcome-date">{{ today }}</span>
      </div>
      <p class="welcome-desc">{{ roleIntro }}</p>
    </el-card>

    <div class="section-title">我的待办与快捷入口</div>
    <el-row :gutter="16">
      <el-col v-for="entry in quickEntries" :key="entry.path" :xs="24" :sm="12" :lg="6">
        <el-card shadow="hover" class="entry-card" @click="go(entry.path)">
          <div class="entry-top">
            <el-icon :size="22" class="entry-icon"><component :is="entry.icon" /></el-icon>
            <el-tag size="small" type="info" effect="plain">{{ entry.tag }}</el-tag>
          </div>
          <div class="entry-title">{{ entry.title }}</div>
          <div class="entry-desc">{{ entry.description }}</div>
        </el-card>
      </el-col>
    </el-row>

    <el-row :gutter="16" class="section-row">
      <el-col :span="12">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <span>今日值班</span>
              <el-button link type="primary" size="small" @click="go('/schedule')">查看排班</el-button>
            </div>
          </template>
          <template v-if="todayDuty.length">
            <div class="duty-list">
              <el-tag v-for="item in todayDuty" :key="item.id" type="success" effect="plain">
                {{ item.technicianName || `技术员#${item.technicianId}` }}
              </el-tag>
            </div>
            <div class="duty-tip">今日报修将自动派工给以上值班技术员（负载优先 + 并列轮询）</div>
          </template>
          <el-empty v-else description="今日暂无值班技术员（报修工单将进入待派工）" :image-size="70" />
        </el-card>
      </el-col>
      <el-col :span="12">
        <el-card shadow="never">
          <template #header>
            <div class="card-header">
              <span>站内通知</span>
              <el-tag size="small" type="info">M3 接入</el-tag>
            </div>
          </template>
          <el-empty description="通知列表将在 M3 接入（顶栏未读角标当前为占位）" :image-size="70" />
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  Box,
  Calendar,
  Collection,
  DataAnalysis,
  Document,
  DocumentAdd,
  List,
  Monitor,
  OfficeBuilding,
  ShoppingCart,
  Tickets,
  User
} from '@element-plus/icons-vue'
import { fetchTodaySchedule } from '@/api/schedule'
import { useAuthStore } from '@/stores/auth'
import type { ScheduleItem } from '@/types'

interface QuickEntry {
  title: string
  description: string
  path: string
  tag: string
  icon: Component
}

const router = useRouter()
const auth = useAuthStore()
const todayDuty = ref<ScheduleItem[]>([])

onMounted(() => {
  if (auth.isLoggedIn) {
    fetchTodaySchedule()
      .then((list) => (todayDuty.value = list))
      .catch(() => undefined)
  }
})

const today = new Date().toLocaleDateString('zh-CN', {
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  weekday: 'long'
})

const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '上午好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const roleIntro = computed(() => {
  const user = auth.user
  if (!user) return ''
  switch (user.role) {
    case 'ADMIN':
      return '负责用户、车间、数据字典等基础配置管理，可全厂只读查看业务数据。'
    case 'EQUIP_MANAGER':
      return '负责设备台账、值班排班、备件与工单调度，跟踪全厂维修进度与统计。'
    case 'TECHNICIAN':
      return '查看指派给自己的工单，接单、领用备件、报完成并跟踪待确认进度。'
    case 'OPERATOR':
      return user.isSupervisor
        ? '可扫码报修并查看本车间工单进度，同时负责本车间维修工单的确认与驳回。'
        : '可扫码报修并查看本车间报修与工单进度，未开工前可撤销误报。'
    default:
      return ''
  }
})

const quickEntries = computed<QuickEntry[]>(() => {
  const user = auth.user
  if (!user) return []
  switch (user.role) {
    case 'ADMIN':
      return [
        { title: '用户管理', description: '维护账号、角色、车间与启停状态', path: '/system/users', tag: 'M1', icon: User },
        { title: '车间管理', description: '维护生产车间与维修班组', path: '/system/depts', tag: 'M1', icon: OfficeBuilding },
        { title: '数据字典', description: '维护可配置的业务字典项', path: '/system/dicts', tag: 'M1', icon: Collection },
        { title: '统计报表', description: '全厂故障、工作量与备件消耗概览', path: '/stat/fault', tag: 'M4', icon: DataAnalysis }
      ]
    case 'EQUIP_MANAGER':
      return [
        { title: '工单管理', description: '待派工与超时工单调度、转派', path: '/workorder/list', tag: 'M2', icon: Tickets },
        { title: '值班排班', description: '维护每日值班技术员与按周复制', path: '/schedule', tag: 'M2', icon: Calendar },
        { title: '设备台账', description: '设备维护、二维码与状态管理', path: '/equipment/list', tag: 'M1', icon: Monitor },
        { title: '统计报表', description: '故障率、MTBF/MTTR 与人员工作量', path: '/stat/fault', tag: 'M4', icon: DataAnalysis }
      ]
    case 'TECHNICIAN':
      return [
        { title: '我的工单', description: '待接单、维修中与待确认工单', path: '/workorder/my', tag: 'M2', icon: List },
        { title: '备件台账', description: '查看备件库存与规格（只读）', path: '/spare/parts', tag: 'M3', icon: Box },
        { title: '领用记录', description: '查看本人领用记录与金额', path: '/spare/usages', tag: 'M3', icon: ShoppingCart },
        { title: '设备台账', description: '查看设备基础信息（只读）', path: '/equipment/list', tag: 'M1', icon: Monitor }
      ]
    default:
      return [
        { title: '工单管理', description: user.isSupervisor ? '本车间工单与确认/驳回' : '查看本车间工单进度', path: '/workorder/list', tag: 'M2', icon: Tickets },
        { title: '报修单', description: '查看本人提交的报修记录', path: '/repair/list', tag: 'M1', icon: Document },
        { title: '补充报修', description: user.isSupervisor ? '待我处理与代行同意' : '本车间补充报修进度', path: '/supplement/list', tag: 'M3', icon: DocumentAdd },
        { title: '设备台账', description: '查看本车间设备（只读）', path: '/equipment/list', tag: 'M1', icon: Monitor }
      ]
  }
})

function go(path: string) {
  router.push(path)
}
</script>

<style scoped>
.welcome-card {
  border: none;
  background: linear-gradient(135deg, #ffffff 0%, #f2f8ff 100%);
}

.welcome-title {
  font-size: 22px;
  font-weight: 600;
  color: #303133;
}

.welcome-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 10px;
  color: #606266;
  font-size: 13px;
}

.welcome-date {
  color: #909399;
}

.welcome-desc {
  margin: 12px 0 0;
  color: #606266;
  font-size: 13px;
  line-height: 1.7;
}

.section-title {
  margin: 20px 0 12px;
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.entry-card {
  cursor: pointer;
  margin-bottom: 12px;
  transition: transform 0.15s ease, box-shadow 0.15s ease;
}

.entry-card:hover {
  transform: translateY(-2px);
}

.entry-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.entry-icon {
  color: #409eff;
}

.entry-title {
  margin-top: 12px;
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.entry-desc {
  margin-top: 6px;
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
}

.section-row {
  margin-top: 8px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
}

.duty-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.duty-tip {
  margin-top: 10px;
  color: #909399;
  font-size: 12px;
}
</style>
