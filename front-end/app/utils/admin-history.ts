import { decodeEnvelope, isRecord, requestJson } from './api'
import { isPeopleHandle } from './known-principals'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'
import { visitorScopes } from './visitor-assignments'

export const invitationKinds: Record<string, string> = { MEMBER_INVITATION: '正式成员', BASIC_VISITOR: '基础访客', SCOPED_VISITOR: '附带授权的访客' }
export const invitationStates: Record<string, string> = { ACTIVE: '有效', EXPIRED: '到期', EXHAUSTED: '用尽', REVOKED: '已撤销' }
export const assignmentStates: Record<string, string> = { ACTIVE: '有效记录', EXPIRED: '到期', REVOKED: '已撤销' }
export const activationStates: Record<string, string> = { NONE: '无附带权益', PENDING: '待激活', APPLIED: '已发放（历史）', CLOSED: '已关闭', UNKNOWN: '现有记录不足以确认' }
export const activationReasons: Record<string, string> = {
  NOT_READY: '等待人员资料就绪', RETRY: '等待下次合资格处理', CONSENT_STALE: '等待本人重新同意规则', EVIDENCE_CONFLICT: '证据冲突，已隔离',
  APPLIED: '整组发放完成', REVOKED: '邀请撤销', SCOPE_REVOKED: '所属资源已撤销', RECIPIENT_TERMINAL: '接收者已终止',
  MEMBERSHIP_ENDED: '成员关系结束', DEADLINE: '超过激活期限', RESTORE_UNVERIFIED: '恢复后未核实',
}

export interface AdminInvitation {
  invitationId: string; kind: string; issuerPrincipalId: string | null; issuerHandle: string | null; targetPrincipalId: string | null
  maxRedemptions: number; redeemedCount: number; createdAt: string; expiresAt: string; state: string
  revokedAt: string | null; revokedByPrincipalId: string | null; hasAttachments: boolean; canRevoke: boolean
}
export interface AdminRedemption {
  recipientPrincipalId: string | null; recipientHandle: string | null; redeemedAt: string; relationship: 'MEMBER' | 'VISITOR'
  activationState: string; activationReason: string | null; activateBefore: string | null; completedAt: string | null
}
export interface AdminAssignment {
  assignmentId: string; principalId: string; handle: string | null; capability: string; scopeType: string; scopeId: string
  state: string; expiresAt: string | null; createdAt: string; endedAt: string | null; invitationId: string | null; otherActiveSources: number
}
export interface HistoryPage<T> { items: T[]; nextCursor: string | null }
export const adminReference = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(value)
const nullableReference = (value: unknown): value is string | null => value === null || adminReference(value)
const nullableTime = (value: unknown): value is string | null => value === null || pageInstant(value)
const nullableHandle = (value: unknown): value is string | null => value === null || isPeopleHandle(value)
const count = (value: unknown): value is number => typeof value === 'number' && Number.isSafeInteger(value) && value >= 0

function invitation(value: unknown): AdminInvitation {
  if (!isRecord(value) || !adminReference(value.invitationId) || typeof value.kind !== 'string' || !Object.hasOwn(invitationKinds, value.kind)
    || !nullableReference(value.issuerPrincipalId) || !nullableHandle(value.issuerHandle) || !nullableReference(value.targetPrincipalId)
    || !count(value.maxRedemptions) || value.maxRedemptions < 1 || value.maxRedemptions > 1000
    || !count(value.redeemedCount) || value.redeemedCount > value.maxRedemptions || !pageInstant(value.createdAt) || !pageInstant(value.expiresAt)
    || typeof value.state !== 'string' || !Object.hasOwn(invitationStates, value.state) || !nullableTime(value.revokedAt)
    || !nullableReference(value.revokedByPrincipalId) || typeof value.hasAttachments !== 'boolean' || typeof value.canRevoke !== 'boolean') throw new Error('Invalid invitation history')
  const { invitationId, kind, issuerPrincipalId, issuerHandle, targetPrincipalId, maxRedemptions, redeemedCount, createdAt, expiresAt, state, revokedAt, revokedByPrincipalId, hasAttachments, canRevoke } = value
  return { invitationId, kind, issuerPrincipalId, issuerHandle, targetPrincipalId, maxRedemptions, redeemedCount, createdAt, expiresAt, state, revokedAt, revokedByPrincipalId, hasAttachments, canRevoke }
}

function redemption(value: unknown): AdminRedemption {
  if (!isRecord(value) || !nullableReference(value.recipientPrincipalId) || !nullableHandle(value.recipientHandle) || !pageInstant(value.redeemedAt)
    || (value.relationship !== 'MEMBER' && value.relationship !== 'VISITOR') || typeof value.activationState !== 'string' || !Object.hasOwn(activationStates, value.activationState)
    || (value.activationReason !== null && (typeof value.activationReason !== 'string' || !Object.hasOwn(activationReasons, value.activationReason)))
    || !nullableTime(value.activateBefore) || !nullableTime(value.completedAt)) throw new Error('Invalid redemption history')
  const { recipientPrincipalId, recipientHandle, redeemedAt, relationship, activationState, activationReason, activateBefore, completedAt } = value
  return { recipientPrincipalId, recipientHandle, redeemedAt, relationship, activationState, activationReason, activateBefore, completedAt }
}

function assignment(value: unknown): AdminAssignment {
  if (!isRecord(value) || !adminReference(value.assignmentId) || !adminReference(value.principalId) || !nullableHandle(value.handle)
    || typeof value.capability !== 'string' || typeof value.scopeType !== 'string' || visitorScopes[value.capability] !== value.scopeType || !adminReference(value.scopeId)
    || typeof value.state !== 'string' || !Object.hasOwn(assignmentStates, value.state) || !nullableTime(value.expiresAt) || !pageInstant(value.createdAt)
    || !nullableTime(value.endedAt) || !nullableReference(value.invitationId) || !count(value.otherActiveSources)) throw new Error('Invalid assignment history')
  const { assignmentId, principalId, handle, capability, scopeType, scopeId, state, expiresAt, createdAt, endedAt, invitationId, otherActiveSources } = value
  return { assignmentId, principalId, handle, capability, scopeType, scopeId, state, expiresAt, createdAt, endedAt, invitationId, otherActiveSources }
}

function page<T>(value: unknown, item: (row: unknown) => T): HistoryPage<T> {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20) throw new Error('Invalid history page')
  return { items: value.items.map(item), nextCursor: protectedCursor(value.nextCursor) }
}

function query(filters: Record<string, string>, cursor: string | null) {
  const parameters = new URLSearchParams(protectedPageQuery(cursor, 20))
  for (const [key, value] of Object.entries(filters)) if (value.trim()) parameters.set(key, value.trim())
  return `?${parameters}`
}

export function fetchAdminInvitations(filters: { kind: string; issuerPrincipalId: string; state: string; createdFrom: string; createdBefore: string }, cursor: string | null) {
  if (filters.issuerPrincipalId && !adminReference(filters.issuerPrincipalId)) throw new Error('Invalid issuer')
  if ([filters.createdFrom, filters.createdBefore].some(value => value && !pageInstant(value))) throw new Error('Invalid creation window')
  return requestJson(`/api/v1/admin/invitations${query(filters, cursor)}`, decodeEnvelope(value => page(value, invitation)))
}

export function fetchAdminRedemptions(id: string, cursor: string | null) {
  if (!adminReference(id)) throw new Error('Invalid invitation reference')
  return requestJson(`/api/v1/admin/invitations/${id}/redemptions${protectedPageQuery(cursor, 20)}`, decodeEnvelope(value => {
    if (!isRecord(value)) throw new Error('Invalid redemption page')
    const checked = invitation(value.invitation)
    if (checked.invitationId !== id.toLowerCase()) throw new Error('Unexpected invitation')
    return { invitation: checked, ...page(value, redemption) }
  }))
}

export function fetchAdminAssignments(filters: { principalId: string; capability: string; scopeType: string; scopeId: string; state: string; term: string; expiresBefore: string }, cursor: string | null) {
  if ([filters.principalId, filters.scopeId].some(value => value && !adminReference(value)) || (filters.expiresBefore && !pageInstant(filters.expiresBefore))) throw new Error('Invalid assignment filters')
  return requestJson(`/api/v1/admin/visitor-assignments${query(filters, cursor)}`, decodeEnvelope(value => page(value, assignment)))
}
