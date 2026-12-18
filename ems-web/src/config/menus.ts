import type { Role } from '@/types'

export interface MenuItem {
  title: string
  path: string
  icon?: string
  roles: Role[]
  /** 仅作为分组标题（无对应页面路由），子项全部无权限时整个分组隐藏 */
  group?: boolean
  children?: MenuItem[]
}

const ALL_ROLES: Role[] = ['ADMIN', 'EQUIP_MANAGER', 'TECHNICIAN', 'OPERATOR', 'PRODUCTION_SUPERVISOR']
const MANAGER_AND_ADMIN: Role[] = ['EQUIP_MANAGER', 'ADMIN']
const MANAGER_ADMIN_OPERATOR: Role[] = ['EQUIP_MANAGER', 'ADMIN', 'OPERATOR', 'PRODUCTION_SUPERVISOR']

/**
 * 侧栏菜单与路由权限的唯一来源（对应《05 页面与交互设计》1.1 动态菜单按角色）。
 */
export const MENU_ITEMS: MenuItem[] = [
  { title: '工作台', path: '/dashboard', icon: 'Odometer', roles: ALL_ROLES },
  {
    title: '设备台账',
    path: '/equipment',
    icon: 'Monitor',
    roles: ALL_ROLES,
    group: true,
    children: [
      { title: '设备管理', path: '/equipment/list', icon: 'Cpu', roles: ALL_ROLES },
      { title: '位置管理', path: '/equipment/location', icon: 'Location', roles: MANAGER_AND_ADMIN },
      { title: '设备分类', path: '/equipment/category', icon: 'CollectionTag', roles: MANAGER_AND_ADMIN }
    ]
  },
  { title: '我的工单', path: '/workorder/my', icon: 'List', roles: ['TECHNICIAN'] },
  {
    title: '工单管理',
    path: '/workorder',
    icon: 'Tickets',
    roles: MANAGER_ADMIN_OPERATOR,
    group: true,
    children: [
      { title: '工单查询', path: '/workorder/list', icon: 'Search', roles: MANAGER_ADMIN_OPERATOR },
      { title: '报修单', path: '/repair/list', icon: 'Document', roles: MANAGER_ADMIN_OPERATOR },
      { title: '补充报修', path: '/supplement/list', icon: 'DocumentAdd', roles: MANAGER_ADMIN_OPERATOR }
    ]
  },
  { title: '值班排班', path: '/schedule', icon: 'Calendar', roles: MANAGER_AND_ADMIN },
  { title: '预防性维护', path: '/pm/plans', icon: 'Timer', roles: MANAGER_AND_ADMIN },
  { title: '备件台账', path: '/spare/parts', icon: 'Box', roles: [...MANAGER_AND_ADMIN, 'TECHNICIAN'] },
  {
    title: '领用记录',
    path: '/spare/usages',
    icon: 'ShoppingCart',
    roles: [...MANAGER_AND_ADMIN, 'TECHNICIAN']
  },
  { title: '库存流水', path: '/spare/logs', icon: 'Tickets', roles: MANAGER_AND_ADMIN },
  { title: '统计报表', path: '/stat/fault', icon: 'DataAnalysis', roles: MANAGER_AND_ADMIN },
  {
    title: '系统管理',
    path: '/system',
    icon: 'Setting',
    roles: ['ADMIN'],
    group: true,
    children: [
      { title: '用户管理', path: '/system/users', icon: 'User', roles: ['ADMIN'] },
      { title: '车间管理', path: '/system/depts', icon: 'OfficeBuilding', roles: ['ADMIN'] },
      { title: '数据字典', path: '/system/dicts', icon: 'Collection', roles: ['ADMIN'] }
    ]
  }
]

function filterItems(items: MenuItem[], role: Role): MenuItem[] {
  const result: MenuItem[] = []
  for (const item of items) {
    if (!item.roles.includes(role)) {
      continue
    }
    if (item.children) {
      const children = filterItems(item.children, role)
      if (children.length === 0 && item.group) {
        continue
      }
      result.push({ ...item, children })
    } else {
      result.push({ ...item })
    }
  }
  return result
}

/** 按角色过滤菜单（递归过滤子项；分组无可见子项时隐藏） */
export function filterMenusByRole(role: Role | null | undefined): MenuItem[] {
  if (!role) {
    return []
  }
  return filterItems(MENU_ITEMS, role)
}

export interface MenuRoute {
  path: string
  title: string
  roles: Role[]
}

/** 提取所有菜单对应的页面路由（用于动态生成路由表与路由守卫权限） */
export function collectMenuRoutes(items: MenuItem[] = MENU_ITEMS): MenuRoute[] {
  const routes: MenuRoute[] = []
  for (const item of items) {
    if (!item.group) {
      routes.push({ path: item.path, title: item.title, roles: item.roles })
    }
    if (item.children) {
      routes.push(...collectMenuRoutes(item.children))
    }
  }
  return routes
}

/** 当前路径对应的面包屑标题（分组标题 + 页面标题） */
export function resolveBreadcrumb(path: string): string[] {
  for (const item of MENU_ITEMS) {
    if (!item.group && item.path === path) {
      return [item.title]
    }
    if (item.children) {
      for (const child of item.children) {
        if (child.path === path) {
          return item.group ? [item.title, child.title] : [item.title, child.title]
        }
      }
    }
  }
  return []
}
