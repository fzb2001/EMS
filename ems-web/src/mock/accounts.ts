import type { LoginResult, Role, UserInfo } from '@/types'

export interface DemoAccount extends UserInfo {
  password: string
}

export const DEMO_PASSWORD = '123456'

/**
 * M0 登录占位账号：与《开发文档》9.1 演示账号表保持一致（7 个账号，密码统一 123456）。
 * M1 接入真实登录接口后由后端 sys_user 校验替换。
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
    deptName: null,
    isSupervisor: false
  },
  {
    id: 2,
    username: 'equip',
    password: DEMO_PASSWORD,
    realName: '王管理',
    role: 'EQUIP_MANAGER',
    roleLabel: '设备管理员',
    deptId: null,
    deptName: null,
    isSupervisor: false
  },
  {
    id: 3,
    username: 'tech01',
    password: DEMO_PASSWORD,
    realName: '李维修',
    role: 'TECHNICIAN',
    roleLabel: '维修技术人员',
    deptId: 3,
    deptName: '维修班组',
    isSupervisor: false
  },
  {
    id: 4,
    username: 'tech02',
    password: DEMO_PASSWORD,
    realName: '王技术',
    role: 'TECHNICIAN',
    roleLabel: '维修技术人员',
    deptId: 3,
    deptName: '维修班组',
    isSupervisor: false
  },
  {
    id: 5,
    username: 'op01',
    password: DEMO_PASSWORD,
    realName: '张生产',
    role: 'OPERATOR',
    roleLabel: '生产人员',
    deptId: 1,
    deptName: '一车间',
    isSupervisor: false
  },
  {
    id: 6,
    username: 'sup01',
    password: DEMO_PASSWORD,
    realName: '赵主管',
    role: 'OPERATOR',
    roleLabel: '生产人员',
    deptId: 1,
    deptName: '一车间',
    isSupervisor: true
  },
  {
    id: 7,
    username: 'op02',
    password: DEMO_PASSWORD,
    realName: '李二车间',
    role: 'OPERATOR',
    roleLabel: '生产人员',
    deptId: 2,
    deptName: '二车间',
    isSupervisor: false
  }
]

export const DEMO_ROLE_LABELS: Record<Role, string> = {
  ADMIN: '系统管理员',
  EQUIP_MANAGER: '设备管理员',
  TECHNICIAN: '维修技术人员',
  OPERATOR: '生产人员'
}

/**
 * 占位登录：用户名与密码不匹配时统一返回同一提示，避免泄露账号是否存在。
 */
export function mockLogin(username: string, password: string): LoginResult {
  const normalized = (username ?? '').trim()
  const account = DEMO_ACCOUNTS.find((item) => item.username === normalized)
  if (!account || account.password !== password) {
    throw new Error('用户名或密码错误')
  }
  const { password: _password, ...user } = account
  const payload = btoa(unescape(encodeURIComponent(JSON.stringify({ sub: user.id, role: user.role }))))
  return {
    token: `mock.${payload}.${Date.now()}`,
    user
  }
}
