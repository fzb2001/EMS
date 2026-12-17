import { describe, expect, it } from 'vitest'
import { DEMO_ACCOUNTS, DEMO_PASSWORD } from '@/config/demoAccounts'

/**
 * 登录页演示账号快捷填入数据与种子数据一致性（真实登录由后端校验，密码统一 123456）。
 */
describe('演示账号配置', () => {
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

  it('7 个演示账号的角色、车间与主管标记符合种子设计', () => {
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
      const target = expected[account.username]
      expect(target).toBeDefined()
      expect(account.role).toBe(target.role)
      expect(account.deptId).toBe(target.deptId)
      expect(account.isSupervisor).toBe(target.isSupervisor)
      expect(account.roleLabel).toBeTruthy()
      expect(account.realName).toBeTruthy()
    }
  })
})
