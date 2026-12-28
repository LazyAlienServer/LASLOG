import { adminReference, fetchAdminAssignments } from './admin-history'
import type { HistoryPage } from './admin-history'
import { decodeEnvelope, isRecord, requestJson } from './api'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'

export const memberTabs = {
  basic: '基本信息', games: '游戏账号', servers: '服务器资格', penalties: '处罚记录',
  projects: '项目与作品', permissions: '权限与授权', governance: '治理记录',
} as const
export type MemberTab = keyof typeof memberTabs
export function memberTab(value: unknown): MemberTab {
  return typeof value === 'string' && Object.hasOwn(memberTabs, value) ? value as MemberTab : 'basic'
}

const limit = 10
function invalid(): never { throw new Error('Invalid managed person section') }
function reference(value: string) { return adminReference(value) ? value.toLowerCase() : invalid() }
function label(value: unknown) { return typeof value === 'string' && value.length > 0 && value.length <= 256 ? value : invalid() }
function bool(value: unknown) { return typeof value === 'boolean' ? value : invalid() }
function instant(value: unknown) { return pageInstant(value) ? value : invalid() }
function optionalInstant(value: unknown) { return value === null ? null : instant(value) }
const mode = (value: unknown) => value === 'PREMIUM' || value === 'OFFLINE' ? value : invalid()

function section<T>(url: string, decoder: (row: Record<string, unknown>) => T, ceiling = limit): Promise<HistoryPage<T>> {
  return requestJson(url, decodeEnvelope((value) => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > ceiling) invalid()
    return { items: value.items.map(row => isRecord(row) ? decoder(row) : invalid()), nextCursor: protectedCursor(value.nextCursor) }
  }))
}

function ownSection<T>(id: string, name: 'games' | 'connections' | 'projects' | 'works', cursor: string | null, decoder: (row: Record<string, unknown>) => T) {
  return section(`/api/v1/admin/people/${reference(id)}/${name}${protectedPageQuery(cursor, limit)}`, decoder)
}

export function fetchMemberGames(id: string, cursor: string | null) {
  return ownSection(id, 'games', cursor, row => {
    if (row.gameName !== null && (typeof row.gameName !== 'string' || !/^[A-Za-z0-9_]{1,16}$/.test(row.gameName))) invalid()
    if (row.playtimeSeconds !== null && (typeof row.playtimeSeconds !== 'number' || !Number.isSafeInteger(row.playtimeSeconds) || row.playtimeSeconds < 0)) invalid()
    return { mode: mode(row.mode), gameName: row.gameName, defaultDisplay: bool(row.defaultDisplay),
      linkedAt: instant(row.linkedAt), lastObservedAt: optionalInstant(row.lastObservedAt), playtimeSeconds: row.playtimeSeconds }
  })
}

export function fetchMemberConnections(id: string, cursor: string | null) {
  return ownSection(id, 'connections', cursor, row => ({ mode: mode(row.mode), confirmedAt: instant(row.confirmedAt), endedAt: optionalInstant(row.endedAt) }))
}

export function fetchMemberProjects(id: string, cursor: string | null) {
  return ownSection(id, 'projects', cursor, row => {
    if (!adminReference(row.projectId) || (row.lifecycle !== 'ACTIVE' && row.lifecycle !== 'ARCHIVED')) invalid()
    return { projectId: row.projectId, name: label(row.name), owner: bool(row.owner), participant: bool(row.participant), lifecycle: row.lifecycle }
  })
}

export function fetchMemberWorks(id: string, cursor: string | null) {
  return ownSection(id, 'works', cursor, row => {
    if (!adminReference(row.workId)) invalid()
    return { workId: row.workId, title: label(row.title), publishedBy: bool(row.publishedBy), author: bool(row.author), contributor: bool(row.contributor) }
  })
}

export async function fetchMemberGrants(id: string, cursor: string | null) {
  const principalId = reference(id)
  const page = await fetchAdminAssignments({ principalId, capability: '', scopeType: '', scopeId: '', state: '', term: '', expiresBefore: '' }, cursor)
  if (page.items.some(item => item.principalId !== principalId)) invalid()
  return page
}

const states = {
  applications: { SUBMITTED: '待审核', APPROVED: '已批准', REJECTED: '已拒绝', WITHDRAWN: '已撤回', CLOSED: '已关闭' },
  bans: { ACTIVE: '生效中', EXPIRED: '已到期', LIFTED: '已解除', APPEAL_ACCEPTED: '申诉已接受' },
  appeals: { SUBMITTED: '待审核', ACCEPTED: '已接受', REJECTED: '已驳回', WITHDRAWN: '已撤回', MOOT: '不再待决' },
} as const

function serverSection<T>(id: string, view: 'entitlements' | 'administrators' | keyof typeof states, decoder: (row: Record<string, unknown>) => T) {
  const principalId = reference(id)
  return section(`/api/v1/manage/servers/${view}?principalId=${principalId}&limit=5`, row => {
    if (row.principalId !== principalId || !adminReference(row.serverId)) invalid()
    return { ...decoder(row), serverId: row.serverId, serverName: label(row.serverName) }
  }, 5)
}

export function fetchMemberServerAppointments(id: string) {
  return serverSection(id, 'administrators', row => {
    if (row.state !== 'ACTIVE') invalid()
    return { expiresAt: optionalInstant(row.expiresAt) }
  })
}

export function fetchMemberEntitlements(id: string) {
  return serverSection(id, 'entitlements', row => ({ effectiveUntil: optionalInstant(row.effectiveUntil) }))
}

export function fetchMemberServerRecords(id: string, view: keyof typeof states) {
  const labels: Record<string, string> = states[view]
  return serverSection(id, view, row => {
    if (!adminReference(row.id) || typeof row.state !== 'string' || !Object.hasOwn(labels, row.state)) invalid()
    return { id: row.id, state: labels[row.state], at: instant(row.at), expiresAt: optionalInstant(row.expiresAt),
      renewal: view === 'applications' && row.kind === 'RENEWAL' }
  })
}

interface MemberAuditEntry { id: string; action: string; occurredAt: string; outcome: 'SUCCEEDED' | 'DENIED' | 'UNAVAILABLE' }
export function fetchMemberAudit(id: string, cursor: string | null, fromAt: string, untilAt: string) {
  const targetId = reference(id)
  const window = protectedPageQuery(cursor, limit)
  return section<MemberAuditEntry>(`/api/v1/admin/audit/events${window}&targetKind=MEMBER&targetId=${targetId}&fromAt=${encodeURIComponent(instant(fromAt))}&untilAt=${encodeURIComponent(instant(untilAt))}`, row => {
    if (!adminReference(row.id) || !isRecord(row.target) || row.target.kind !== 'MEMBER' || row.target.id !== targetId
      || (row.outcome !== 'SUCCEEDED' && row.outcome !== 'DENIED' && row.outcome !== 'UNAVAILABLE')) invalid()
    return { id: row.id, action: label(row.action), occurredAt: instant(row.occurredAt), outcome: row.outcome }
  })
}
