import { decodeEnvelope, isRecord, requestJson } from './api'
import { pageInstant, protectedCursor } from './protected-page'
import { decodeKnownPrincipal } from './known-principals'
import type { KnownPrincipal } from './known-principals'

export type QueueView = 'summary' | 'applications' | 'appeals' | 'bans' | 'entitlements' | 'administrators'
export const serverQueueId = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(value)
export const queueStates = {
  summary: { ACTIVE: '正常', ARCHIVED: '已归档' },
  applications: { SUBMITTED: '待审核', APPROVED: '已批准', REJECTED: '已拒绝', WITHDRAWN: '已撤回', CLOSED: '已关闭' },
  appeals: { SUBMITTED: '待审核', ACCEPTED: '已接受', REJECTED: '已驳回', WITHDRAWN: '已撤回', MOOT: '不再待决' },
  bans: { ACTIVE: '生效中', EXPIRED: '已到期', LIFTED: '已解除', APPEAL_ACCEPTED: '申诉已接受' },
  entitlements: {},
  administrators: { ACTIVE: '当前任命' },
} as const
export interface ServerQueueFilters { serverId: string, principalId: string, q: string, state: string, kind: string, from: string, to: string }
export interface QueueSummary { serverId: string, name: string, state: 'ACTIVE' | 'ARCHIVED', intake: 'OPEN' | 'PAUSED', pendingApplications: number, pendingAppeals: number, administrators: number }
interface Subject { serverId: string, serverName: string, principalId: string, person: KnownPrincipal }
export interface QueueRecord extends Subject { id: string, state: string, kind: 'INITIAL' | 'RENEWAL' | null, at: string, expiresAt: string | null, relatedId: string | null, self: boolean }
export interface LedgerEntry extends Subject { sourceCount: number, effectiveUntil: string | null }
export type QueueItem = QueueSummary | QueueRecord | LedgerEntry
export interface QueuePage { items: QueueItem[], nextCursor: string | null }
const natural = (v: unknown): v is number => typeof v === 'number' && Number.isSafeInteger(v) && v >= 0
function invalid(): never { throw new Error('Invalid management queue data') }
function decodeSubject(row: Record<string, unknown>, serverId: string): Subject {
  if (typeof row.serverName !== 'string' || !serverQueueId(row.principalId)) invalid()
  const person = decodeKnownPrincipal(row.person)
  if (person.principalId !== row.principalId || (person.kind !== 'MEMBER' && person.kind !== 'VISITOR')) invalid()
  return { serverId, serverName: row.serverName, principalId: row.principalId, person }
}
function optionalInstant(value: unknown) {
  if (value !== null && !pageInstant(value)) invalid()
  return value
}
function decodeQueueItem(value: unknown, view: QueueView, filters: ServerQueueFilters): QueueItem {
  if (!isRecord(value) || !serverQueueId(value.serverId) || (filters.serverId && value.serverId !== filters.serverId.toLowerCase())) invalid()
  if (view === 'summary') {
    const { serverId, name, state, intake, pendingApplications, pendingAppeals, administrators } = value
    if (typeof name !== 'string' || (state !== 'ACTIVE' && state !== 'ARCHIVED') || (intake !== 'OPEN' && intake !== 'PAUSED')
      || (state === 'ARCHIVED' && intake === 'OPEN') || !natural(pendingApplications) || !natural(pendingAppeals) || !natural(administrators)) invalid()
    return { serverId, name, state, intake, pendingApplications, pendingAppeals, administrators }
  }
  const subject = decodeSubject(value, value.serverId)
  if (filters.principalId && subject.principalId !== filters.principalId.toLowerCase()) invalid()
  if (view === 'entitlements') {
    if (!natural(value.sourceCount) || value.sourceCount < 1 || value.sourceCount > 100) invalid()
    return { ...subject, sourceCount: value.sourceCount, effectiveUntil: optionalInstant(value.effectiveUntil) }
  }
  if (!serverQueueId(value.id) || typeof value.state !== 'string' || !Object.hasOwn(queueStates[view], value.state)
    || (view === 'applications' ? value.kind !== 'INITIAL' && value.kind !== 'RENEWAL' : value.kind !== null)
    || (view === 'appeals' || value.kind === 'RENEWAL' ? !serverQueueId(value.relatedId) : value.relatedId !== null)
    || typeof value.self !== 'boolean' || !pageInstant(value.at)) invalid()
  return { ...subject, id: value.id, state: value.state, kind: value.kind as QueueRecord['kind'], at: value.at,
    expiresAt: optionalInstant(value.expiresAt), relatedId: value.relatedId as string | null, self: value.self }
}
export function fetchServerQueue(view: QueueView, filters: ServerQueueFilters, cursor: string | null = null) {
  const query = new URLSearchParams()
  for (const key of ['serverId', 'principalId', 'q', 'state', 'kind', 'from', 'to'] as const) {
    const value = filters[key].trim()
    if (value) query.set(view === 'summary' && key === 'kind' ? 'intake' : key, value)
  }
  if (cursor) query.set('cursor', cursor)
  const path = `/api/v1/manage/servers${view === 'summary' ? '' : `/${view}`}${query.size ? `?${query}` : ''}`
  return requestJson(path, decodeEnvelope((value): QueuePage => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20) invalid()
    return { items: value.items.map(row => decodeQueueItem(row, view, filters)), nextCursor: protectedCursor(value.nextCursor) }
  }))
}
