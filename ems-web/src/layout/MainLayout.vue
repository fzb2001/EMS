<template>
  <el-container class="app-layout">
    <el-aside width="220px" class="app-aside">
      <div class="brand">
        <div class="brand-logo">EMS</div>
        <div class="brand-text">
          <div class="brand-title">设备维修管理</div>
          <div class="brand-sub">Equipment Maintenance</div>
        </div>
      </div>
      <el-menu
        :default-active="activeMenu"
        :default-openeds="defaultOpeneds"
        router
        class="app-menu"
        background-color="#001529"
        text-color="#bfcbd9"
        active-text-color="#409eff"
      >
        <template v-for="item in menus" :key="item.path">
          <el-sub-menu v-if="item.children && item.children.length" :index="item.path">
            <template #title>
              <el-icon v-if="item.icon"><component :is="iconMap[item.icon]" /></el-icon>
              <span>{{ item.title }}</span>
            </template>
            <el-menu-item v-for="child in item.children" :key="child.path" :index="child.path">
              <el-icon v-if="child.icon"><component :is="iconMap[child.icon]" /></el-icon>
              <span>{{ child.title }}</span>
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="item.path">
            <el-icon v-if="item.icon"><component :is="iconMap[item.icon]" /></el-icon>
            <span>{{ item.title }}</span>
          </el-menu-item>
        </template>
      </el-menu>
      <div class="aside-footer">V1.0 · 设备维修管理系统</div>
    </el-aside>

    <el-container class="app-body">
      <el-header class="app-header" height="56px">
        <div class="header-left">
          <el-breadcrumb separator="/">
            <el-breadcrumb-item v-for="(crumb, index) in breadcrumbs" :key="index">
              {{ crumb }}
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>
        <div class="header-right">
          <el-badge :value="notificationStore.unreadCount" :max="99" :hidden="notificationStore.unreadCount === 0"
            class="bell-badge">
            <el-button circle text class="bell-button" aria-label="站内通知" @click="notificationStore.openDrawer()">
              <el-icon :size="18"><Bell /></el-icon>
            </el-button>
          </el-badge>

          <el-dropdown trigger="click" @command="onUserCommand">
            <span class="user-trigger">
              <el-avatar :size="30" class="user-avatar">{{ avatarText }}</el-avatar>
              <span class="user-name">{{ auth.user?.realName }}</span>
              <el-tag v-if="auth.user?.isSupervisor" size="small" type="warning" effect="plain">
                生产主管
              </el-tag>
              <span class="user-role">{{ auth.user?.roleLabel }}</span>
              <el-icon><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>个人中心
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="app-main">
        <router-view v-slot="{ Component }">
          <transition name="fade" mode="out-in">
            <component :is="Component" :key="route.fullPath" />
          </transition>
        </router-view>
      </el-main>
    </el-container>

    <el-drawer v-model="notificationStore.drawerVisible" title="站内通知" size="400px" direction="rtl">
      <div class="notify-toolbar">
        <el-switch
          v-model="notificationStore.unreadOnly"
          active-text="仅看未读"
          @change="notificationStore.fetchMessages(1)"
        />
        <el-button
          link
          type="primary"
          :disabled="notificationStore.unreadCount === 0"
          @click="notificationStore.readAll()"
        >
          全部已读
        </el-button>
      </div>
      <div v-loading="notificationStore.loading" class="notify-list">
        <template v-if="notificationStore.items.length">
          <div
            v-for="msg in notificationStore.items"
            :key="msg.id"
            class="notify-item"
            :class="{ unread: !msg.isRead }"
            @click="onNotificationClick(msg as NotificationMessage)"
          >
            <div class="notify-head">
              <span class="notify-title">
                <span v-if="!msg.isRead" class="unread-dot" />
                {{ msg.title }}
              </span>
              <span class="notify-time">{{ msg.createdAt }}</span>
            </div>
            <div class="notify-content">{{ msg.content }}</div>
          </div>
        </template>
        <el-empty v-else-if="!notificationStore.loading" description="暂无通知" :image-size="70" />
      </div>
      <div v-if="notificationStore.total > notificationStore.items.length" class="notify-footer">
        <el-button link type="primary" @click="notificationStore.fetchMessages(notificationStore.pageNum + 1)">
          加载更多（{{ notificationStore.items.length }} / {{ notificationStore.total }}）
        </el-button>
      </div>
    </el-drawer>
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowDown,
  Bell,
  Box,
  Calendar,
  Collection,
  CollectionTag,
  Cpu,
  DataAnalysis,
  Document,
  DocumentAdd,
  List,
  Location,
  Monitor,
  Odometer,
  OfficeBuilding,
  Search,
  Setting,
  ShoppingCart,
  SwitchButton,
  Tickets,
  Timer,
  User
} from '@element-plus/icons-vue'
import { filterMenusByRole, resolveBreadcrumb } from '@/config/menus'
import { useAuthStore } from '@/stores/auth'
import { useMetaStore } from '@/stores/meta'
import { useNotificationStore } from '@/stores/notification'
import type { NotificationMessage } from '@/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const metaStore = useMetaStore()
const notificationStore = useNotificationStore()

// 详情页高亮对应列表菜单
const activeMenu = computed(() => {
  if (/^\/equipment\/\d+$/.test(route.path)) {
    return '/equipment/list'
  }
  if (/^\/workorder\/\d+$/.test(route.path)) {
    return auth.role === 'TECHNICIAN' ? '/workorder/my' : '/workorder/list'
  }
  return route.path
})

const iconMap: Record<string, Component> = {
  Odometer,
  Monitor,
  Cpu,
  Location,
  CollectionTag,
  Tickets,
  List,
  Document,
  DocumentAdd,
  Calendar,
  Box,
  ShoppingCart,
  DataAnalysis,
  Setting,
  User,
  OfficeBuilding,
  Collection,
  Search,
  Timer
}

const menus = computed(() => filterMenusByRole(auth.role))
const defaultOpeneds = computed(() =>
  menus.value.filter((item) => item.children && item.children.length).map((item) => item.path)
)
const breadcrumbs = computed(() => {
  if (/^\/equipment\/\d+$/.test(route.path)) {
    return ['首页', '设备台账', '设备详情']
  }
  if (/^\/workorder\/\d+$/.test(route.path)) {
    const parent = auth.role === 'TECHNICIAN' ? '我的工单' : '工单管理'
    return ['首页', parent, '工单详情']
  }
  const matched = resolveBreadcrumb(route.path)
  if (matched.length > 0) {
    return ['首页', ...matched]
  }
  return route.meta.title ? ['首页', route.meta.title] : ['首页']
})
const avatarText = computed(() => (auth.user?.realName || '?').slice(0, 1))

onMounted(() => {
  if (!auth.isLoggedIn) {
    return
  }
  // 枚举中文标签统一从后端下发；同时校验 token 对应账号仍启用、角色/姓名无变更
  metaStore.loadEnums().catch(() => undefined)
  auth.fetchMe().catch(() => undefined)
  notificationStore.startPolling()
})

onUnmounted(() => {
  notificationStore.stopPolling()
})

async function onNotificationClick(msg: NotificationMessage) {
  await notificationStore.readOne(msg)
  notificationStore.drawerVisible = false
  if (msg.refType === 'WORK_ORDER' && msg.refId) {
    await router.push(`/workorder/${msg.refId}`)
  } else if (msg.refType === 'SUPPLEMENT') {
    await router.push('/supplement/list')
  }
}

async function onUserCommand(command: string) {
  if (command === 'profile') {
    await router.push('/profile')
    return
  }
  if (command === 'logout') {
    try {
      await ElMessageBox.confirm('确定要退出登录吗？', '退出登录', {
        confirmButtonText: '退出',
        cancelButtonText: '取消',
        type: 'warning'
      })
    } catch {
      return
    }
    notificationStore.reset()
    await auth.logout()
    ElMessage.success('已退出登录')
    await router.replace('/login')
  }
}
</script>

<style scoped>
.app-layout {
  height: 100vh;
  min-width: 1280px;
}

.app-aside {
  display: flex;
  flex-direction: column;
  background-color: #001529;
  overflow: hidden;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 56px;
  padding: 0 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
  flex-shrink: 0;
}

.brand-logo {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  background: #409eff;
  color: #fff;
  font-weight: 700;
  font-size: 13px;
  display: flex;
  align-items: center;
  justify-content: center;
  letter-spacing: 0.5px;
}

.brand-title {
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  line-height: 20px;
}

.brand-sub {
  color: rgba(255, 255, 255, 0.45);
  font-size: 10px;
  letter-spacing: 0.3px;
}

.app-menu {
  border-right: none;
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
}

.aside-footer {
  padding: 10px 16px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.35);
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  flex-shrink: 0;
}

.app-body {
  min-width: 0;
  height: 100vh;
}

.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background-color: #fff;
  border-bottom: 1px solid #e4e7ed;
  padding: 0 20px;
  flex-shrink: 0;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 16px;
}

.bell-button {
  font-size: 18px;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  outline: none;
}

.user-avatar {
  background-color: #409eff;
  color: #fff;
  font-size: 13px;
}

.user-name {
  font-weight: 500;
}

.user-role {
  color: #909399;
  font-size: 12px;
}

.app-main {
  padding: 0;
  background-color: #f0f2f5;
  overflow-y: auto;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.15s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

.bell-badge {
  margin-right: 8px;
}

.notify-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 10px;
  border-bottom: 1px solid #ebeef5;
}

.notify-list {
  min-height: 200px;
}

.notify-item {
  padding: 12px 4px;
  border-bottom: 1px solid #f2f3f5;
  cursor: pointer;
}

.notify-item:hover {
  background-color: #f5f7fa;
}

.notify-item.unread .notify-title {
  font-weight: 600;
  color: #303133;
}

.notify-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.notify-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: #606266;
}

.unread-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: #f56c6c;
  display: inline-block;
}

.notify-time {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.notify-content {
  margin-top: 6px;
  font-size: 13px;
  color: #909399;
  line-height: 1.6;
  word-break: break-word;
}

.notify-footer {
  text-align: center;
  padding-top: 10px;
}
</style>
