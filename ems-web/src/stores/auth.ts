import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { changePasswordApi, fetchMeApi, loginApi, logoutApi } from '@/api/auth'
import type { ChangePasswordPayload, LoginPayload, LoginResult, UserInfo } from '@/types'
import {
  clearAuthStorage,
  getStoredUser,
  getToken,
  setStoredUser,
  setToken
} from '@/utils/auth'

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(getToken())
  const user = ref<UserInfo | null>(getStoredUser<UserInfo>())

  const isLoggedIn = computed(() => Boolean(token.value && user.value))
  const role = computed(() => user.value?.role ?? null)
  const isEquipManager = computed(() => user.value?.role === 'EQUIP_MANAGER')

  async function login(payload: LoginPayload): Promise<LoginResult> {
    const result = await loginApi(payload)
    token.value = result.token
    user.value = result.user
    setToken(result.token)
    setStoredUser(result.user)
    return result
  }

  async function fetchMe(): Promise<UserInfo> {
    const me = await fetchMeApi()
    user.value = me
    setStoredUser(me)
    return me
  }

  async function changePassword(payload: ChangePasswordPayload): Promise<void> {
    await changePasswordApi(payload)
  }

  function clearSession(): void {
    token.value = ''
    user.value = null
    clearAuthStorage()
  }

  async function logout(): Promise<void> {
    try {
      await logoutApi()
    } catch {
      // 服务端不维护黑名单，前端清理即可；网络异常不阻塞退出
    } finally {
      clearSession()
    }
  }

  return {
    token,
    user,
    isLoggedIn,
    role,
    isEquipManager,
    login,
    fetchMe,
    changePassword,
    clearSession,
    logout
  }
})
