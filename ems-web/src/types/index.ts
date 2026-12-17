export type Role = 'ADMIN' | 'EQUIP_MANAGER' | 'TECHNICIAN' | 'OPERATOR'

export interface UserInfo {
  id: number
  username: string
  realName: string
  phone?: string | null
  role: Role
  roleLabel: string
  deptId: number | null
  deptName: string | null
  isSupervisor: boolean
  status?: number
  createdAt?: string
}

export interface LoginPayload {
  username: string
  password: string
}

export interface LoginResult {
  token: string
  user: UserInfo
}

export interface ChangePasswordPayload {
  oldPassword: string
  newPassword: string
}

export interface PageResult<T> {
  list: T[]
  total: number
  pageNum: number
  pageSize: number
}

export interface EnumOption {
  value: string
  label: string
}

export type EnumMap = Record<string, EnumOption[]>

export interface Department {
  id: number
  name: string
  code: string
  sortOrder: number
  status: number
  createdAt?: string
}

export interface UserOption {
  id: number
  username: string
  realName: string
  deptId: number | null
  deptName: string | null
}

export interface UserPayload {
  username?: string
  realName: string
  phone?: string
  role: Role
  deptId: number | null
  isSupervisor: boolean
  password?: string
}

export interface UserQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  role?: Role | ''
  deptId?: number | null
  status?: number | ''
}

export interface DictItem {
  id: number
  typeCode: string
  typeName: string
  itemCode: string
  itemLabel: string
  sortOrder: number
  status: number
  remark: string | null
  createdAt?: string
}

export interface DictItemPayload {
  typeCode: string
  typeName: string
  itemCode: string
  itemLabel: string
  sortOrder: number
  status: number
  remark: string
}

export interface DictOption {
  typeCode: string
  typeName: string
  itemCode: string
  itemLabel: string
  sortOrder: number
}

export interface DepartmentPayload {
  name: string
  code: string
  sortOrder: number
  status: number
}

export interface LocationNode {
  id: number
  parentId: number
  level: number
  name: string
  code: string
  sortOrder: number
  children: LocationNode[]
}

export interface CategoryNode {
  id: number
  parentId: number
  name: string
  code: string
  sortOrder: number
  children: CategoryNode[]
}

export interface LocationPayload {
  parentId: number
  name: string
  code: string
  sortOrder: number
}

export interface CategoryPayload {
  name: string
  code: string
  parentId: number
  sortOrder: number
}

export type EquipmentStatusValue = 'RUNNING' | 'MAINTENANCE' | 'STOPPED' | 'SCRAPPED'

export interface ActiveOrder {
  id: number
  orderNo: string
  status: string
  statusLabel: string
  priority: string
  priorityLabel: string
  reporterName: string
  faultDesc: string
  createdAt: string
  assigneeName: string | null
}

export interface Equipment {
  id: number
  code: string
  name: string
  categoryId: number | null
  categoryName: string | null
  locationId: number | null
  locationPath: string
  deptId: number | null
  deptName: string | null
  model: string | null
  manufacturer: string | null
  purchaseDate: string | null
  status: EquipmentStatusValue
  statusLabel: string
  manualMaintenance: boolean
  qrCodeUrl: string | null
  remark: string | null
  createdAt: string
  activeOrder: ActiveOrder | null
}

export interface EquipmentPayload {
  name: string
  categoryId: number | null
  locationId: number | null
  model: string
  manufacturer: string
  purchaseDate: string
  remark: string
}

export interface EquipmentQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  deptId?: number | null
  categoryId?: number | null
  locationId?: number | null
  status?: EquipmentStatusValue | ''
}
