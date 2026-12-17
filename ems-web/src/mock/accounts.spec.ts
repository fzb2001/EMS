import { describe, expect, it } from 'vitest'
import { DEMO_ACCOUNTS, DEMO_PASSWORD, mockLogin } from '@/mock/accounts'

describe('演示账号（M0 登录占位）', () => {
  it('包含开发文档 9.1 规定的 7 个演示账号，密码统一 123456', () => {
    expect(DEMO_PASSWORD).toBe('123456')
    expect(DEMO_ACCOUNTS.map((account) => account.username)).toEqual([
      'admin',
      'equip',
      'tech01',
      'tech02',
      'op01',
      'sup01',
      'op02'
    ])
    expect(DEMO_ACCOUNTS.every((account) => account.password === '123456')).toBe(true)
  })

  it('7 个演示账号均可登录并返回角色/车间/主管标记，且响应不含密码', () => {
    const expected: Record<string, { role: string; deptId: number | null; isSupervisor: boolean }> = {
      admin: { role: 'ADMIN', deptId: null, isSupervisor: false },
      equip: { role: 'EQUIP_MANAGER', deptId: null, isSupervisor: false },
      tech01: { role: 'TECHNICIAN', deptId: 3, isSupervisor: false },
      tech02: { role: 'TECHNICIAN', deptId: 3, isSupervisor: false },
      op01: { role: 'OPERATOR', deptId: 1, isSupervisor: false },
      sup01: { role: 'OPERATOR', deptId: 1, isSupervisor: true },
      op02: { role: 'OPERATOR', deptId: 2, isSupervisor: false }
    }

    for (const account of DEMO_ACCOUNTS) {
      const result = mockLogin(account.username, '123456')
      expect(result.token.startsWith('mock.')).toBe(true)
      expect(result.user.username).toBe(account.username)
      expect(result.user.role).toBe(expected[account.username].role)
      expect(result.user.deptId).toBe(expected[account.username].deptId)
      expect(result.user.isSupervisor).toBe(expected[account.username].isSupervisor)
      expect(result.user.roleLabel).toBeTruthy()
      expect('password' in result.user).toBe(false)
    }
  })

  it('密码错误与账号不存在返回同一提示，不泄露账号是否存在', () => {
    expect(() => mockLogin('op01', '000000')).toThrow('用户名或密码错误')
    expect(() => mockLogin('not-exist', '123456')).toThrow('用户名或密码错误')
    expect(() => mockLogin('', '')).toThrow('用户名或密码错误')
  })
})
