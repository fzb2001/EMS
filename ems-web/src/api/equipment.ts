import { http } from '@/api/http'
import type {
  EquipmentHistoryItem,
  CategoryNode,
  CategoryPayload,
  Equipment,
  EquipmentPayload,
  EquipmentQuery,
  EquipmentStatusValue,
  LocationNode,
  LocationPayload,
  PageResult
} from '@/types'

// ---------- 位置树 ----------
export function fetchLocationTree(): Promise<LocationNode[]> {
  return http.get<LocationNode[]>('/locations/tree')
}

export function createLocation(payload: LocationPayload): Promise<LocationNode> {
  return http.post<LocationNode>('/locations', payload)
}

export function updateLocation(id: number, payload: { name: string; sortOrder: number }): Promise<LocationNode> {
  return http.put<LocationNode>(`/locations/${id}`, payload)
}

export function deleteLocation(id: number): Promise<void> {
  return http.delete<void>(`/locations/${id}`)
}

// ---------- 设备分类 ----------
export function fetchCategoryTree(): Promise<CategoryNode[]> {
  return http.get<CategoryNode[]>('/categories')
}

export function createCategory(payload: CategoryPayload): Promise<CategoryNode> {
  return http.post<CategoryNode>('/categories', payload)
}

export function updateCategory(id: number, payload: CategoryPayload): Promise<CategoryNode> {
  return http.put<CategoryNode>(`/categories/${id}`, payload)
}

export function deleteCategory(id: number): Promise<void> {
  return http.delete<void>(`/categories/${id}`)
}

// ---------- 设备台账 ----------
export function pageEquipments(params: EquipmentQuery): Promise<PageResult<Equipment>> {
  const query: Record<string, unknown> = { pageNum: params.pageNum, pageSize: params.pageSize }
  if (params.keyword) query.keyword = params.keyword
  if (params.deptId) query.deptId = params.deptId
  if (params.categoryId) query.categoryId = params.categoryId
  if (params.locationId) query.locationId = params.locationId
  if (params.status) query.status = params.status
  return http.get<PageResult<Equipment>>('/equipments', query)
}

export function getEquipment(id: number): Promise<Equipment> {
  return http.get<Equipment>(`/equipments/${id}`)
}

export function createEquipment(payload: EquipmentPayload): Promise<Equipment> {
  return http.post<Equipment>('/equipments', payload)
}

export function updateEquipment(id: number, payload: EquipmentPayload): Promise<Equipment> {
  return http.put<Equipment>(`/equipments/${id}`, payload)
}

export function deleteEquipment(id: number): Promise<void> {
  return http.delete<void>(`/equipments/${id}`)
}

export function changeEquipmentStatus(
  id: number,
  targetStatus: EquipmentStatusValue,
  remark = ''
): Promise<Equipment> {
  return http.put<Equipment>(`/equipments/${id}/status`, { targetStatus, remark })
}

export function fetchEquipmentQrCode(id: number): Promise<Blob> {
  return http.get<Blob>(`/equipments/${id}/qrcode`, undefined, { responseType: 'blob' })
}

export function fetchEquipmentHistory(id: number): Promise<EquipmentHistoryItem[]> {
  return http.get<EquipmentHistoryItem[]>(`/equipments/${id}/history`)
}
