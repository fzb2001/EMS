import { http } from '@/api/http'
import type {
  PageResult,
  WorkOrderBrief,
  WorkOrderDetail,
  WorkOrderItem,
  WorkOrderQuery
} from '@/types'

function toParams(query: WorkOrderQuery): Record<string, unknown> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.orderNo) params.orderNo = query.orderNo
  if (query.equipmentKeyword) params.equipmentKeyword = query.equipmentKeyword
  if (query.status && query.status.length > 0) params.status = query.status.join(',')
  if (query.priority) params.priority = query.priority
  if (query.assigneeId) params.assigneeId = query.assigneeId
  if (query.deptId) params.deptId = query.deptId
  if (query.startDate) params.startDate = query.startDate
  if (query.endDate) params.endDate = query.endDate
  if (query.overdueOnly) params.overdueOnly = true
  if (query.sort) params.sort = query.sort
  return params
}

export function pageWorkOrders(query: WorkOrderQuery): Promise<PageResult<WorkOrderItem>> {
  return http.get<PageResult<WorkOrderItem>>('/work-orders', toParams(query))
}

export function pageMyWorkOrders(query: WorkOrderQuery): Promise<PageResult<WorkOrderItem>> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.status && query.status.length > 0) params.status = query.status.join(',')
  if (query.sort) params.sort = query.sort
  return http.get<PageResult<WorkOrderItem>>('/work-orders/my', params)
}

export function getWorkOrder(id: number): Promise<WorkOrderDetail> {
  return http.get<WorkOrderDetail>(`/work-orders/${id}`)
}

export function assignWorkOrder(
  id: number,
  payload: { assigneeId: number; remark?: string }
): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/assign`, payload)
}

export function reassignWorkOrder(
  id: number,
  payload: { assigneeId: number; remark?: string }
): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/reassign`, payload)
}

export function acceptWorkOrder(id: number): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/accept`)
}

export function cancelWorkOrder(
  id: number,
  payload: { reason: string; equipmentRestored?: boolean }
): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/cancel`, payload)
}

export interface CompleteWorkOrderPayload {
  faultCause: string
  repairAction: string
  workHours: number
  recoveryTime?: string
}

export function completeWorkOrder(
  id: number,
  payload: CompleteWorkOrderPayload
): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/complete`, payload)
}

export function confirmWorkOrder(id: number, remark?: string): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/confirm`, { remark: remark || undefined })
}

export function rejectWorkOrder(id: number, reason: string): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/reject`, { reason })
}

export function shortageWorkOrder(
  id: number,
  payload: { flag: boolean; remark?: string }
): Promise<WorkOrderBrief> {
  return http.post<WorkOrderBrief>(`/work-orders/${id}/shortage`, payload)
}

export function changeWorkOrderPriority(
  id: number,
  payload: { priority: 'URGENT' | 'NORMAL' | 'LOW'; reason: string }
): Promise<WorkOrderBrief> {
  return http.put<WorkOrderBrief>(`/work-orders/${id}/priority`, payload)
}
