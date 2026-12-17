import { http } from '@/api/http'
import type {
  PageResult,
  PmGenerateResult,
  PmGenerationLog,
  PmGenerationLogQuery,
  PmPlan,
  PmPlanPayload,
  PmPlanQuery,
  PmPlanStatusValue
} from '@/types'

export function pagePmPlans(params: PmPlanQuery): Promise<PageResult<PmPlan>> {
  const query: Record<string, unknown> = { pageNum: params.pageNum, pageSize: params.pageSize }
  if (params.keyword) query.keyword = params.keyword
  if (params.status) query.status = params.status
  if (params.equipmentId) query.equipmentId = params.equipmentId
  return http.get<PageResult<PmPlan>>('/pm/plans', query)
}

export function createPmPlan(payload: PmPlanPayload): Promise<PmPlan> {
  return http.post<PmPlan>('/pm/plans', payload)
}

export function updatePmPlan(id: number, payload: PmPlanPayload): Promise<PmPlan> {
  return http.put<PmPlan>(`/pm/plans/${id}`, payload)
}

export function deletePmPlan(id: number): Promise<void> {
  return http.delete<void>(`/pm/plans/${id}`)
}

export function changePmPlanStatus(id: number, status: PmPlanStatusValue): Promise<PmPlan> {
  return http.put<PmPlan>(`/pm/plans/${id}/status`, { status })
}

export function generatePmOrder(id: number): Promise<PmGenerateResult> {
  return http.post<PmGenerateResult>(`/pm/plans/${id}/generate`)
}

export function pagePmLogs(params: PmGenerationLogQuery): Promise<PageResult<PmGenerationLog>> {
  const query: Record<string, unknown> = { pageNum: params.pageNum, pageSize: params.pageSize }
  if (params.planId) query.planId = params.planId
  if (params.result) query.result = params.result
  if (params.keyword) query.keyword = params.keyword
  return http.get<PageResult<PmGenerationLog>>('/pm/generation-logs', query)
}
