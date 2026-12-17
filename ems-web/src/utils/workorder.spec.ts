import { describe, expect, it } from 'vitest'
import { isOverdue, parseDateTime } from '@/utils/workorder'

const NOW = new Date('2026-12-17T10:00:00').getTime()

describe('parseDateTime', () => {
  it('解析后端时间字符串（本地时区）', () => {
    expect(parseDateTime('2026-12-17 10:00:00')).toBe(NOW)
    expect(parseDateTime(null)).toBeNull()
    expect(parseDateTime('')).toBeNull()
    expect(parseDateTime('not-a-date')).toBeNull()
  })
})

describe('isOverdue 超时未接单判定', () => {
  it('紧急 + 已派工 + 超过 2 小时判为超时', () => {
    expect(
      isOverdue({ priority: 'URGENT', status: 'ASSIGNED', assignedAt: '2026-12-17 07:00:00' }, NOW)
    ).toBe(true)
  })

  it('紧急 + 已派工 + 未超过 2 小时不超时', () => {
    expect(
      isOverdue({ priority: 'URGENT', status: 'ASSIGNED', assignedAt: '2026-12-17 09:00:00' }, NOW)
    ).toBe(false)
  })

  it('恰好 2 小时不算超时，超过 1 分钟算超时', () => {
    expect(
      isOverdue({ priority: 'URGENT', status: 'ASSIGNED', assignedAt: '2026-12-17 08:00:00' }, NOW)
    ).toBe(false)
    expect(
      isOverdue({ priority: 'URGENT', status: 'ASSIGNED', assignedAt: '2026-12-17 07:59:00' }, NOW)
    ).toBe(true)
  })

  it('一般/低优先级即使超过 2 小时也不超时', () => {
    expect(
      isOverdue({ priority: 'NORMAL', status: 'ASSIGNED', assignedAt: '2026-12-17 05:00:00' }, NOW)
    ).toBe(false)
    expect(
      isOverdue({ priority: 'LOW', status: 'ASSIGNED', assignedAt: '2026-12-17 05:00:00' }, NOW)
    ).toBe(false)
  })

  it('非已派工状态（维修中/待确认/已关闭等）不超时', () => {
    for (const status of ['PENDING', 'IN_PROGRESS', 'WAITING_CONFIRM', 'CLOSED', 'CANCELLED']) {
      expect(
        isOverdue({ priority: 'URGENT', status, assignedAt: '2026-12-17 05:00:00' }, NOW)
      ).toBe(false)
    }
  })

  it('缺少派工时间不判定超时', () => {
    expect(isOverdue({ priority: 'URGENT', status: 'ASSIGNED', assignedAt: null }, NOW)).toBe(false)
    expect(isOverdue({ priority: 'URGENT', status: 'ASSIGNED' }, NOW)).toBe(false)
  })
})
