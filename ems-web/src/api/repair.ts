import { http } from '@/api/http'
import type {
  PageResult,
  RepairDetail,
  RepairItem,
  RepairQuery,
  ScanResult,
  SubmitRepairPayload,
  SubmitRepairResult,
  WorkOrderBrief
} from '@/types'

export function submitRepair(payload: SubmitRepairPayload): Promise<SubmitRepairResult> {
  return http.post<SubmitRepairResult>('/repairs', payload)
}

export function pageRepairs(query: RepairQuery): Promise<PageResult<RepairItem>> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.status) params.status = query.status
  if (query.deptId) params.deptId = query.deptId
  if (query.equipmentId) params.equipmentId = query.equipmentId
  if (query.keyword) params.keyword = query.keyword
  if (query.priority) params.priority = query.priority
  if (query.startDate) params.startDate = query.startDate
  if (query.endDate) params.endDate = query.endDate
  return http.get<PageResult<RepairItem>>('/repairs', params)
}

export function fetchMyRepairs(): Promise<RepairItem[]> {
  return http.get<RepairItem[]>('/repairs/my')
}

export function getRepair(id: number): Promise<RepairDetail> {
  return http.get<RepairDetail>(`/repairs/${id}`)
}

export function cancelRepair(id: number, reason?: string): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/repairs/${id}/cancel`, reason ? { reason } : {})
}

export function fetchScan(code: string): Promise<ScanResult> {
  return http.get<ScanResult>('/equipments/scan', { code })
}
