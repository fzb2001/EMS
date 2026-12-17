import { http } from '@/api/http'
import type {
  ScheduleCopyPayload,
  ScheduleCopyResult,
  ScheduleCreatePayload,
  ScheduleItem
} from '@/types'

export function fetchSchedules(startDate: string, endDate: string): Promise<ScheduleItem[]> {
  return http.get<ScheduleItem[]>('/schedules', { startDate, endDate })
}

export function fetchTodaySchedule(): Promise<ScheduleItem[]> {
  return http.get<ScheduleItem[]>('/schedules/today')
}

export function createSchedules(payload: ScheduleCreatePayload): Promise<ScheduleItem[]> {
  return http.post<ScheduleItem[]>('/schedules', payload)
}

export function deleteSchedule(id: number): Promise<void> {
  return http.delete<void>(`/schedules/${id}`)
}

export function copySchedules(payload: ScheduleCopyPayload): Promise<ScheduleCopyResult> {
  return http.post<ScheduleCopyResult>('/schedules/copy', payload)
}
