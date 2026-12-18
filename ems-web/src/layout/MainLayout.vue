<template>
  <el-container class="app-layout">
    <el-aside :width="sidebarCollapsed ? '68px' : '224px'" class="app-aside">
      <div class="brand" :class="{ 'brand--collapsed': sidebarCollapsed }">
        <div class="brand-logo">EMS</div>
        <div v-if="!sidebarCollapsed" class="brand-text">
          <div class="brand-title">设备维修管理</div>
          <div class="brand-sub">EQUIPMENT MAINTENANCE</div>
        </div>
      </div>

      <el-menu
        ref="menuRef"
        :default-active="activeMenu"
        :collapse="sidebarCollapsed"
        :collapse-transition="false"
        unique-opened
        router
        class="app-menu"
        background-color="var(--ems-nav-bg)"
        text-color="var(--ems-nav-text)"
        active-text-color="var(--ems-nav-active-text)"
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

      <div class="aside-footer" :class="{ 'aside-footer--collapsed': sidebarCollapsed }">
        <span v-if="!sidebarCollapsed">V1.1 · 设备维修管理系统</span>
        <span v-else>EMS</span>
      </div>
    </el-aside>

    <el-container class="app-body">
      <el-header class="app-header" height="60px">
        <div class="header-left">
          <button class="collapse-trigger" type="button" :aria-label="sidebarCollapsed ? '展开侧栏' : '收起侧栏'" @click="toggleSidebar">
            <el-icon :size="18"><Fold v-if="!sidebarCollapsed" /><Expand v-else /></el-icon>
          </button>
          <span class="header-divider" />
          <el-breadcrumb separator="/" class="app-breadcrumb">
            <el-breadcrumb-item v-for="(crumb, index) in breadcrumbs" :key="index">
              <el-icon v-if="index === 0" class="crumb-home"><HomeFilled /></el-icon>
              <span>{{ crumb }}</span>
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <el-badge :value="notificationStore.unreadCount" :max="99" :hidden="notificationStore.unreadCount === 0" class="bell-badge">
            <el-button circle text class="bell-button" aria-label="站内通知" @click="notificationStore.openDrawer()">
              <el-icon :size="18"><Bell /></el-icon>
            </el-button>
          </el-badge>

          <span class="header-divider header-divider--right" />

          <el-dropdown trigger="click" @command="onUserCommand">
            <span class="user-trigger">
              <el-avatar :size="32" class="user-avatar">{{ avatarText }}</el-avatar>
              <span class="user-name">{{ auth.user?.realName }}</span>
              <el-tag v-if="auth.user?.role === 'PRODUCTION_SUPERVISOR'" size="small" type="warning" effect="plain">生产主管</el-tag>
              <span class="user-role">{{ auth.user?.roleLabel }}</span>
              <el-icon class="user-arrow"><ArrowDown /></el-icon>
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

    <el-drawer v-model="notificationStore.drawerVisible" title="站内通知" size="400px" direction="rtl" class="notify-drawer">
      <div class="notify-toolbar">
        <el-switch
          v-model="notificationStore.unreadOnly"
          active-text="仅看未读"
          @change="notificationStore.fetchMessages(1)"
        />
        <el-button link type="primary" :disabled="notificationStore.unreadCount === 0" @click="notificationStore.readAll()">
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
import { computed, nextTick, onMounted, onUnmounted, ref, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type MenuInstance } from 'element-plus'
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
  Expand,
  Fold,
  HomeFilled,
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

const sidebarCollapsed = ref(false)
const menuRef = ref<MenuInstance>()

function toggleSidebar() {
  sidebarCollapsed.value = !sidebarCollapsed.value
}

// 二级菜单默认收起：Element Plus 会依据 default-active 自动展开当前项所在分组，
// 这里在菜单就绪后主动关闭所有分组，保证初始为关闭状态。
function collapseAllGroups() {
  nextTick(() => {
    menus.value.forEach((item) => {
      if (item.children && item.children.length) {
        menuRef.value?.close(item.path)
      }
    })
  })
}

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
  collapseAllGroups()
  if (!auth.isLoggedIn) {
    return
  }
  metaStore.loadEnums().catch(() => undefined)
  auth.fetchMe().catch(() => undefined)
  notificationStore.startPolling()
})

// fetchMe 更新角色后菜单项会重新生成，需要再次收起以维持默认关闭状态
watch(() => auth.role, () => collapseAllGroups())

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
  background-color: var(--ems-nav-bg);
  overflow: hidden;
  transition: width var(--ems-transition);
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 60px;
  padding: 0 16px;
  border-bottom: 1px solid var(--ems-nav-divider);
  flex-shrink: 0;
  white-space: nowrap;
}

.brand--collapsed {
  padding: 0 16px;
}

.brand-logo {
  width: 36px;
  height: 36px;
  flex-shrink: 0;
  border-radius: 9px;
  background: linear-gradient(135deg, var(--ems-primary) 0%, #4f8df7 100%);
  box-shadow: 0 3px 10px rgba(37, 99, 235, 0.35);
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
  color: rgba(255, 255, 255, 0.42);
  font-size: 9px;
  letter-spacing: 0.6px;
}

.app-menu {
  border-right: none;
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 8px 0;
}

.app-menu :deep(.el-menu-item),
.app-menu :deep(.el-sub-menu__title) {
  position: relative;
  height: 42px;
  line-height: 42px;
  margin: 3px 8px;
  border-radius: var(--ems-radius-sm);
  color: var(--ems-nav-text);
  transition: background-color var(--ems-transition), color var(--ems-transition);
}

.app-menu :deep(.el-icon) {
  font-size: 17px;
}

.app-menu :deep(.el-menu-item:hover),
.app-menu :deep(.el-sub-menu__title:hover) {
  background-color: var(--ems-nav-hover) !important;
  color: var(--ems-nav-text-hover) !important;
}

.app-menu :deep(.el-menu-item.is-active) {
  background-color: var(--ems-nav-active-bg) !important;
  color: var(--ems-nav-active-text) !important;
  font-weight: 600;
}

.app-menu :deep(.el-menu-item.is-active)::before {
  content: '';
  position: absolute;
  left: 0;
  top: 11px;
  bottom: 11px;
  width: 3px;
  border-radius: 0 2px 2px 0;
  background-color: #60a5fa;
}

.app-menu :deep(.el-sub-menu .el-menu-item) {
  padding-left: 44px !important;
}

.app-menu.el-menu--collapse :deep(.el-menu-item),
.app-menu.el-menu--collapse :deep(.el-sub-menu__title) {
  margin: 3px 8px;
  padding: 0 !important;
  justify-content: center;
}

.app-menu.el-menu--collapse :deep(.el-menu-item.is-active)::before {
  display: none;
}

.aside-footer {
  padding: 10px 16px;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.32);
  border-top: 1px solid var(--ems-nav-divider);
  flex-shrink: 0;
  text-align: center;
  white-space: nowrap;
}

.app-body {
  min-width: 0;
  height: 100vh;
}

.app-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background-color: var(--ems-surface);
  border-bottom: 1px solid var(--ems-border-light);
  padding: 0 var(--ems-space-5);
  flex-shrink: 0;
}

.header-left,
.header-right {
  display: flex;
  align-items: center;
  gap: var(--ems-space-3);
}

.collapse-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border: none;
  border-radius: var(--ems-radius-sm);
  background-color: transparent;
  color: var(--ems-text-secondary);
  cursor: pointer;
  transition: background-color var(--ems-transition), color var(--ems-transition);
}

.collapse-trigger:hover {
  background-color: var(--ems-surface-hover);
  color: var(--ems-primary);
}

.header-divider {
  width: 1px;
  height: 18px;
  background-color: var(--ems-border);
  flex-shrink: 0;
}

.app-breadcrumb {
  font-size: var(--ems-text-sm);
}

.crumb-home {
  margin-right: 4px;
  color: var(--ems-primary);
  vertical-align: -2px;
}

.bell-button {
  font-size: 18px;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: var(--ems-space-2);
  cursor: pointer;
  outline: none;
  padding: 4px 6px;
  border-radius: var(--ems-radius-sm);
  transition: background-color var(--ems-transition);
}

.user-trigger:hover {
  background-color: var(--ems-surface-hover);
}

.user-avatar {
  background-color: var(--ems-primary);
  color: #fff;
  font-size: 13px;
}

.user-name {
  font-weight: 600;
}

.user-role {
  color: var(--ems-text-muted);
  font-size: var(--ems-text-xs);
}

.user-arrow {
  color: var(--ems-text-muted);
}

.app-main {
  padding: 0;
  background-color: var(--ems-bg);
  overflow-y: auto;
}

.bell-badge {
  margin-right: 2px;
}

.notify-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: var(--ems-space-3);
  border-bottom: 1px solid var(--ems-border-light);
}

.notify-list {
  min-height: 200px;
}

.notify-item {
  padding: 12px 4px;
  border-bottom: 1px solid var(--ems-divider);
  cursor: pointer;
  transition: background-color var(--ems-transition);
}

.notify-item:hover {
  background-color: var(--ems-surface-hover);
}

.notify-item.unread .notify-title {
  font-weight: 600;
  color: var(--ems-text);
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
  font-size: var(--ems-text-base);
  color: var(--ems-text-secondary);
}

.unread-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background-color: var(--ems-danger);
  display: inline-block;
  flex-shrink: 0;
}

.notify-time {
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
  white-space: nowrap;
}

.notify-content {
  margin-top: 6px;
  font-size: var(--ems-text-sm);
  color: var(--ems-text-muted);
  line-height: 1.6;
  word-break: break-word;
}

.notify-footer {
  text-align: center;
  padding-top: var(--ems-space-3);
}
</style>
