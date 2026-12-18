<template>
  <div class="page-container dashboard">
    <el-card shadow="never" class="welcome-card">
      <div class="welcome-title">{{ greeting }}，{{ auth.user?.realName }}</div>
      <div class="welcome-meta">
        <el-tag size="small">{{ auth.user?.roleLabel }}</el-tag>
        <el-tag v-if="auth.user?.role === 'PRODUCTION_SUPERVISOR'" size="small" type="warning">生产主管</el-tag>
        <span v-if="auth.user?.deptName">所属：{{ auth.user.deptName }}</span>
        <span class="welcome-date">{{ today }}</span>
      </div>
      <p class="welcome-desc">{{ roleIntro }}</p>
    </el-card>

    <div class="section-title">我的待办</div>
    <el-row :gutter="16" v-loading="loadingTodo">
      <el-col v-for="card in todoCards" :key="card.label" :xs="12" :sm="6">
        <el-card shadow="hover" class="todo-card" @click="goTodo(card)">
          <div class="todo-count" :class="{ warn: (card.count ?? 0) > 0 && card.warnWhenPositive }">
            {{ card.count ?? '—' }}
          </div>
          <div class="todo-label">{{ card.label }}</div>
          <div class="todo-hint">{{ card.hint }}</div>
        </el-card>
      </el-col>
    </el-row>

    <div class="section-title">快捷入口</div>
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
              <el-button link type="primary" size="small" @click="notificationStore.openDrawer()">
                查看全部
              </el-button>
            </div>
          </template>
          <template v-if="latestNotifications.length">
            <div
              v-for="msg in latestNotifications"
              :key="msg.id"
              class="notice-item"
              :class="{ unread: !msg.isRead }"
              @click="onNotificationClick(msg)"
            >
              <div class="notice-head">
                <span class="notice-title">
                  <span v-if="!msg.isRead" class="unread-dot" />{{ msg.title }}
                </span>
                <span class="notice-time">{{ msg.createdAt }}</span>
              </div>
              <div class="notice-content">{{ msg.content }}</div>
            </div>
          </template>
          <el-empty v-else description="暂无站内通知" :image-size="70" />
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
import { pageMyWorkOrders, pageWorkOrders } from '@/api/workorder'
import { fetchMyRepairs } from '@/api/repair'
import { fetchPendingSupplements } from '@/api/supplement'
import { markNotificationRead, pageNotifications } from '@/api/notification'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notification'
import type { NotificationMessage, RepairItem, ScheduleItem } from '@/types'

interface QuickEntry {
  title: string
  description: string
  path: string
  tag: string
  icon: Component
}

interface TodoCard {
  label: string
  count: number | null
  hint: string
  path: string
  query?: Record<string, string>
  warnWhenPositive?: boolean
}

const router = useRouter()
const auth = useAuthStore()
const notificationStore = useNotificationStore()
const todayDuty = ref<ScheduleItem[]>([])
const todoCards = ref<TodoCard[]>([])
const loadingTodo = ref(false)
const latestNotifications = ref<NotificationMessage[]>([])

onMounted(() => {
  if (!auth.isLoggedIn) return
  fetchTodaySchedule()
    .then((list) => (todayDuty.value = list))
    .catch(() => undefined)
  loadTodoCards()
  loadNotifications()
})

async function loadTodoCards() {
  const user = auth.user
  if (!user) return
  loadingTodo.value = true
  try {
    if (user.role === 'EQUIP_MANAGER') {
      const [pending, overdue, waiting, supplements] = await Promise.all([
        pageWorkOrders({ pageNum: 1, pageSize: 1, status: ['PENDING'] }),
        pageWorkOrders({ pageNum: 1, pageSize: 1, overdueOnly: true }),
        pageWorkOrders({ pageNum: 1, pageSize: 1, status: ['WAITING_CONFIRM'] }),
        fetchPendingSupplements()
      ])
      todoCards.value = [
        { label: '待派工工单', count: pending.total, hint: '需人工调度', path: '/workorder/list', query: { status: 'PENDING' } },
        { label: '超时未接单', count: overdue.total, hint: '紧急工单超 2 小时未接单', path: '/workorder/list', query: { overdueOnly: '1' }, warnWhenPositive: true },
        { label: '待确认工单', count: waiting.total, hint: '维修完成待确认', path: '/workorder/list', query: { status: 'WAITING_CONFIRM' } },
        { label: '待我审批补充', count: supplements.length, hint: '主报修人待同意 / 可代行', path: '/supplement/list' }
      ]
    } else if (user.role === 'TECHNICIAN') {
      const [assigned, inProgress, waiting, all] = await Promise.all([
        pageMyWorkOrders({ pageNum: 1, pageSize: 1, status: ['ASSIGNED'] }),
        pageMyWorkOrders({ pageNum: 1, pageSize: 1, status: ['IN_PROGRESS'] }),
        pageMyWorkOrders({ pageNum: 1, pageSize: 1, status: ['WAITING_CONFIRM'] }),
        pageMyWorkOrders({ pageNum: 1, pageSize: 1 })
      ])
      todoCards.value = [
        { label: '待接单', count: assigned.total, hint: '已派工等待接单', path: '/workorder/my', query: { status: 'ASSIGNED' } },
        { label: '维修中', count: inProgress.total, hint: '进行中的工单', path: '/workorder/my', query: { status: 'IN_PROGRESS' } },
        { label: '待确认', count: waiting.total, hint: '已报完成等待确认', path: '/workorder/my', query: { status: 'WAITING_CONFIRM' } },
        { label: '全部工单', count: all.total, hint: '指派给本人的工单', path: '/workorder/my' }
      ]
    } else if (user.role === 'ADMIN') {
      const [all, pending, inProgress, waiting] = await Promise.all([
        pageWorkOrders({ pageNum: 1, pageSize: 1 }),
        pageWorkOrders({ pageNum: 1, pageSize: 1, status: ['PENDING'] }),
        pageWorkOrders({ pageNum: 1, pageSize: 1, status: ['IN_PROGRESS'] }),
        pageWorkOrders({ pageNum: 1, pageSize: 1, status: ['WAITING_CONFIRM'] })
      ])
      todoCards.value = [
        { label: '全部工单', count: all.total, hint: '全厂维修工单', path: '/workorder/list' },
        { label: '待派工', count: pending.total, hint: '等待调度', path: '/workorder/list', query: { status: 'PENDING' } },
        { label: '维修中', count: inProgress.total, hint: '执行中工单', path: '/workorder/list', query: { status: 'IN_PROGRESS' } },
        { label: '待确认', count: waiting.total, hint: '等待主管确认', path: '/workorder/list', query: { status: 'WAITING_CONFIRM' } }
      ]
    } else {
      const [repairs, supplements, waitingConfirm] = await Promise.all([
        fetchMyRepairs(),
        fetchPendingSupplements(),
        user.role === 'PRODUCTION_SUPERVISOR' ? pageWorkOrders({ pageNum: 1, pageSize: 1, status: ['WAITING_CONFIRM'] }) : Promise.resolve(null)
      ])
      const activeStatuses = ['PENDING', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_CONFIRM']
      const processing = (item: RepairItem) => activeStatuses.includes(item.orderStatus || '')
      const cards: TodoCard[] = []
      if (user.role === 'PRODUCTION_SUPERVISOR') {
        cards.push(
          { label: '待我审批补充', count: supplements.length, hint: '本车间补充报修待处理', path: '/supplement/list' },
          {
            label: '待确认工单',
            count: waitingConfirm?.total ?? 0,
            hint: '本车间维修完成待确认',
            path: '/workorder/list',
            query: { status: 'WAITING_CONFIRM' }
          }
        )
      } else if (supplements.length > 0) {
        cards.push({ label: '待我审批补充', count: supplements.length, hint: '作为主报修人待同意', path: '/supplement/list' })
      }
      cards.push(
        { label: '全部报修', count: repairs.length, hint: '本人提交的报修单', path: '/repair/list' },
        { label: '处理中', count: repairs.filter(processing).length, hint: '工单未进入终态', path: '/repair/list' }
      )
      if (!(user.role === 'PRODUCTION_SUPERVISOR')) {
        cards.push(
          {
            label: '待确认',
            count: repairs.filter((item) => item.orderStatus === 'WAITING_CONFIRM').length,
            hint: '维修完成待确认',
            path: '/repair/list'
          },
          {
            label: '已结束',
            count: repairs.filter(
              (item) =>
                item.status === 'CANCELLED' ||
                item.orderStatus === 'CLOSED' ||
                item.orderStatus === 'CANCELLED'
            ).length,
            hint: '已关闭或已撤销',
            path: '/repair/list'
          }
        )
      }
      todoCards.value = cards
    }
  } catch {
    todoCards.value = []
  } finally {
    loadingTodo.value = false
  }
}

async function loadNotifications() {
  try {
    const page = await pageNotifications({ pageNum: 1, pageSize: 5 })
    latestNotifications.value = page.list
  } catch {
    latestNotifications.value = []
  }
}

async function onNotificationClick(msg: NotificationMessage) {
  if (!msg.isRead) {
    try {
      await markNotificationRead(msg.id)
      msg.isRead = true
      notificationStore.fetchUnread()
    } catch {
      // 拦截器已提示
    }
  }
  if (msg.refType === 'WORK_ORDER' && msg.refId) {
    router.push(`/workorder/${msg.refId}`)
  } else if (msg.refType === 'SUPPLEMENT') {
    router.push('/supplement/list')
  }
}

function goTodo(card: TodoCard) {
  router.push({ path: card.path, query: card.query })
}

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
    case 'PRODUCTION_SUPERVISOR':
      return '负责本车间维修工单的验收与打回，并查看本车间报修与生产进度。'
    case 'OPERATOR':
      return '可扫码报修并查看本车间报修与工单进度，未开工前可撤销误报。'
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
        { title: '用户管理', description: '维护账号、角色、车间与启停状态', path: '/system/users', tag: '基础数据', icon: User },
        { title: '车间管理', description: '维护生产车间与维修班组', path: '/system/depts', tag: '基础数据', icon: OfficeBuilding },
        { title: '数据字典', description: '维护可配置的业务字典项', path: '/system/dicts', tag: '基础数据', icon: Collection },
        { title: '统计报表', description: '全厂故障、工作量与备件消耗概览', path: '/stat/fault', tag: 'M4', icon: DataAnalysis }
      ]
    case 'EQUIP_MANAGER':
      return [
        { title: '工单查询', description: '待派工与超时工单调度、转派', path: '/workorder/list', tag: '工单', icon: Tickets },
        { title: '值班排班', description: '维护每日值班技术员与按周复制', path: '/schedule', tag: '排班', icon: Calendar },
        { title: '备件台账', description: '备件维护、库存调整与流水', path: '/spare/parts', tag: '备件', icon: Box },
        { title: '统计报表', description: '故障率、MTBF/MTTR 与人员工作量', path: '/stat/fault', tag: 'M4', icon: DataAnalysis }
      ]
    case 'TECHNICIAN':
      return [
        { title: '我的工单', description: '待接单、维修中与待确认工单', path: '/workorder/my', tag: '工单', icon: List },
        { title: '备件台账', description: '查看备件库存与规格', path: '/spare/parts', tag: '备件', icon: Box },
        { title: '领用记录', description: '查看本人领用记录与金额', path: '/spare/usages', tag: '备件', icon: ShoppingCart },
        { title: '设备台账', description: '查看设备基础信息（只读）', path: '/equipment/list', tag: '设备', icon: Monitor }
      ]
    default:
      return [
        { title: '工单查询', description: user.role === 'PRODUCTION_SUPERVISOR' ? '本车间工单与确认/驳回' : '查看本车间工单进度', path: '/workorder/list', tag: '工单', icon: Tickets },
        { title: '报修单', description: '查看本车间/本人报修记录', path: '/repair/list', tag: '工单', icon: Document },
        { title: '补充报修', description: user.role === 'PRODUCTION_SUPERVISOR' ? '待我处理与代行同意' : '本车间补充报修进度', path: '/supplement/list', tag: '工单', icon: DocumentAdd },
        { title: '设备台账', description: '查看本车间设备（只读）', path: '/equipment/list', tag: '设备', icon: Monitor }
      ]
  }
})

function go(path: string) {
  router.push(path)
}
</script>

<style scoped>
.welcome-card {
  border: 1px solid var(--ems-primary-border);
  background: linear-gradient(120deg, var(--ems-surface) 0%, var(--ems-primary-soft) 100%);
}

.welcome-title {
  font-size: var(--ems-text-xl);
  font-weight: 600;
  color: var(--ems-text);
}

.welcome-meta {
  display: flex;
  align-items: center;
  gap: var(--ems-space-2);
  margin-top: var(--ems-space-2);
  color: var(--ems-text-secondary);
  font-size: var(--ems-text-sm);
}

.welcome-date {
  color: var(--ems-text-muted);
}

.welcome-desc {
  margin: var(--ems-space-3) 0 0;
  color: var(--ems-text-secondary);
  font-size: var(--ems-text-sm);
  line-height: 1.7;
}

.section-title {
  margin: var(--ems-space-5) 0 var(--ems-space-3);
  font-size: var(--ems-text-base);
  font-weight: 600;
  color: var(--ems-text);
}

.todo-card {
  cursor: pointer;
  margin-bottom: var(--ems-space-3);
  transition: transform var(--ems-transition), box-shadow var(--ems-transition);
}

.todo-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--ems-shadow-hover);
}

.todo-count {
  font-size: 28px;
  font-weight: 700;
  color: var(--ems-primary);
  line-height: 1.2;
}

.todo-count.warn {
  color: var(--ems-danger);
}

.todo-label {
  margin-top: 6px;
  font-size: var(--ems-text-base);
  font-weight: 600;
  color: var(--ems-text);
}

.todo-hint {
  margin-top: 4px;
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
}

.entry-card {
  cursor: pointer;
  margin-bottom: var(--ems-space-3);
  transition: transform var(--ems-transition), box-shadow var(--ems-transition);
}

.entry-card:hover {
  transform: translateY(-2px);
  box-shadow: var(--ems-shadow-hover);
}

.entry-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.entry-icon {
  color: var(--ems-primary);
}

.entry-title {
  margin-top: var(--ems-space-3);
  font-size: var(--ems-text-base);
  font-weight: 600;
  color: var(--ems-text);
}

.entry-desc {
  margin-top: 6px;
  color: var(--ems-text-muted);
  font-size: var(--ems-text-xs);
  line-height: 1.6;
}

.section-row {
  margin-top: var(--ems-space-2);
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 600;
  color: var(--ems-text);
}

.duty-list {
  display: flex;
  flex-wrap: wrap;
  gap: var(--ems-space-2);
}

.duty-tip {
  margin-top: var(--ems-space-2);
  color: var(--ems-text-muted);
  font-size: var(--ems-text-xs);
}

.notice-item {
  padding: var(--ems-space-2) 0;
  border-bottom: 1px solid var(--ems-divider);
  cursor: pointer;
}

.notice-item:last-child {
  border-bottom: none;
}

.notice-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--ems-space-2);
}

.notice-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--ems-text-sm);
  color: var(--ems-text-secondary);
}

.notice-item.unread .notice-title {
  font-weight: 600;
  color: var(--ems-text);
}

.unread-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: var(--ems-danger);
  display: inline-block;
}

.notice-time {
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
  white-space: nowrap;
}

.notice-content {
  margin-top: 4px;
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
  line-height: 1.5;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
