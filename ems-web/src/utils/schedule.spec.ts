import { describe, expect, it } from 'vitest'
import { addDays, buildWeekDays, canEditDate, formatDate, mondayOf, parseDate } from '@/utils/schedule'

describe('schedule 周计算工具', () => {
  it('日期格式化与解析保持本地日期', () => {
    expect(formatDate(new Date(2026, 11, 17))).toBe('2026-12-17')
    expect(formatDate(parseDate('2026-01-05'))).toBe('2026-01-05')
  })

  it('mondayOf：周四/周日/周一均落到所在周周一', () => {
    expect(mondayOf('2026-12-17')).toBe('2026-12-14')
    expect(mondayOf('2026-12-20')).toBe('2026-12-14')
    expect(mondayOf('2026-12-14')).toBe('2026-12-14')
  })

  it('addDays 跨月与跨年正确', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
    expect(addDays('2026-03-01', -1)).toBe('2026-02-28')
    expect(addDays('2026-12-14', 6)).toBe('2026-12-20')
  })

  it('buildWeekDays 返回周一到周日 7 天并标记今日与过去', () => {
    const days = buildWeekDays('2026-12-14', '2026-12-17')
    expect(days).toHaveLength(7)
    expect(days.map((d) => d.weekdayLabel)).toEqual(['周一', '周二', '周三', '周四', '周五', '周六', '周日'])
    expect(days[0].date).toBe('2026-12-14')
    expect(days[6].date).toBe('2026-12-20')
    expect(days[3].isToday).toBe(true)
    expect(days[3].monthDay).toBe('12-17')
    expect(days.slice(0, 3).every((d) => d.isPast)).toBe(true)
    expect(days.slice(3).every((d) => !d.isPast)).toBe(true)
  })

  it('canEditDate：过去日期只读，今天与未来可编辑', () => {
    expect(canEditDate('2026-12-16', '2026-12-17')).toBe(false)
    expect(canEditDate('2026-12-17', '2026-12-17')).toBe(true)
    expect(canEditDate('2026-12-18', '2026-12-17')).toBe(true)
  })
})
