import { describe, expect, it } from 'vitest'
import { resolveNavigation, type AuthSnapshot, type GuardTarget } from '@/router/guard'

function target(overrides: Partial<GuardTarget> = {}): GuardTarget {
  return {
    path: '/workorder/list',
    fullPath: '/workorder/list',
    meta: { roles: ['ADMIN', 'EQUIP_MANAGER', 'OPERATOR'] },
    ...overrides
  }
}

describe('resolveNavigation 路由守卫判定', () => {
  const anonymous: AuthSnapshot = { isLoggedIn: false, role: null }

  it('未登录访问受保护页面跳转登录页并携带 redirect', () => {
    expect(resolveNavigation(target({ fullPath: '/workorder/list?status=PENDING' }), anonymous)).toEqual({
      path: '/login',
      query: { redirect: '/workorder/list?status=PENDING' }
    })
  })

  it('未登录访问公开登录页直接放行', () => {
    expect(
      resolveNavigation(target({ path: '/login', fullPath: '/login', meta: { public: true } }), anonymous)
    ).toBe(true)
  })

  it('已登录访问登录页回到工作台', () => {
    expect(
      resolveNavigation(target({ path: '/login', fullPath: '/login', meta: { public: true } }), {
        isLoggedIn: true,
        role: 'ADMIN'
      })
    ).toEqual({ path: '/dashboard' })
  })

  it('角色不在路由允许列表时跳转 403', () => {
    expect(
      resolveNavigation(target({ path: '/system/users', fullPath: '/system/users', meta: { roles: ['ADMIN'] } }), {
        isLoggedIn: true,
        role: 'TECHNICIAN'
      })
    ).toEqual({ path: '/403' })
  })

  it('角色在允许列表内放行', () => {
    expect(resolveNavigation(target(), { isLoggedIn: true, role: 'OPERATOR' })).toBe(true)
    expect(
      resolveNavigation(target({ path: '/system/users', fullPath: '/system/users', meta: { roles: ['ADMIN'] } }), {
        isLoggedIn: true,
        role: 'ADMIN'
      })
    ).toBe(true)
  })

  it('未声明 roles 的页面（工作台、个人中心、403）登录后均可访问', () => {
    expect(
      resolveNavigation(target({ path: '/profile', fullPath: '/profile', meta: {} }), {
        isLoggedIn: true,
        role: 'TECHNICIAN'
      })
    ).toBe(true)
    expect(
      resolveNavigation(target({ path: '/403', fullPath: '/403', meta: {} }), {
        isLoggedIn: true,
        role: 'OPERATOR'
      })
    ).toBe(true)
  })
})
