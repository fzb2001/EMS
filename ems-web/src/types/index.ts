export type Role = 'ADMIN' | 'EQUIP_MANAGER' | 'TECHNICIAN' | 'OPERATOR'

export interface UserInfo {
  id: number
  username: string
  realName: string
  role: Role
  roleLabel: string
  deptId: number | null
  deptName: string | null
  isSupervisor: boolean
}

export interface LoginPayload {
  username: string
  password: string
}

export interface LoginResult {
  token: string
  user: UserInfo
}
