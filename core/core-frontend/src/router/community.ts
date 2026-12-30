import type { Role } from '@/api/ce'

const entry = (name: string, title: string, component: string): AppCustomRouteRecordRaw => ({
  name,
  path: '/' + name,
  component,
  inLayout: true,
  hidden: false,
  meta: { title }
})

export const homeFor = (role: Role) => {
  if (role === 'VIEWER') return '/boards/index'
  if (role === 'DEVELOPER') return '/pages/index'
  if (role === 'ADMIN') return '/access/index'
  return '/workbranch/index'
}

export const communityMenus = (role: Role, original: AppCustomRouteRecordRaw[]) => {
  if (!role) return original
  const boards = entry('boards', '我的看板', 'ceBoards')
  if (role === 'VIEWER') return [boards]
  const pages = entry('pages', '页面管理', 'ceBoards')
  if (role === 'DEVELOPER') return [pages, boards]
  return [entry('access', '用户和授权', 'ceAccess'), boards, ...original]
}
