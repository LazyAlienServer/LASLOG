import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { visitorScopes } from './visitor-assignments'
import { decodeMemberServers, validateMemberGrants } from './member-invitation-servers'
import type { MemberServerOffer, MemberServerGrant, MemberServerConsent } from './member-invitation-servers'
import { normalizeServerText } from './servers'
import { qqPattern } from './profile'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export interface EntryState {
  relationship: 'UNENTERED' | 'VISITOR' | 'MEMBER'
  principalId: string | null
  administrator: boolean
  revision: string | null
}
export interface InvitationView {
  invitationId: string
  kind: 'MEMBER_INVITATION' | 'BASIC_VISITOR' | 'SCOPED_VISITOR'
  state: 'ACTIVE' | 'EXPIRED' | 'EXHAUSTED' | 'REVOKED'
  expiresAt: string
  remaining: number
  alreadyRedeemed: boolean
  alreadyMember: boolean
  grants: InvitationGrantView[]
  memberServers: MemberServerOffer[]
}
type InspectedInvitation = InvitationView & { qqRequired: boolean }
export interface InvitationGrantView { capability: string, scopeType: string, scopeId: string, expiresAt: string | null }
export interface InvitationGrantInput { capability: string, scopeId: string, expiresAt: string | null }
export interface InvitationIssue { invitationId: string, expiresAt: string, token: string | null, repeated: boolean }
const instant = (value: unknown): value is string => typeof value === 'string'
  && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export function decodeEntry(value: unknown): EntryState {
  if (!isRecord(value) || !['UNENTERED', 'VISITOR', 'MEMBER'].includes(String(value.relationship)) || typeof value.administrator !== 'boolean') throw new Error('Invalid entry state')
  if (value.relationship === 'UNENTERED') {
    if (value.principalId !== null || value.revision !== null || value.administrator) throw new Error('Unentered authority')
    return { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null }
  }
  if (typeof value.principalId !== 'string' || !uuid.test(value.principalId) || typeof value.revision !== 'string'
    || !/^\d{1,19}$/.test(value.revision) || (value.administrator && value.relationship !== 'MEMBER')) throw new Error('Invalid entry identity')
  return { relationship: value.relationship as 'VISITOR' | 'MEMBER', principalId: value.principalId, administrator: value.administrator, revision: value.revision }
}
export function decodeInvitation(value: unknown): InvitationView {
  if (!isRecord(value) || typeof value.invitationId !== 'string' || !uuid.test(value.invitationId)
    || !['MEMBER_INVITATION', 'BASIC_VISITOR', 'SCOPED_VISITOR'].includes(String(value.kind)) || !['ACTIVE', 'EXPIRED', 'EXHAUSTED', 'REVOKED'].includes(String(value.state))
    || !instant(value.expiresAt) || typeof value.remaining !== 'number' || !Number.isInteger(value.remaining) || value.remaining < 0 || value.remaining > 1000
    || typeof value.alreadyRedeemed !== 'boolean' || typeof value.alreadyMember !== 'boolean') throw new Error('Invalid invitation')
  const raw = value.grants === undefined ? [] : value.grants
  if (!Array.isArray(raw) || raw.length > 10 || (value.kind === 'SCOPED_VISITOR' ? raw.length === 0 : raw.length !== 0)) throw new Error('Invalid invitation grant configuration')
  const grants = raw.map((row) => {
    if (!isRecord(row) || typeof row.capability !== 'string' || !Object.hasOwn(visitorScopes, row.capability) || visitorScopes[row.capability] !== row.scopeType
      || typeof row.scopeId !== 'string' || !uuid.test(row.scopeId) || (row.expiresAt !== null && !instant(row.expiresAt))) throw new Error('Invalid invitation grant snapshot')
    return { capability: row.capability, scopeType: row.scopeType as string, scopeId: row.scopeId, expiresAt: row.expiresAt }
  })
  if (new Set(grants.map(g => `${g.capability}:${g.scopeId}`)).size !== grants.length) throw new Error('Duplicate invitation grant')
  const memberServers = decodeMemberServers(value.memberServers === undefined ? [] : value.memberServers); if (value.kind !== 'MEMBER_INVITATION' && memberServers.length) throw new Error('Member grant on visitor invitation')
  return { invitationId: value.invitationId, kind: value.kind as InvitationView['kind'], state: value.state as InvitationView['state'], expiresAt: value.expiresAt, remaining: value.remaining, alreadyRedeemed: value.alreadyRedeemed, alreadyMember: value.alreadyMember, grants, memberServers }
}
export function decodeIssued(value: unknown): InvitationIssue {
  if (!isRecord(value) || typeof value.invitationId !== 'string' || !uuid.test(value.invitationId) || !instant(value.expiresAt)
    || typeof value.repeated !== 'boolean' || (value.repeated ? value.token !== null : typeof value.token !== 'string'
      || value.token.substring(0, 37) !== `${value.invitationId}.` || !/^[A-Za-z0-9_-]{43}$/.test(value.token.substring(37)))) throw new Error('Invalid issuance')
  return value as unknown as InvitationIssue
}
export function fetchEntry() { return requestJson('/api/v1/entry-state', decodeEnvelope(decodeEntry)) }
export async function inspectInvitation(token: string) {
  return requestJson('/api/v1/invitations/inspect', decodeEnvelope((value): InspectedInvitation => {
    const invitation = decodeInvitation(value)
    if (!isRecord(value) || typeof value.qqRequired !== 'boolean'
      || (value.qqRequired && (invitation.kind !== 'MEMBER_INVITATION' || invitation.alreadyMember || invitation.alreadyRedeemed))) throw new Error('Invalid contact requirement')
    return { ...invitation, qqRequired: value.qqRequired }
  }), { method: 'POST', body: { token }, csrf: await fetchProof() })
}
export async function redeemInvitation(token: string, serverConsents: MemberServerConsent[] = [], qq?: string) {
  if (qq !== undefined && !qqPattern.test(qq)) throw new Error('Invalid QQ format')
  return requestJson('/api/v1/invitations/redeem', decodeEnvelope((value) => {
    if (!isRecord(value) || !['VISITOR', 'MEMBER'].includes(String(value.relationship)) || typeof value.repeated !== 'boolean'
      || typeof value.invitationId !== 'string' || !uuid.test(value.invitationId) || (value.redeemedAt !== null && !instant(value.redeemedAt))) throw new Error('Invalid redemption')
    const ids = value.entitlementIds === undefined ? [] : value.entitlementIds; if (!Array.isArray(ids) || ids.length > 10 || ids.some(id => typeof id !== 'string' || !uuid.test(id)) || new Set(ids).size !== ids.length) throw new Error('Invalid invitation source references')
    return { relationship: value.relationship, repeated: value.repeated, entitlementIds: ids as string[] }
  }), { method: 'POST', body: { token, confirmed: true, ...(serverConsents.length ? { serverConsents } : {}), ...(qq !== undefined ? { qq } : {}) }, csrf: await fetchProof() })
}
export async function issueInvitation(kind: 'MEMBER_INVITATION' | 'BASIC_VISITOR', maximum: number, days: number, key: string) {
  return requestJson('/api/v1/admin/invitations', decodeEnvelope(decodeIssued), {
    method: 'POST', body: { kind, maxRedemptions: maximum, lifetimeDays: days }, csrf: await fetchProof(), headers: { 'Idempotency-Key': key },
  })
}
export async function issueScopedInvitation(maximum: number, days: number, grants: InvitationGrantInput[], key: string) {
  if (grants.length < 1 || grants.length > 10 || grants.some(g => !Object.hasOwn(visitorScopes, g.capability) || !uuid.test(g.scopeId) || (g.expiresAt !== null && !instant(g.expiresAt)))) throw new Error('Invalid scoped invitation')
  return requestJson('/api/v1/admin/invitations', decodeEnvelope(decodeIssued), { method: 'POST', body: { kind: 'SCOPED_VISITOR', maxRedemptions: maximum, lifetimeDays: days, grants, confirmed: true }, csrf: await fetchProof(), headers: { 'Idempotency-Key': key } })
}
export async function issueMemberServerInvitation(days: number, grants: MemberServerGrant[], reason: string, target: string, key: string) {
  validateMemberGrants(grants); if (!Number.isInteger(days) || days < 1 || days > 30 || (target && !uuid.test(target)) || reason.length > 512) throw new Error('Invalid member invitation')
  return requestJson('/api/v1/admin/invitations', decodeEnvelope(decodeIssued), { method: 'POST', body: { kind: 'MEMBER_INVITATION', maxRedemptions: 1, lifetimeDays: days, targetPrincipalId: target || null, serverEntitlements: grants, reason: normalizeServerText(reason, 512, true, false), confirmed: true }, csrf: await fetchProof(), headers: { 'Idempotency-Key': key } })
}
export function fetchInvitationDetail(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid invitation reference')
  return requestJson(`/api/v1/admin/invitations/${id}`, decodeEnvelope(decodeInvitation))
}
export async function revokeInvitation(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid invitation reference')
  await requestJson(`/api/v1/admin/invitations/${id}/revoke`, () => undefined, { method: 'POST', csrf: await fetchProof() })
}
