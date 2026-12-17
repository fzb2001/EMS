import { ref } from 'vue'
import { defineStore } from 'pinia'
import {
  fetchUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
  pageNotifications
} from '@/api/notification'
import type { NotificationMessage } from '@/types'

/**
 * 站内通知：未读角标 60 秒轮询，抽屉内分页/仅看未读/标记已读/全部已读。
 */
export const useNotificationStore = defineStore('notification', () => {
  const unreadCount = ref(0)
  const items = ref<NotificationMessage[]>([])
  const total = ref(0)
  const pageNum = ref(1)
  const pageSize = 10
  const unreadOnly = ref(false)
  const loading = ref(false)
  const drawerVisible = ref(false)

  let timer: number | undefined

  async function fetchUnread(): Promise<void> {
    try {
      const result = await fetchUnreadCount()
      unreadCount.value = result.count ?? 0
    } catch {
      // 未登录/网络异常时保持现有角标
    }
  }

  async function fetchMessages(page = pageNum.value): Promise<void> {
    loading.value = true
    try {
      const result = await pageNotifications({
        pageNum: page,
        pageSize,
        unreadOnly: unreadOnly.value
      })
      items.value = page > 1 ? [...items.value, ...result.list] : result.list
      total.value = result.total
      pageNum.value = page
    } catch {
      if (page <= 1) {
        items.value = []
        total.value = 0
      }
    } finally {
      loading.value = false
    }
  }

  async function openDrawer(): Promise<void> {
    drawerVisible.value = true
    await fetchMessages(1)
  }

  async function refresh(): Promise<void> {
    await Promise.all([fetchUnread(), fetchMessages(pageNum.value)])
  }

  async function readOne(message: NotificationMessage): Promise<void> {
    if (message.isRead) {
      return
    }
    try {
      await markNotificationRead(message.id)
      message.isRead = true
      await fetchUnread()
    } catch {
      // 拦截器已提示
    }
  }

  async function readAll(): Promise<void> {
    try {
      await markAllNotificationsRead()
      await refresh()
    } catch {
      // 拦截器已提示
    }
  }

  function startPolling(): void {
    stopPolling()
    fetchUnread()
    timer = window.setInterval(() => {
      fetchUnread()
    }, 60000)
  }

  function stopPolling(): void {
    if (timer) {
      window.clearInterval(timer)
      timer = undefined
    }
  }

  function reset(): void {
    stopPolling()
    unreadCount.value = 0
    items.value = []
    total.value = 0
    pageNum.value = 1
    unreadOnly.value = false
    drawerVisible.value = false
  }

  return {
    unreadCount,
    items,
    total,
    pageNum,
    pageSize,
    unreadOnly,
    loading,
    drawerVisible,
    fetchUnread,
    fetchMessages,
    openDrawer,
    refresh,
    readOne,
    readAll,
    startPolling,
    stopPolling,
    reset
  }
})
