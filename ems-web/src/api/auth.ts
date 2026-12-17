import { http } from '@/api/http'
import { mockLogin } from '@/mock/accounts'
import type { LoginPayload, LoginResult } from '@/types'

export function isMockAuthEnabled(): boolean {
  return import.meta.env.VITE_USE_MOCK_AUTH === 'true'
}

/**
 * 登录：M0 使用占位实现（7 个演示账号），M1 切换为 POST /api/auth/login。
 */
export async function loginApi(payload: LoginPayload): Promise<LoginResult> {
  if (isMockAuthEnabled()) {
    return mockLogin(payload.username, payload.password)
  }
  return http.post<LoginResult>('/auth/login', payload)
}

export async function logoutApi(): Promise<void> {
  if (isMockAuthEnabled()) {
    return
  }
  await http.post<void>('/auth/logout')
}
