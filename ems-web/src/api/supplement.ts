import { http } from '@/api/http'
import type {
  PageResult,
  SupplementAction,
  SupplementCreatePayload,
  SupplementQuery,
  SupplementRecord
} from '@/types'

export function submitSupplement(payload: SupplementCreatePayload): Promise<SupplementRecord> {
  return http.post<SupplementRecord>('/supplements', payload)
}

export function pageSupplements(query: SupplementQuery): Promise<PageResult<SupplementRecord>> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.status) params.status = query.status
  if (query.workOrderId) params.workOrderId = query.workOrderId
  if (query.applicantId) params.applicantId = query.applicantId
  if (query.keyword) params.keyword = query.keyword
  return http.get<PageResult<SupplementRecord>>('/supplements', params)
}

export function fetchPendingSupplements(): Promise<SupplementRecord[]> {
  return http.get<SupplementRecord[]>('/supplements/pending')
}

export function getSupplement(id: number): Promise<SupplementRecord> {
  return http.get<SupplementRecord>(`/supplements/${id}`)
}

export function approveSupplement(id: number): Promise<SupplementAction> {
  return http.post<SupplementAction>(`/supplements/${id}/approve`)
}

export function rejectSupplement(id: number, reason: string): Promise<SupplementAction> {
  return http.post<SupplementAction>(`/supplements/${id}/reject`, { reason })
}

export function withdrawSupplement(id: number): Promise<SupplementAction> {
  return http.post<SupplementAction>(`/supplements/${id}/withdraw`)
}
