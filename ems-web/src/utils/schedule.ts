const WEEKDAY_LABELS = ['周一', '周二', '周三', '周四', '周五', '周六', '周日']

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

/** Date → 本地日期字符串 yyyy-MM-dd */
export function formatDate(date: Date): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/** yyyy-MM-dd → 本地零点 Date */
export function parseDate(value: string): Date {
  const [year, month, day] = value.split('-').map(Number)
  return new Date(year, (month || 1) - 1, day || 1)
}

/** 日期字符串加减天数（不受时区/夏令时影响） */
export function addDays(dateStr: string, days: number): string {
  const date = parseDate(dateStr)
  date.setDate(date.getDate() + days)
  return formatDate(date)
}

/** 取所在周的周一（周一为一周第一天） */
export function mondayOf(dateStr: string): string {
  const date = parseDate(dateStr)
  const weekday = date.getDay() === 0 ? 7 : date.getDay()
  date.setDate(date.getDate() - (weekday - 1))
  return formatDate(date)
}

export function todayString(): string {
  return formatDate(new Date())
}

export interface WeekDay {
  date: string
  weekdayLabel: string
  monthDay: string
  isToday: boolean
  isPast: boolean
}

/** 构造一周 7 天的展示数据（周一到周日） */
export function buildWeekDays(weekStart: string, today: string = todayString()): WeekDay[] {
  const days: WeekDay[] = []
  for (let i = 0; i < 7; i++) {
    const date = addDays(weekStart, i)
    const [, month, day] = date.split('-')
    days.push({
      date,
      weekdayLabel: WEEKDAY_LABELS[i],
      monthDay: `${month}-${day}`,
      isToday: date === today,
      isPast: date < today
    })
  }
  return days
}

/** 过去日期只读（今天及以后可维护） */
export function canEditDate(date: string, today: string = todayString()): boolean {
  return date >= today
}
