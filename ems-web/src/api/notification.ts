import { http } from '@/api/http'
import type { NotificationMessage, NotificationQuery, PageResult } from '@/types'

export function pageNotifications(query: NotificationQuery): Promise<PageResult<NotificationMessage>> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.unreadOnly) params.unreadOnly = true
  return http.get<PageResult<NotificationMessage>>('/notifications', params)
}

export function fetchUnreadCount(): Promise<{ count: number }> {
  return http.get<{ count: number }>('/notifications/unread-count')
}

export function markNotificationRead(id: number): Promise<void> {
  return http.post<void>(`/notifications/${id}/read`)
}

export function markAllNotificationsRead(): Promise<number> {
  return http.post<number>('/notifications/read-all')
}
