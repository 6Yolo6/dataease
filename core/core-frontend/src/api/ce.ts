import request from '@/config/axios'
import { ensureDekey, rsaEncryp } from '@/utils/encryption'

export const roleNames = { ADMIN: '管理员', DEVELOPER: '开发者', VIEWER: '访问者' }
export const actionNames = {
  VIEW: '查看',
  EDIT: '编辑',
  PUBLISH: '发布',
  DELETE: '删除',
  EXPORT: '导出'
}
export const resourceNames = { dataV: '数据大屏', dashboard: '仪表板', dataset: '数据集' }
export type Role = keyof typeof roleNames
export type Action = keyof typeof actionNames
export interface Resource {
  id: string
  name: string
  type: keyof typeof resourceNames
  status: number
  actions: Action[]
}
export interface Account {
  id?: string
  account: string
  name: string
  role: Role
  enabled: boolean
}
export interface Grant {
  subjectType: 'USER' | 'ROLE'
  subjectId: string
  resourceType: 'PAGE' | 'DATASET'
  resourceId: string
  actions: Action[]
}
export interface Audit {
  id: string
  operator: string
  action: string
  detail: string
  time: number
}

const list = async <T>(path: string): Promise<T[]> =>
  (await request.get({ url: '/ce/' + path })).data
export const getResources = (publishedOnly = false) =>
  list<Resource>(publishedOnly ? 'boards' : 'resources')
export const getAccounts = () => list<Account>('users')
export const getGrants = () => list<Grant>('grants')
export const getAudit = () => list<Audit>('audit')
export const saveGrant = (data: Grant) => request.post({ url: '/ce/grants', data })
export const saveAccount = async (user: Account, password: string) => {
  const data = { ...user, pwd: undefined as string | undefined }
  if (password) {
    await ensureDekey()
    data.pwd = rsaEncryp(password)
  }
  return request.post({ url: '/ce/users', data })
}
