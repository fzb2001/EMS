import { describe, expect, it } from 'vitest'
import { formatExecutionRate, pmResultTagType, pmStatusTagType } from './pm'

describe('pm 展示工具', () => {
  it('formatExecutionRate：已关闭/应执行期次（生成成功记录数），无记录显示 —', () => {
    expect(formatExecutionRate(0, 0)).toBe('—')
    expect(formatExecutionRate(0, 2)).toBe('0/2（0%）')
    expect(formatExecutionRate(1, 2)).toBe('1/2（50%）')
    expect(formatExecutionRate(2, 2)).toBe('2/2（100%）')
  })

  it('pmStatusTagType：启用/挂起/停用 对应标签色', () => {
    expect(pmStatusTagType('ACTIVE')).toBe('success')
    expect(pmStatusTagType('SUSPENDED')).toBe('warning')
    expect(pmStatusTagType('DISABLED')).toBe('info')
  })

  it('pmResultTagType：生成成功与三类跳过 对应标签色', () => {
    expect(pmResultTagType('GENERATED')).toBe('success')
    expect(pmResultTagType('SKIPPED_UNFINISHED')).toBe('danger')
    expect(pmResultTagType('SKIPPED_OCCUPIED')).toBe('warning')
    expect(pmResultTagType('SKIPPED_DEVICE_UNAVAILABLE')).toBe('info')
    expect(pmResultTagType('UNKNOWN')).toBe('info')
  })
})
