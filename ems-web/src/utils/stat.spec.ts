import { describe, expect, it } from 'vitest'
import { defaultStatRange, formatMoney, formatNullable, formatRate } from './stat'

describe('stat 格式化工具', () => {
  it('formatNullable：null/undefined/NaN 显示 —，数值按位数显示', () => {
    expect(formatNullable(null, 1)).toBe('—')
    expect(formatNullable(undefined, 1)).toBe('—')
    expect(formatNullable(Number.NaN, 1)).toBe('—')
    expect(formatNullable(0, 1)).toBe('0.0')
    expect(formatNullable(118.5, 1)).toBe('118.5')
    expect(formatNullable(1.25, 1)).toBe('1.3')
  })

  it('formatRate：null 显示 —，最多 2 位小数并至少保留 1 位', () => {
    expect(formatRate(null)).toBe('—')
    expect(formatRate(undefined)).toBe('—')
    expect(formatRate(0)).toBe('0.0')
    expect(formatRate(2)).toBe('2.0')
    expect(formatRate(0.75)).toBe('0.75')
    expect(formatRate(1.5)).toBe('1.5')
    expect(formatRate(1.666)).toBe('1.67')
  })

  it('formatMoney：null 显示 —，金额保留 2 位小数', () => {
    expect(formatMoney(null)).toBe('—')
    expect(formatMoney(450)).toBe('450.00')
    expect(formatMoney(0)).toBe('0.00')
    expect(formatMoney(3200.5)).toBe('3200.50')
  })

  it('defaultStatRange：默认近 30 天（含今天），本地时区格式化', () => {
    expect(defaultStatRange(new Date(2026, 11, 17))).toEqual(['2026-11-18', '2026-12-17'])
    // 2026-03-01 往前 29 天 = 2026-01-31（2026 年 2 月 28 天）
    expect(defaultStatRange(new Date(2026, 2, 1))).toEqual(['2026-01-31', '2026-03-01'])
  })
})
