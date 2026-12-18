import type { Role, UserInfo } from '@/types'

export interface DemoAccount extends UserInfo {
  password: string
}

export const DEMO_PASSWORD = '123456'

/**
 * 演示账号（与种子数据一致，密码统一 123456）。
 * 登录页用于一键填入账号密码，真实认证仍由 POST /api/auth/login 完成。
 * 生产主管为独立角色 PRODUCTION_SUPERVISOR。
 */
export const DEMO_ACCOUNTS: DemoAccount[] = [
  {
    id: 1,
    username: 'admin',
    password: DEMO_PASSWORD,
    realName: '系统管理员',
    role: 'ADMIN',
    roleLabel: '系统管理员',
    deptId: null,
    deptName: null
  },
  {
    id: 2,
    username: 'equip',
    password: DEMO_PASSWORD,
    realName: '王管理',
    role: 'EQUIP_MANAGER',
    roleLabel: '设备主管',
    deptId: null,
    deptName: null
  },
  {
    id: 3,
    username: 'tech01',
    password: DEMO_PASSWORD,
    realName: '李维修',
    role: 'TECHNICIAN',
    roleLabel: '维修人员',
    deptId: 3,
    deptName: '维修班组'
  },
  {
    id: 4,
    username: 'tech02',
    password: DEMO_PASSWORD,
    realName: '王技术',
    role: 'TECHNICIAN',
    roleLabel: '维修人员',
    deptId: 3,
    deptName: '维修班组'
  },
  {
    id: 5,
    username: 'op01',
    password: DEMO_PASSWORD,
    realName: '张生产',
    role: 'OPERATOR',
    roleLabel: '生产操作员',
    deptId: 1,
    deptName: '一车间'
  },
  {
    id: 6,
    username: 'sup01',
    password: DEMO_PASSWORD,
    realName: '赵主管',
    role: 'PRODUCTION_SUPERVISOR',
    roleLabel: '生产主管',
    deptId: 1,
    deptName: '一车间'
  },
  {
    id: 7,
    username: 'op02',
    password: DEMO_PASSWORD,
    realName: '李二车间',
    role: 'OPERATOR',
    roleLabel: '生产操作员',
    deptId: 2,
    deptName: '二车间'
  }
]

export const DEMO_ROLE_LABELS: Record<Role, string> = {
  ADMIN: '系统管理员',
  EQUIP_MANAGER: '设备主管',
  TECHNICIAN: '维修人员',
  OPERATOR: '生产操作员',
  PRODUCTION_SUPERVISOR: '生产主管'
}

/** 是否为生产主管（独立角色）。 */
export function isProductionSupervisor(role: Role | null | undefined): boolean {
  return role === 'PRODUCTION_SUPERVISOR'
}
