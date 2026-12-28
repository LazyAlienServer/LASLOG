import { decodeEnvelope, isRecord, requestJson } from './api'
import { pollUuid } from './polls'
import { pageInstant } from './protected-page'
import { numberedPage } from './numbered-page'

export const bulletinScopeLabels = { PLATFORM: '平台', SERVER: '服务器', PROJECT: '项目' } as const
export const bulletinStates = { DRAFT: '草稿', PUBLISHED: '已发布', ARCHIVED: '已归档', WITHDRAWN: '已撤回', OPEN: '进行中', CLOSED: '已结束', CANCELLED: '已取消' } as const
export type BulletinDomain = 'announcements' | 'polls'
export type BulletinKind = keyof typeof bulletinScopeLabels
export type BulletinScope = { kind: BulletinKind, id: string | null }
export const bulletinSorts = { NEWEST: '最新更新', OLDEST: '最早更新', TITLE_ASC: '标题升序', TITLE_DESC: '标题降序' } as const
export const bulletinPriorities = { NORMAL: '普通', IMPORTANT: '重要', URGENT: '紧急' } as const
const announcementStates = ['DRAFT', 'PUBLISHED', 'ARCHIVED', 'WITHDRAWN'] as const
const pollStates = ['DRAFT', 'OPEN', 'CLOSED', 'CANCELLED'] as const
export type BulletinSort = keyof typeof bulletinSorts
export type BulletinState = keyof typeof bulletinStates
export type BulletinPriority = keyof typeof bulletinPriorities
export function bulletinStateOptions(domain: BulletinDomain): readonly BulletinState[] {
  return domain === 'announcements' ? announcementStates : pollStates
}
export type Confirmation = { revisionId: string, eligible: number, confirmed: number, pending: number }
export type BulletinItem = {
  id: string, scopeKind: BulletinKind, scopeId: string | null, scopeName: string | null,
  title: string | null, state: keyof typeof bulletinStates, updatedAt: string,
  archived: boolean, pinPosition: number | null, priority: 'NORMAL' | 'IMPORTANT' | 'URGENT' | null,
  confirmation: Confirmation | null,
}
export type BulletinPage = { items: BulletinItem[], total: number }

export function fixedBulletinScope(serverId?: string, projectId?: string): BulletinScope | null | undefined {
  if (serverId === undefined && projectId === undefined) return undefined
  if (serverId !== undefined && projectId !== undefined) return null
  const id = serverId ?? projectId!
  return pollUuid.test(id) ? { kind: serverId !== undefined ? 'SERVER' : 'PROJECT', id: id.toLowerCase() } : null
}
function invalid(): never { throw new Error('Invalid bulletin response') }
const uuid = (value: unknown): value is string => typeof value === 'string' && pollUuid.test(value)
const count = (value: unknown): value is number => typeof value === 'number' && Number.isSafeInteger(value) && value >= 0
function confirmation(value: unknown): Confirmation {
  if (!isRecord(value) || !uuid(value.revisionId) || !count(value.eligible) || !count(value.confirmed) || !count(value.pending)
    || value.eligible - value.confirmed !== value.pending) invalid()
  return { revisionId: value.revisionId, eligible: value.eligible, confirmed: value.confirmed, pending: value.pending }
}
function scopeParams(kind: BulletinKind | '', id: string) {
  const params = new URLSearchParams()
  if (kind) params.set('scopeKind', kind)
  if (id) {
    if (!kind || kind === 'PLATFORM' || !uuid(id)) invalid()
    params.set('scopeId', id.toLowerCase())
  }
  return params
}
export type BulletinFilters = {
  kind: BulletinKind | '', id: string, q: string, sort: BulletinSort, archived: boolean,
  state: BulletinState | '', priority: BulletinPriority | '',
}
export function fetchBulletins(domain: BulletinDomain, manage: boolean, filter: BulletinFilters, page: number, limit = 20, signal?: AbortSignal) {
  const q = scopeParams(filter.kind, filter.id)
  q.set('page', String(page))
  q.set('limit', String(limit))
  q.set('sort', filter.sort)
  if (filter.q.trim()) q.set('q', filter.q.trim())
  if (filter.archived) q.set('archived', 'true')
  if (filter.state) q.set('state', filter.state)
  if (domain === 'announcements' && filter.priority) q.set('priority', filter.priority)
  return requestJson(`/api/v1/${domain}/${manage ? 'manageable' : 'browse'}?${q}`, decodeEnvelope((data): BulletinPage => {
    const states = bulletinStateOptions(domain)
    const result = numberedPage(data, page, limit, (row): BulletinItem => {
      if (!isRecord(row) || !uuid(row.id) || typeof row.scopeKind !== 'string' || !Object.hasOwn(bulletinScopeLabels, row.scopeKind)
        || (row.scopeKind === 'PLATFORM' ? row.scopeId !== null || row.scopeName !== null : !uuid(row.scopeId) || !(row.scopeName === null || typeof row.scopeName === 'string'))
        || (filter.kind && row.scopeKind !== filter.kind) || (filter.id && row.scopeId !== filter.id.toLowerCase())
        || typeof row.state !== 'string' || !states.includes(row.state as BulletinState)
        || (filter.state && row.state !== filter.state) || !pageInstant(row.updatedAt)
        || (!manage && row.state === 'DRAFT') || (row.state === 'WITHDRAWN' ? row.title !== null : typeof row.title !== 'string' || !row.title.trim())) invalid()
      const { id, title, updatedAt } = row
      const scopeKind = row.scopeKind as BulletinKind, state = row.state as BulletinItem['state']
      const scopeId = row.scopeId as string | null, scopeName = row.scopeName as string | null
      if (domain === 'announcements') {
        const priority = row.priority
        if (state === 'WITHDRAWN' ? priority !== null : priority !== 'NORMAL' && priority !== 'IMPORTANT' && priority !== 'URGENT') invalid()
        if (row.pinPosition !== null && (state !== 'PUBLISHED' || row.pinPosition !== 1 && row.pinPosition !== 2 && row.pinPosition !== 3)) invalid()
        if (row.confirmation !== null && (!manage || state !== 'PUBLISHED' || priority === 'NORMAL')) invalid()
        if (filter.priority && priority !== filter.priority) invalid()
        if (!filter.archived && filter.state !== 'ARCHIVED' && state === 'ARCHIVED') invalid()
        return { id, scopeKind, scopeId, scopeName, title: title as string | null, updatedAt, state, archived: state === 'ARCHIVED',
          pinPosition: row.pinPosition, priority: priority as BulletinItem['priority'], confirmation: row.confirmation === null ? null : confirmation(row.confirmation) }
      }
      if (typeof row.archived !== 'boolean' || !filter.archived && row.archived) invalid()
      return { id, scopeKind, scopeId, scopeName, title: title as string, updatedAt, state, archived: row.archived, pinPosition: null, priority: null, confirmation: null }
    })
    if (new Set(result.items.map(row => row.id)).size !== result.items.length) invalid()
    return result
  }), { signal })
}
export function bulletinCreationScope(domain: BulletinDomain, scope: BulletinScope) {
  const q = scopeParams(scope.kind, scope.id ?? '')
  return requestJson(`/api/v1/${domain}/creation-scope?${q}`, decodeEnvelope(data => {
    if (!isRecord(data) || data.canManage !== true) invalid()
    return true
  }))
}
export function readAnnouncementConfirmation(id: string, revision: string) {
  if (!uuid(id) || !uuid(revision)) invalid()
  return requestJson(`/api/v1/announcements/${id}/acknowledgements/summary`, decodeEnvelope(data => {
    const item = confirmation(data)
    if (item.revisionId !== revision) invalid()
    return item
  }))
}
