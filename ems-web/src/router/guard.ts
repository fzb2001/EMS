import type { Role } from '@/types'

export interface GuardTarget {
  path: string
  fullPath: string
  meta: {
    public?: boolean
    roles?: Role[]
    /** H5 页面：未登录跳转 /h5/login 而非 PC 登录页 */
    h5?: boolean
  }
}

export interface AuthSnapshot {
  isLoggedIn: boolean
  role: Role | null
}

export type GuardDecision = true | { path: string; query?: Record<string, string> }

/**
 * 路由守卫的纯判定逻辑：
 * - 公开页直接放行；已登录访问 /login 回到工作台、访问 /h5/login 回到我的报修
 * - 未登录访问受保护页 → PC 跳 /login、H5 跳 /h5/login，均携带 redirect=原地址
 * - 已登录但角色不在路由 roles 内 → /403
 */
export function resolveNavigation(to: GuardTarget, auth: AuthSnapshot): GuardDecision {
  if (to.meta.public) {
    if (to.path === '/login' && auth.isLoggedIn) {
      return { path: '/dashboard' }
    }
    if (to.path === '/h5/login' && auth.isLoggedIn) {
      return { path: '/h5/my' }
    }
    return true
  }
  if (!auth.isLoggedIn) {
    const h5 = to.meta.h5 || to.path.startsWith('/h5')
    return { path: h5 ? '/h5/login' : '/login', query: { redirect: to.fullPath } }
  }
  const roles = to.meta.roles
  if (roles && roles.length > 0) {
    if (!auth.role || !roles.includes(auth.role)) {
      return { path: '/403' }
    }
  }
  return true
}
