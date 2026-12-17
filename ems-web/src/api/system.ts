import { http } from '@/api/http'
import type {
  Department,
  DepartmentPayload,
  DictItem,
  DictItemPayload,
  DictOption,
  EnumMap,
  PageResult,
  Role,
  UserInfo,
  UserOption,
  UserPayload,
  UserQuery
} from '@/types'

// ---------- 用户管理 ----------
export function pageUsers(params: UserQuery): Promise<PageResult<UserInfo>> {
  const query: Record<string, unknown> = {
    pageNum: params.pageNum,
    pageSize: params.pageSize
  }
  if (params.keyword) query.keyword = params.keyword
  if (params.role) query.role = params.role
  if (params.deptId) query.deptId = params.deptId
  if (params.status !== '' && params.status !== null && params.status !== undefined) {
    query.status = params.status
  }
  return http.get<PageResult<UserInfo>>('/system/users', query)
}

export function getUser(id: number): Promise<UserInfo> {
  return http.get<UserInfo>(`/system/users/${id}`)
}

export function createUser(payload: UserPayload): Promise<UserInfo> {
  return http.post<UserInfo>('/system/users', payload)
}

export function updateUser(id: number, payload: UserPayload): Promise<UserInfo> {
  return http.put<UserInfo>(`/system/users/${id}`, payload)
}

export function updateUserStatus(id: number, status: number): Promise<void> {
  return http.put<void>(`/system/users/${id}/status`, { status })
}

export function resetUserPassword(id: number): Promise<void> {
  return http.put<void>(`/system/users/${id}/reset-password`)
}

export function deleteUser(id: number): Promise<void> {
  return http.delete<void>(`/system/users/${id}`)
}

// ---------- 车间管理 ----------
export function listDepartments(): Promise<Department[]> {
  return http.get<Department[]>('/system/departments')
}

export function createDepartment(payload: DepartmentPayload): Promise<Department> {
  return http.post<Department>('/system/departments', payload)
}

export function updateDepartment(id: number, payload: DepartmentPayload): Promise<Department> {
  return http.put<Department>(`/system/departments/${id}`, payload)
}

export function deleteDepartment(id: number): Promise<void> {
  return http.delete<void>(`/system/departments/${id}`)
}

// ---------- 数据字典 ----------
export function pageDicts(params: { typeCode?: string; pageNum: number; pageSize: number }): Promise<PageResult<DictItem>> {
  const query: Record<string, unknown> = { pageNum: params.pageNum, pageSize: params.pageSize }
  if (params.typeCode) query.typeCode = params.typeCode
  return http.get<PageResult<DictItem>>('/system/dicts', query)
}

export function createDict(payload: DictItemPayload): Promise<DictItem> {
  return http.post<DictItem>('/system/dicts', payload)
}

export function updateDict(id: number, payload: DictItemPayload): Promise<DictItem> {
  return http.put<DictItem>(`/system/dicts/${id}`, payload)
}

export function deleteDict(id: number): Promise<void> {
  return http.delete<void>(`/system/dicts/${id}`)
}

// ---------- 元数据 ----------
export function fetchEnums(): Promise<EnumMap> {
  return http.get<EnumMap>('/meta/enums')
}

export function fetchMetaDicts(typeCode?: string): Promise<DictOption[]> {
  return http.get<DictOption[]>('/meta/dicts', typeCode ? { typeCode } : undefined)
}

export function fetchTechnicians(): Promise<UserOption[]> {
  return http.get<UserOption[]>('/meta/technicians')
}

export function fetchSupervisors(deptId?: number | null): Promise<UserOption[]> {
  return http.get<UserOption[]>('/meta/supervisors', deptId ? { deptId } : undefined)
}

export type { Role }
