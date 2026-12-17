import type { PriorityValue, WorkOrderStatusValue } from '@/types'

/** 解析后端时间字符串（yyyy-MM-dd HH:mm:ss）为毫秒时间戳（按本地时区） */
export function parseDateTime(value: string | null | undefined): number | null {
  if (!value) {
    return null
  }
  const normalized = value.includes('T') ? value : value.replace(' ', 'T')
  const ms = new Date(normalized).getTime()
  return Number.isNaN(ms) ? null : ms
}

export interface OverdueInput {
  priority: string
  status: string
  assignedAt?: string | null
}

export const OVERDUE_THRESHOLD_MS = 2 * 60 * 60 * 1000

/**
 * 超时未接单判定：priority=URGENT 且 status=ASSIGNED 且 now - assignedAt > 2 小时。
 * 前端根据 assignedAt 实时重算（每 30 秒刷新当前时间，不重新请求列表）。
 */
export function isOverdue(
  order: OverdueInput,
  nowMs: number,
  thresholdMs = OVERDUE_THRESHOLD_MS
): boolean {
  if (order.priority !== ('URGENT' satisfies PriorityValue)) {
    return false
  }
  if (order.status !== ('ASSIGNED' satisfies WorkOrderStatusValue)) {
    return false
  }
  const assigned = parseDateTime(order.assignedAt)
  return assigned !== null && nowMs - assigned > thresholdMs
}
