import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import MainLayout from '@/layout/MainLayout.vue'
import { collectMenuRoutes } from '@/config/menus'
import { resolveNavigation } from '@/router/guard'
import { useAuthStore } from '@/stores/auth'

const placeholderRoutes: RouteRecordRaw[] = collectMenuRoutes()
  .filter((route) => route.path !== '/dashboard')
  .map((route) => ({
    path: route.path,
    name: route.path,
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
