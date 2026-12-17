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
