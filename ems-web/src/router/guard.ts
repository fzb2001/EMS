import type { Role } from '@/types'

export interface GuardTarget {
  path: string
  fullPath: string
  meta: {
    public?: boolean
    roles?: Role[]
  }
}

export interface AuthSnapshot {
  isLoggedIn: boolean
  role: Role | null
}

export type GuardDecision = true | { path: string; query?: Record<string, string> }

/**
 * 路由守卫的纯判定逻辑：
 * - 公开页直接放行；已登录访问 /login 回到工作台
 * - 未登录访问受保护页 → /login?redirect=原地址
 * - 已登录但角色不在路由 roles 内 → /403
 */
export function resolveNavigation(to: GuardTarget, auth: AuthSnapshot): GuardDecision {
  if (to.meta.public) {
    if (to.path === '/login' && auth.isLoggedIn) {
      return { path: '/dashboard' }
    }
    return true
  }
  if (!auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  const roles = to.meta.roles
  if (roles && roles.length > 0) {
    if (!auth.role || !roles.includes(auth.role)) {
      return { path: '/403' }
    }
  }
  return true
}
