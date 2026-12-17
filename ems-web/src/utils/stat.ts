/**
 * 统计报表格式化工具：
 * 除零指标由后端返回 null，前端统一显示「—」（见《开发文档》6.15 实现要求第 3 条）。
 */

/** 数值展示：null/undefined/NaN → 「—」；否则按指定小数位展示 */
export function formatNullable(value: number | null | undefined, digits = 1): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) {
    return '—'
  }
  return Number(value).toFixed(digits)
}

/** 故障率：null → 「—」；最多 2 位小数且至少保留 1 位（2.00 → 2.0，0.75 → 0.75） */
export function formatRate(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) {
    return '—'
  }
  return Number(value)
    .toFixed(2)
    .replace(/(\.\d)0$/, '$1')
}

/** 金额：null → 「—」；保留 2 位小数 */
export function formatMoney(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(Number(value))) {
    return '—'
  }
  return Number(value).toFixed(2)
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

/** 本地日期格式化为 YYYY-MM-DD（不做 UTC 转换，避免跨时区偏移一天） */
export function formatLocalDate(date: Date): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
}

/** 默认统计区间：近 30 天（含今天） */
export function defaultStatRange(today: Date = new Date()): [string, string] {
  const end = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  const start = new Date(end.getFullYear(), end.getMonth(), end.getDate() - 29)
  return [formatLocalDate(start), formatLocalDate(end)]
}
