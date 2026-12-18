import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import MainLayout from '@/layout/MainLayout.vue'
import { collectMenuRoutes } from '@/config/menus'
import { resolveNavigation } from '@/router/guard'
import { useAuthStore } from '@/stores/auth'
import type { Role } from '@/types'

const ALL_ROLES: Role[] = ['ADMIN', 'EQUIP_MANAGER', 'TECHNICIAN', 'OPERATOR', 'PRODUCTION_SUPERVISOR']
const menuRoutes = collectMenuRoutes()
const ALL_MENU_ROLES = ALL_ROLES

function metaOf(path: string): { title: string; roles: Role[] } {
  const matched = menuRoutes.find((route) => route.path === path)
  return {
    title: matched?.title ?? path,
    roles: matched?.roles ?? ALL_MENU_ROLES
  }
}

/** 已实现真实页面的路由，其余菜单路由仍使用占位页 */
const IMPLEMENTED_PATHS = new Set([
  '/dashboard',
  '/equipment/list',
  '/equipment/location',
  '/equipment/category',
  '/system/users',
  '/system/depts',
  '/system/dicts',
  '/schedule',
  '/workorder/list',
  '/workorder/my',
  '/repair/list',
  '/supplement/list',
  '/spare/parts',
  '/spare/usages',
  '/spare/logs',
  '/stat/fault',
  '/pm/plans'
])

const placeholderRoutes: RouteRecordRaw[] = menuRoutes
  .filter((route) => !IMPLEMENTED_PATHS.has(route.path))
  .map((route) => ({
    path: route.path,
    name: `placeholder:${route.path}`,
    component: () => import('@/views/PlaceholderView.vue'),
    meta: { title: route.title, roles: route.roles }
  }))

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', public: true }
  },
  // H5 移动端入口（独立布局，不套用 PC MainLayout）
  {
    path: '/h5/login',
    name: 'H5Login',
    component: () => import('@/views/h5/H5LoginView.vue'),
    meta: { title: '扫码报修登录', public: true }
  },
  {
    path: '/h5',
    redirect: '/h5/my'
  },
  {
    path: '/h5/repair',
    name: 'H5Repair',
    component: () => import('@/views/h5/H5RepairView.vue'),
    meta: { title: '设备报修', h5: true }
  },
  {
    path: '/h5/supplement',
    name: 'H5Supplement',
    component: () => import('@/views/h5/H5SupplementView.vue'),
    meta: { title: '补充报修', h5: true }
  },
  {
    path: '/h5/my',
    name: 'H5My',
    component: () => import('@/views/h5/H5MyView.vue'),
    meta: { title: '我的报修', h5: true }
  },
  {
    path: '/h5/my/:id(\\d+)',
    name: 'H5RepairDetail',
    component: () => import('@/views/h5/H5RepairDetailView.vue'),
    meta: { title: '报修详情', h5: true }
  },
  {
    path: '/',
    component: MainLayout,
    redirect: '/dashboard',
    children: [
      {
        path: '/dashboard',
        name: 'Dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: '工作台' }
      },
      {
        path: '/profile',
        name: 'Profile',
        component: () => import('@/views/ProfileView.vue'),
        meta: { title: '个人中心' }
      },
      {
        path: '/equipment/list',
        name: 'EquipmentList',
        component: () => import('@/views/equipment/EquipmentListView.vue'),
        meta: { ...metaOf('/equipment/list') }
      },
      {
        path: '/equipment/location',
        name: 'LocationManage',
        component: () => import('@/views/equipment/LocationView.vue'),
        meta: { ...metaOf('/equipment/location') }
      },
      {
        path: '/equipment/category',
        name: 'CategoryManage',
        component: () => import('@/views/equipment/CategoryView.vue'),
        meta: { ...metaOf('/equipment/category') }
      },
      {
        path: '/equipment/:id(\\d+)',
        name: 'EquipmentDetail',
        component: () => import('@/views/equipment/EquipmentDetailView.vue'),
        meta: { title: '设备详情', roles: ALL_ROLES }
      },
      {
        path: '/schedule',
        name: 'Schedule',
        component: () => import('@/views/schedule/ScheduleView.vue'),
        meta: { ...metaOf('/schedule') }
      },
      {
        path: '/workorder/list',
        name: 'WorkOrderList',
        component: () => import('@/views/workorder/WorkOrderListView.vue'),
        meta: { ...metaOf('/workorder/list') }
      },
      {
        path: '/workorder/my',
        name: 'WorkOrderMy',
        component: () => import('@/views/workorder/WorkOrderMyView.vue'),
        meta: { ...metaOf('/workorder/my') }
      },
      {
        path: '/workorder/:id(\\d+)',
        name: 'WorkOrderDetail',
        component: () => import('@/views/workorder/WorkOrderDetailView.vue'),
        meta: { title: '工单详情', roles: ALL_ROLES }
      },
      {
        path: '/repair/list',
        name: 'RepairList',
        component: () => import('@/views/repair/RepairListView.vue'),
        meta: { ...metaOf('/repair/list') }
      },
      {
        path: '/supplement/list',
        name: 'SupplementList',
        component: () => import('@/views/supplement/SupplementListView.vue'),
        meta: { ...metaOf('/supplement/list') }
      },
      {
        path: '/spare/parts',
        name: 'SpareParts',
        component: () => import('@/views/spare/SparePartsView.vue'),
        meta: { ...metaOf('/spare/parts') }
      },
      {
        path: '/spare/usages',
        name: 'SpareUsages',
        component: () => import('@/views/spare/SpareUsagesView.vue'),
        meta: { ...metaOf('/spare/usages') }
      },
      {
        path: '/spare/logs',
        name: 'StockLogs',
        component: () => import('@/views/spare/StockLogsView.vue'),
        meta: { ...metaOf('/spare/logs') }
      },
      {
        path: '/stat/fault',
        name: 'StatReport',
        component: () => import('@/views/stat/StatReportView.vue'),
        meta: { ...metaOf('/stat/fault') }
      },
      {
        path: '/pm/plans',
        name: 'PmPlan',
        component: () => import('@/views/pm/PmPlanView.vue'),
        meta: { ...metaOf('/pm/plans') }
      },
      {
        path: '/system/users',
        name: 'UserManage',
        component: () => import('@/views/system/UserManagementView.vue'),
        meta: { ...metaOf('/system/users') }
      },
      {
        path: '/system/depts',
        name: 'DepartmentManage',
        component: () => import('@/views/system/DepartmentView.vue'),
        meta: { ...metaOf('/system/depts') }
      },
      {
        path: '/system/dicts',
        name: 'DictManage',
        component: () => import('@/views/system/DictView.vue'),
        meta: { ...metaOf('/system/dicts') }
      },
      ...placeholderRoutes,
      {
        path: '/403',
        name: 'Forbidden',
        component: () => import('@/views/ForbiddenView.vue'),
        meta: { title: '无权限' }
      },
      {
        path: '/:pathMatch(.*)*',
        name: 'NotFound',
        component: () => import('@/views/NotFoundView.vue'),
        meta: { title: '页面不存在' }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  const decision = resolveNavigation(
    {
      path: to.path,
      fullPath: to.fullPath,
      meta: {
        public: to.meta.public,
        roles: to.meta.roles
      }
    },
    { isLoggedIn: auth.isLoggedIn, role: auth.role }
  )
  return decision
})

router.afterEach((to) => {
  const base = import.meta.env.VITE_APP_TITLE || 'EMS 设备维修管理系统'
  document.title = to.meta.title ? `${to.meta.title} - ${base}` : base
})

export default router
