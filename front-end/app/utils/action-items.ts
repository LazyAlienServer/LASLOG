import { decodeEnvelope, isRecord, requestJson } from './api'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'

export const actionTypes = {
  PROJECT_INVITATION: { label: '项目邀请', action: '回应邀请', mode: 'invitation' },
  OWNER_PROPOSAL: { label: '负责人提案', action: '查看提案', mode: 'proposal' },
  WORK_CREDIT: { label: '作品署名邀请', action: '回应署名', mode: 'credit' },
  BUNDLE_CONSENT: { label: '附带权益规则变更', action: '核对规则', mode: 'consent' },
  ANNOUNCEMENT_ACK: { label: '公告确认', action: '查看公告', mode: 'announcement' },
  POLL_VOTE: { label: '待参与投票', action: '参与投票', mode: 'poll' },
} as const
export type ActionKind = keyof typeof actionTypes
export interface ActionItem {
  resourceId: string
  contextId: string | null
  title: string | null
  createdAt: string
  expiresAt: string | null
}
export interface ActionGroup {
  kind: ActionKind
  status: 'DATA' | 'EMPTY' | 'RESTRICTED' | 'UNAVAILABLE'
  items: ActionItem[]
  nextCursor: string | null
}
const uuid = (value: unknown): value is string => typeof value === 'string' && /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i.test(value)
const limit = 5
function invalid(): never { throw new Error('Invalid personal action group') }
function actionItem(kind: ActionKind, row: unknown): ActionItem {
  if (!isRecord(row) || !uuid(row.resourceId) || !pageInstant(row.createdAt)) return invalid()
  const title = row.title ?? null, contextId = row.contextId ?? null, expiresAt = row.expiresAt ?? null
  if (contextId !== null && !uuid(contextId)) return invalid()
  if ((kind === 'POLL_VOTE' || kind === 'BUNDLE_CONSENT') !== (contextId === null)) return invalid()
  if (title !== null && (typeof title !== 'string' || !['OWNER_PROPOSAL', 'ANNOUNCEMENT_ACK', 'POLL_VOTE'].includes(kind))) return invalid()
  if (expiresAt !== null && !pageInstant(expiresAt)) return invalid()
  if ((kind === 'PROJECT_INVITATION' || kind === 'WORK_CREDIT') && !expiresAt) return invalid()
  return { resourceId: row.resourceId, contextId, title, createdAt: row.createdAt, expiresAt }
}

export function actionLocation(kind: ActionKind, item: ActionItem) {
  switch (actionTypes[kind].mode) {
    case 'proposal': return { path: '/projects/' + item.contextId, query: { proposal: item.resourceId } }
    case 'announcement': return { path: '/announcements', query: { id: item.resourceId } }
    case 'poll': return { path: '/polls', query: { poll: item.resourceId } }
    default: return null
  }
}

export function decodeActionGroups(data: unknown, principal: string, continuation?: { kind: ActionKind, cursor: string }): ActionGroup[] {
  if (!isRecord(data) || !uuid(principal) || data.principalId !== principal || !Array.isArray(data.groups)) return invalid()
  const expected = new Set(continuation ? [continuation.kind] : Object.keys(actionTypes))
  if (data.groups.length !== expected.size) return invalid()
  return data.groups.map((group): ActionGroup => {
    if (!isRecord(group) || typeof group.kind !== 'string' || !expected.delete(group.kind)) return invalid()
    const kind = group.kind as ActionKind
    const status = group.status
    if (status !== 'DATA' && status !== 'EMPTY' && status !== 'RESTRICTED' && status !== 'UNAVAILABLE') return invalid()
    if (!Array.isArray(group.items) || group.items.length > limit) return invalid()
    const items = group.items.map(row => actionItem(kind, row))
    const nextCursor = protectedCursor(group.nextCursor ?? null)
    if ((status === 'DATA') !== (items.length > 0 || !!nextCursor) || (continuation && nextCursor === continuation.cursor)) return invalid()
    if (items.some((row, index) => index > 0 && items[index - 1]!.resourceId >= row.resourceId)) return invalid()
    return { kind, status, items, nextCursor }
  })
}

export function fetchActions(principal: string, continuation?: { kind: ActionKind, cursor: string }) {
  const query = protectedPageQuery(continuation?.cursor ?? null, limit) + (continuation ? '&kind=' + continuation.kind : '')
  return requestJson('/api/v1/me/action-items' + query, decodeEnvelope(data => decodeActionGroups(data, principal, continuation)))
}
