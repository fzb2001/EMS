import { http } from '@/api/http'
import type { ChangePasswordPayload, LoginPayload, LoginResult, UserInfo } from '@/types'

export async function loginApi(payload: LoginPayload): Promise<LoginResult> {
  return http.post<LoginResult>('/auth/login', payload)
}

export async function logoutApi(): Promise<void> {
  await http.post<void>('/auth/logout')
}

export async function fetchMeApi(): Promise<UserInfo> {
  return http.get<UserInfo>('/auth/me')
}

export async function changePasswordApi(payload: ChangePasswordPayload): Promise<void> {
  await http.put<void>('/auth/password', payload)
}
