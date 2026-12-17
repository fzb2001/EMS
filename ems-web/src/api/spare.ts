import { http } from '@/api/http'
import type {
  PageResult,
  Part,
  PartPayload,
  PartQuery,
  SpareUsageItem,
  SpareUsagePayload,
  SpareUsageQuery,
  SpareUsageResult,
  StockAdjustPayload,
  StockAdjustResult,
  StockLogItem,
  StockLogQuery
} from '@/types'

export function pageParts(query: PartQuery): Promise<PageResult<Part>> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.keyword) params.keyword = query.keyword
  if (query.lowStock) params.lowStock = true
  return http.get<PageResult<Part>>('/parts', params)
}

export function createPart(payload: PartPayload): Promise<Part> {
  return http.post<Part>('/parts', payload)
}

export function updatePart(id: number, payload: PartPayload): Promise<Part> {
  return http.put<Part>(`/parts/${id}`, payload)
}

export function deletePart(id: number): Promise<void> {
  return http.delete<void>(`/parts/${id}`)
}

export function adjustPartStock(id: number, payload: StockAdjustPayload): Promise<StockAdjustResult> {
  return http.post<StockAdjustResult>(`/parts/${id}/stock-adjust`, payload)
}

export function fetchPartLogs(id: number, pageNum: number, pageSize: number): Promise<PageResult<StockLogItem>> {
  return http.get<PageResult<StockLogItem>>(`/parts/${id}/logs`, { pageNum, pageSize })
}

export function pageStockLogs(query: StockLogQuery): Promise<PageResult<StockLogItem>> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.partId) params.partId = query.partId
  if (query.changeType) params.changeType = query.changeType
  if (query.startDate) params.startDate = query.startDate
  if (query.endDate) params.endDate = query.endDate
  return http.get<PageResult<StockLogItem>>('/stock-logs', params)
}

export function useSparePart(payload: SpareUsagePayload): Promise<SpareUsageResult> {
  return http.post<SpareUsageResult>('/spare-usages', payload)
}

export function pageSpareUsages(query: SpareUsageQuery): Promise<PageResult<SpareUsageItem>> {
  const params: Record<string, unknown> = {
    pageNum: query.pageNum,
    pageSize: query.pageSize
  }
  if (query.workOrderId) params.workOrderId = query.workOrderId
  if (query.partId) params.partId = query.partId
  if (query.startDate) params.startDate = query.startDate
  if (query.endDate) params.endDate = query.endDate
  return http.get<PageResult<SpareUsageItem>>('/spare-usages', params)
}
