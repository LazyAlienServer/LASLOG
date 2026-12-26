import { decodeEnvelope, isRecord, requestJson } from './api'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'
import { isWorkId } from './works'
import type { WorkPage } from './works'

export type CreditType = 'AUTHOR' | 'CONTRIBUTOR'
interface CreditPerson { principalId: string, displayName: string | null, handle: string, projectMember: boolean }
export interface Credit { attributionId: string, workId: string, principalId: string, type: CreditType, revision: string }
export interface CreditRequest { requestId: string, workId: string, principalId: string, type: CreditType, state: string, expiresAt: string, authorEditDisclosed: boolean, authorEditFor: string | null }
export interface OwnCredit { workId: string, ownerType: 'PERSONAL' | 'PROJECT', type: CreditType, requestId: string | null, attributionId: string | null, deadline: string | null, acceptedAt: string | null }
const invalid = (): never => { throw new Error('Invalid attribution data') }
const version = (v: unknown): v is string => typeof v === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(v) && BigInt(v) <= 9223372036854775807n
const type = (v: unknown): v is CreditType => v === 'AUTHOR' || v === 'CONTRIBUTOR'
function workPath(work: string) {
  if (!isWorkId(work)) return invalid()
  return `/api/v1/works/${work}`
}
function list<T>(path: string, cursor: string | null, item: (v: unknown) => T) {
  return requestJson(`${path}${protectedPageQuery(cursor, 20)}`, decodeEnvelope((v): WorkPage<T> => {
    if (!isRecord(v) || !Array.isArray(v.items) || v.items.length > 20) return invalid()
    return { items: v.items.map(item), nextCursor: protectedCursor(v.nextCursor) }
  }))
}
function relation(v: unknown, work: string): Credit {
  if (!isRecord(v) || !isWorkId(v.attributionId) || v.workId !== work || !isWorkId(v.principalId) || !type(v.type) || !version(v.position) || !version(v.revision) || !pageInstant(v.acceptedAt)) return invalid()
  return { attributionId: v.attributionId, workId: work, principalId: v.principalId, type: v.type, revision: v.revision }
}
function invitation(v: unknown, work: string, detail: boolean): CreditRequest {
  if (!isRecord(v) || !isWorkId(v.requestId) || v.workId !== work || !isWorkId(v.principalId) || !type(v.type) || !pageInstant(v.createdAt) || !pageInstant(v.expiresAt) || !isWorkId(v.initiatorId)) return invalid()
  const state = detail ? v.state : v.effectiveState
  if (typeof state !== 'string' || !['PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED', 'EXPIRED'].includes(state)) return invalid()
  if (v.authorEditDisclosed !== undefined && (typeof v.authorEditDisclosed !== 'boolean' || v.authorEditDisclosed && v.type !== 'AUTHOR')) return invalid()
  if (v.authorEditFor != null && (!isWorkId(v.authorEditFor) || v.authorEditDisclosed !== true)) return invalid()
  return { requestId: v.requestId, workId: work, principalId: v.principalId, type: v.type, expiresAt: v.expiresAt, state, authorEditDisclosed: v.authorEditDisclosed === true, authorEditFor: v.authorEditFor ?? null }
}
export function fetchWorkCredits(work: string, cursor: string | null = null) {
  return list(`${workPath(work)}/attributions`, cursor, (v) => {
    if (!isRecord(v) || !isRecord(v.principal)) return invalid()
    const credit = relation(v.attribution, work)
    if (v.principal.principalId !== credit.principalId || (v.principal.kind !== 'CURRENT_USER' && v.principal.kind !== 'DELETED_USER') || (v.principal.displayName !== null && typeof v.principal.displayName !== 'string') || (v.principal.kind === 'DELETED_USER' && v.principal.displayName !== null)) return invalid()
    return { ...credit, name: v.principal.kind === 'DELETED_USER' ? '已删除用户' : v.principal.displayName ?? '未设置显示名' }
  })
}
export function fetchWorkCreditTargets(work: string, filter: { q: string, cursor: string | null } | { principalId: string }, signal: AbortSignal) {
  const query = new URLSearchParams(protectedPageQuery('cursor' in filter ? filter.cursor : null, 'principalId' in filter ? 1 : 20))
  if ('principalId' in filter) {
    if (!isWorkId(filter.principalId)) return invalid()
    query.set('principalId', filter.principalId)
  }
  else if (filter.q) query.set('q', filter.q)
  return requestJson(`${workPath(work)}/attribution-targets?${query}`, decodeEnvelope((v): WorkPage<CreditPerson> => {
    if (!isRecord(v) || !Array.isArray(v.items) || v.items.length > ('principalId' in filter ? 1 : 20)) return invalid()
    const items = v.items.map((row): CreditPerson => {
      if (!isRecord(row) || !isWorkId(row.principalId)
        || ('principalId' in filter && row.principalId !== filter.principalId)
        || (typeof row.displayName !== 'string' && row.displayName !== null)
        || typeof row.handle !== 'string' || !row.handle || typeof row.projectMember !== 'boolean') return invalid()
      return { principalId: row.principalId, displayName: row.displayName, handle: row.handle, projectMember: row.projectMember }
    })
    const nextCursor = protectedCursor(v.nextCursor)
    if ('principalId' in filter && nextCursor !== null) return invalid()
    return { items, nextCursor }
  }), {}, (input, options) => globalThis.fetch(input, { ...options, signal }))
}
export function fetchWorkCreditRequests(work: string, cursor: string | null = null, limit = 20) {
  return requestJson(`${workPath(work)}/attribution-requests${protectedPageQuery(cursor, limit)}`, decodeEnvelope((v) => {
    if (!isRecord(v) || !Array.isArray(v.items) || v.items.length > limit
      || typeof v.pendingCount !== 'number' || !Number.isSafeInteger(v.pendingCount) || v.pendingCount < v.items.length) return invalid()
    const items = v.items.map((row) => {
      const request = invitation(row, work, false)
      if (!isRecord(row) || !isRecord(row.principal) || row.principal.principalId !== request.principalId) return invalid()
      const { kind, displayName } = row.principal
      if (kind === 'DELETED_USER' && displayName === null) return { ...request, name: '已删除用户' }
      if (kind !== 'CURRENT_USER' || (typeof displayName !== 'string' && displayName !== null)) return invalid()
      return { ...request, name: displayName ?? '未设置显示名' }
    })
    return { items, nextCursor: protectedCursor(v.nextCursor), pendingCount: v.pendingCount }
  }))
}
export function fetchWorkCreditRequest(work: string, requestId: string) {
  if (!isWorkId(requestId)) return invalid()
  return requestJson(`${workPath(work)}/attribution-requests/${requestId}`, decodeEnvelope((v, response) => {
    const detail = invitation(v, work, true)
    if (!isRecord(v) || detail.requestId !== requestId || !version(v.revision) || response?.headers.get('ETag') !== `"v${v.revision}"`) return invalid()
    return { ...detail, revision: v.revision }
  }))
}
export function fetchWorkCredit(work: string, id: string) {
  if (!isWorkId(id)) return invalid()
  return requestJson(`${workPath(work)}/attributions/${id}`, decodeEnvelope((v, response) => {
    const detail = relation(v, work)
    if (detail.attributionId !== id || response?.headers.get('ETag') !== `"v${detail.revision}"`) return invalid()
    return detail
  }))
}
export function fetchOwnWorkCredits(inbox: boolean, cursor: string | null) {
  return list(inbox ? '/api/v1/me/work-attribution-requests' : '/api/v1/me/work-attributions', cursor, (v): OwnCredit => {
    if (!isRecord(v) || !isWorkId(v.workId) || !isRecord(v.owner) || !isWorkId(v.owner.id) || (v.owner.type !== 'PERSONAL' && v.owner.type !== 'PROJECT') || !type(v.type)) return invalid()
    if (inbox) {
      if (!isWorkId(v.requestId) || v.attributionId !== null || !pageInstant(v.deadline) || v.effectiveState !== 'PENDING') return invalid()
      return { workId: v.workId, ownerType: v.owner.type, type: v.type, requestId: v.requestId, attributionId: null, deadline: v.deadline, acceptedAt: null }
    }
    if (v.requestId !== null || !isWorkId(v.attributionId) || v.deadline !== null || !pageInstant(v.acceptedAt) || v.effectiveState !== 'CURRENT') return invalid()
    return { workId: v.workId, ownerType: v.owner.type, type: v.type, requestId: null, attributionId: v.attributionId, deadline: null, acceptedAt: v.acceptedAt }
  })
}
