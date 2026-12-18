import { describe, expect, it } from 'vitest'
import {
  collectMenuRoutes,
  filterMenusByRole,
  resolveBreadcrumb,
  type MenuItem
} from '@/config/menus'

function titles(items: MenuItem[]): string[] {
  return items.flatMap((item) => [item.title, ...(item.children ? titles(item.children) : [])])
}

describe('filterMenusByRole', () => {
  it('未登录（无角色）不返回任何菜单', () => {
    expect(filterMenusByRole(null)).toEqual([])
    expect(filterMenusByRole(undefined)).toEqual([])
  })

  it('ADMIN 可见系统管理与全部业务菜单，不包含技术员专属「我的工单」', () => {
    const list = titles(filterMenusByRole('ADMIN'))
    expect(list).toEqual(
      expect.arrayContaining([
        '工作台',
        '设备台账',
        '设备管理',
        '位置管理',
        '设备分类',
        '工单管理',
        '工单查询',
        '报修单',
        '补充报修',
        '值班排班',
        '预防性维护',
        '备件台账',
        '领用记录',
        '库存流水',
        '统计报表',
        '系统管理',
        '用户管理',
        '车间管理',
        '数据字典'
      ])
    )
    expect(list).not.toContain('我的工单')
  })

  it('EQUIP_MANAGER 可见设备管理与位置/分类分组、工单分组与排班/统计，不可见系统管理', () => {
    const menus = filterMenusByRole('EQUIP_MANAGER')
    const list = titles(menus)
    expect(list).toEqual(
      expect.arrayContaining([
        '工作台',
        '设备台账',
        '设备管理',
        '位置管理',
        '设备分类',
        '工单管理',
        '工单查询',
        '报修单',
        '补充报修',
        '值班排班',
        '预防性维护',
        '统计报表',
        '备件台账'
      ])
    )
    expect(list).not.toContain('系统管理')
    expect(list).not.toContain('用户管理')
    expect(list).not.toContain('我的工单')
    const workOrder = menus.find((item) => item.title === '工单管理')
    expect(workOrder?.children?.map((child) => child.title)).toEqual(['工单查询', '报修单', '补充报修'])
  })

  it('TECHNICIAN 仅可见工作台、设备台账（设备管理）、我的工单、备件台账、领用记录', () => {
    const menus = filterMenusByRole('TECHNICIAN')
    expect(titles(menus)).toEqual([
      '工作台',
      '设备台账',
      '设备管理',
      '我的工单',
      '备件台账',
      '领用记录'
    ])
    const equipment = menus.find((item) => item.title === '设备台账')
    expect(equipment?.children?.map((child) => child.path)).toEqual(['/equipment/list'])
    expect(titles(menus)).not.toContain('预防性维护')
  })

  it('OPERATOR（含主管）可见工作台/设备台账(设备管理)/工单管理(工单查询/报修单/补充报修)', () => {
    const menus = filterMenusByRole('OPERATOR')
    expect(titles(menus)).toEqual([
      '工作台',
      '设备台账',
      '设备管理',
      '工单管理',
      '工单查询',
      '报修单',
      '补充报修'
    ])
    const equipment = menus.find((item) => item.title === '设备台账')
    expect(equipment?.children?.map((child) => child.title)).toEqual(['设备管理'])
    const workOrder = menus.find((item) => item.title === '工单管理')
    expect(workOrder?.children?.map((child) => child.path)).toEqual([
      '/workorder/list',
      '/repair/list',
      '/supplement/list'
    ])
  })
})

describe('collectMenuRoutes', () => {
  it('提取全部页面路由且不包含仅分组的管理目录', () => {
    const routes = collectMenuRoutes()
    const paths = routes.map((route) => route.path)
    expect(routes).toHaveLength(17)
    expect(paths).not.toContain('/system')
    expect(paths).toEqual(expect.arrayContaining(['/dashboard', '/equipment/location', '/system/users', '/pm/plans']))
  })

  it('路由权限与菜单权限同源', () => {
    const usersRoute = collectMenuRoutes().find((route) => route.path === '/system/users')
    expect(usersRoute?.roles).toEqual(['ADMIN'])
    const equipmentRoute = collectMenuRoutes().find((route) => route.path === '/equipment/list')
    expect(equipmentRoute?.roles).toEqual(['ADMIN', 'EQUIP_MANAGER', 'TECHNICIAN', 'OPERATOR', 'PRODUCTION_SUPERVISOR'])
    const pmRoute = collectMenuRoutes().find((route) => route.path === '/pm/plans')
    expect(pmRoute?.roles).toEqual(['EQUIP_MANAGER', 'ADMIN'])
  })
})

describe('resolveBreadcrumb', () => {
  it('返回分组 + 页面两级标题，普通页面返回自身标题', () => {
    expect(resolveBreadcrumb('/system/users')).toEqual(['系统管理', '用户管理'])
    expect(resolveBreadcrumb('/equipment/list')).toEqual(['设备台账', '设备管理'])
    expect(resolveBreadcrumb('/equipment/location')).toEqual(['设备台账', '位置管理'])
    expect(resolveBreadcrumb('/workorder/list')).toEqual(['工单管理', '工单查询'])
    expect(resolveBreadcrumb('/repair/list')).toEqual(['工单管理', '报修单'])
    expect(resolveBreadcrumb('/supplement/list')).toEqual(['工单管理', '补充报修'])
    expect(resolveBreadcrumb('/pm/plans')).toEqual(['预防性维护'])
    expect(resolveBreadcrumb('/not-exist')).toEqual([])
  })
})
