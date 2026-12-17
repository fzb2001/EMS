/** PM 计划页面展示工具：执行率、状态与生成结果标签色。 */

export function formatExecutionRate(closedCount: number, generatedCount: number): string {
  if (!generatedCount || generatedCount <= 0) {
    return '—'
  }
  const closed = Math.max(0, closedCount || 0)
  const percent = Math.round((closed / generatedCount) * 100)
  return `${closed}/${generatedCount}（${percent}%）`
}

export function pmStatusTagType(status: string): 'success' | 'warning' | 'info' {
  if (status === 'ACTIVE') return 'success'
  if (status === 'SUSPENDED') return 'warning'
  return 'info'
}

export function pmResultTagType(result: string): 'success' | 'warning' | 'danger' | 'info' {
  switch (result) {
    case 'GENERATED':
      return 'success'
    case 'SKIPPED_UNFINISHED':
      return 'danger'
    case 'SKIPPED_OCCUPIED':
      return 'warning'
    default:
      return 'info'
  }
}
