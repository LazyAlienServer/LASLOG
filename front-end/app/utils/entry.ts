import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { readLoginContext } from './session'
import { visitorScopes } from './visitor-assignments'
import { decodeMemberServers, validateMemberGrants } from './member-invitation-servers'
import type { MemberServerOffer, MemberServerGrant, MemberServerConsent } from './member-invitation-servers'
import { normalizeServerText } from './servers'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
type MissingField = 'HANDLE' | 'QQ'
type Initialized = { state: 'READY', missing: [] } | { state: 'PENDING_INITIALIZATION', missing: MissingField[] }
export interface EntryState {
  relationship: 'UNENTERED' | 'VISITOR' | 'MEMBER'
  principalId: string | null
  administrator: boolean
  revision: string | null
  initialization: Initialized | { state: 'NOT_APPLICABLE', missing: [] }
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
export interface InvitationGrantView { capability: string, scopeType: string, scopeId: string, expiresAt: string | null }
export interface InvitationGrantInput { capability: string, scopeId: string, expiresAt: string | null }
export interface InvitationIssue { invitationId: string, expiresAt: string, token: string | null, repeated: boolean }
const instant = (value: unknown): value is string => {
  if (typeof value !== 'string' || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value)) return false
  const time = new Date(value)
  return Number.isFinite(time.getTime()) && time.toISOString().slice(0, 19) === value.slice(0, 19)
}
const entered = (value: unknown) => value === 'VISITOR' || value === 'MEMBER'
const invitationKind = (value: unknown) => value === 'MEMBER_INVITATION' || value === 'BASIC_VISITOR' || value === 'SCOPED_VISITOR'
const invitationState = (value: unknown) => value === 'ACTIVE' || value === 'EXPIRED' || value === 'EXHAUSTED' || value === 'REVOKED'
export function decodeEntry(value: unknown): EntryState {
  if (!isRecord(value) || typeof value.administrator !== 'boolean' || !isRecord(value.initialization)
    || !Array.isArray(value.initialization.missing)) throw new Error('Invalid entry state')
  const { state, missing } = value.initialization
  if (value.relationship === 'UNENTERED') {
    if (value.principalId !== null || value.revision !== null || value.administrator || state !== 'NOT_APPLICABLE' || missing.length) throw new Error('Unentered authority')
    return { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null, initialization: { state, missing: [] } }
  }
  if (!entered(value.relationship) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || !revision(value.revision)
    || (value.administrator && value.relationship !== 'MEMBER')) throw new Error('Invalid entry identity')
  let initialization: Initialized
  if (state === 'READY' && !missing.length) initialization = { state, missing: [] }
  else if (state === 'PENDING_INITIALIZATION' && missing.length > 0 && missing.length <= 2
    && missing.every(field => field === 'HANDLE' || (field === 'QQ' && value.relationship === 'MEMBER')) && new Set(missing).size === missing.length) {
    initialization = { state, missing }
  }
  else throw new Error('Invalid initialization state')
  return { relationship: value.relationship, principalId: value.principalId, administrator: value.administrator, revision: value.revision, initialization }
}
export function decodeInvitation(value: unknown): InvitationView {
  if (!isRecord(value) || typeof value.invitationId !== 'string' || !uuid.test(value.invitationId)
    || !invitationKind(value.kind) || !invitationState(value.state)
    || !instant(value.expiresAt) || typeof value.remaining !== 'number' || !Number.isInteger(value.remaining) || value.remaining < 0 || value.remaining > 1000
    || typeof value.alreadyRedeemed !== 'boolean' || typeof value.alreadyMember !== 'boolean'
    || (value.alreadyMember && value.kind !== 'MEMBER_INVITATION')) throw new Error('Invalid invitation')
  const raw = value.grants
  if (!Array.isArray(raw) || raw.length > 10 || (value.kind === 'SCOPED_VISITOR' ? raw.length === 0 : raw.length !== 0)) throw new Error('Invalid invitation grant configuration')
  const grants = raw.map((row) => {
    if (!isRecord(row) || typeof row.capability !== 'string' || !Object.hasOwn(visitorScopes, row.capability) || visitorScopes[row.capability] !== row.scopeType
      || typeof row.scopeId !== 'string' || !uuid.test(row.scopeId) || (row.expiresAt !== null && !instant(row.expiresAt))) throw new Error('Invalid invitation grant snapshot')
    return { capability: row.capability, scopeType: row.scopeType as string, scopeId: row.scopeId, expiresAt: row.expiresAt }
  })
  if (new Set(grants.map(g => `${g.capability}:${g.scopeId.toLowerCase()}`)).size !== grants.length) throw new Error('Duplicate invitation grant')
  const memberServers = decodeMemberServers(value.memberServers)
  if (value.kind !== 'MEMBER_INVITATION' && memberServers.length) throw new Error('Member grant on visitor invitation')
  return { invitationId: value.invitationId, kind: value.kind, state: value.state, expiresAt: value.expiresAt, remaining: value.remaining, alreadyRedeemed: value.alreadyRedeemed, alreadyMember: value.alreadyMember, grants, memberServers }
}
export function decodeIssued(value: unknown): InvitationIssue {
  if (!isRecord(value) || typeof value.invitationId !== 'string' || !uuid.test(value.invitationId) || !instant(value.expiresAt)
    || typeof value.repeated !== 'boolean' || (value.repeated ? value.token !== null : typeof value.token !== 'string'
      || value.token.substring(0, 37) !== `${value.invitationId}.` || !/^[A-Za-z0-9_-]{43}$/.test(value.token.substring(37)))) throw new Error('Invalid issuance')
  return { invitationId: value.invitationId, expiresAt: value.expiresAt, token: value.repeated ? null : value.token as string, repeated: value.repeated }
}
export function fetchEntry() { return requestJson('/api/v1/entry-state', decodeEnvelope(decodeEntry)) }
export function fetchLogoutEntry(signal: AbortSignal) {
  return requestJson('/api/v1/entry-state', (value, response) => ({
    principal: decodeEnvelope(decodeEntry)(value).principalId,
    loginContext: readLoginContext(response),
  }), { signal })
}
export async function inspectInvitation(token: string) {
  return requestJson('/api/v1/invitations/inspect', decodeEnvelope((value) => {
    const invitation = decodeInvitation(value)
    if (invitation.invitationId !== token.slice(0, 36)) throw new Error('Unexpected invitation reference')
    return invitation
  }), { method: 'POST', body: { token }, csrf: await fetchProof() })
}

function entitlementReferences(value: unknown): string[] {
  if (!Array.isArray(value) || value.length > 10 || !value.every((id): id is string => typeof id === 'string' && uuid.test(id))
    || new Set(value.map(id => id.toLowerCase())).size !== value.length) throw new Error('Invalid invitation source references')
  return value
}

export function decodeRedemption(value: unknown) {
  if (!isRecord(value) || !entered(value.relationship) || typeof value.repeated !== 'boolean'
    || typeof value.invitationId !== 'string' || !uuid.test(value.invitationId)
    || (value.redeemedAt !== null && !instant(value.redeemedAt))
    || (value.redeemedAt === null && (value.relationship !== 'MEMBER' || value.repeated || value.deferredState !== null))) throw new Error('Invalid redemption')
  const { deferredState } = value
  if (deferredState !== null && deferredState !== 'PENDING' && deferredState !== 'APPLIED' && deferredState !== 'CLOSED') throw new Error('Invalid attachment state')
  if (deferredState === 'CLOSED' && !value.repeated) throw new Error('Unexpected closed attachment')
  const entitlementIds = entitlementReferences(value.entitlementIds)
  if (entitlementIds.length && (deferredState !== 'APPLIED' || value.relationship !== 'MEMBER')) throw new Error('Invalid attachment result')
  return { invitationId: value.invitationId, relationship: value.relationship, redeemedAt: value.redeemedAt, repeated: value.repeated, entitlementIds, deferredState }
}

export async function redeemInvitation(token: string, invitationId: string, serverConsents: MemberServerConsent[]) {
  return requestJson('/api/v1/invitations/redeem', decodeEnvelope((value) => {
    const result = decodeRedemption(value)
    if (result.invitationId !== invitationId) throw new Error('Unexpected redemption reference')
    return result
  }), { method: 'POST', body: { token, confirmed: true, ...(serverConsents.length ? { serverConsents } : {}) }, csrf: await fetchProof() })
}

const pendingReasons = ['NOT_READY', 'CONSENT_STALE', 'RETRY', 'EVIDENCE_CONFLICT'] as const
const closedReasons = ['REVOKED', 'SCOPE_REVOKED', 'RECIPIENT_TERMINAL', 'MEMBERSHIP_ENDED', 'DEADLINE', 'RESTORE_UNVERIFIED'] as const
const oneOf = <T>(known: readonly T[], value: unknown): value is T => known.includes(value as T)

export interface InvitationReceipt {
  invitationId: string
  relationship: 'VISITOR' | 'MEMBER'
  redeemedAt: string
  state: 'NONE' | 'PENDING' | 'APPLIED' | 'CLOSED'
  reason: typeof pendingReasons[number] | typeof closedReasons[number] | 'APPLIED' | null
  revision: string | null
  activateBefore: string | null
  completedAt: string | null
  entitlementIds: string[]
  consentChanges: MemberServerOffer[]
}

export function decodeInvitationReceipt(value: unknown): InvitationReceipt {
  if (!isRecord(value) || typeof value.invitationId !== 'string' || !uuid.test(value.invitationId) || !entered(value.relationship)
    || !instant(value.redeemedAt) || (value.activateBefore !== null && !instant(value.activateBefore))) throw new Error('Invalid invitation receipt')
  const { state, reason, completedAt } = value
  const entitlementIds = entitlementReferences(value.entitlementIds)
  const consentChanges = decodeMemberServers(value.consentChanges)
  if (entitlementIds.length && (state !== 'APPLIED' || value.relationship !== 'MEMBER')) throw new Error('Invalid attachment evidence')
  if ((consentChanges.length && (reason !== 'CONSENT_STALE' || consentChanges.some(offer => !offer.usable)))
    || (reason === 'CONSENT_STALE' && value.relationship !== 'MEMBER')) throw new Error('Invalid consent changes')
  if (value.revision === null) {
    if ((state !== 'NONE' && state !== 'APPLIED') || reason !== null || value.activateBefore !== null || completedAt !== null) throw new Error('Invalid immediate receipt')
    return { invitationId: value.invitationId, relationship: value.relationship, redeemedAt: value.redeemedAt, state, reason, revision: null, activateBefore: null, completedAt, entitlementIds, consentChanges }
  }
  if (!revision(value.revision) || !(state === 'PENDING' && oneOf(pendingReasons, reason) && completedAt === null
    || state === 'APPLIED' && reason === 'APPLIED' && instant(completedAt)
    || state === 'CLOSED' && oneOf(closedReasons, reason) && instant(completedAt))) throw new Error('Invalid deferred receipt')
  return { invitationId: value.invitationId, relationship: value.relationship, redeemedAt: value.redeemedAt, state, reason, revision: value.revision, activateBefore: value.activateBefore, completedAt, entitlementIds, consentChanges }
}

export const validInvitationReference = (value: string) => uuid.test(value)

function ownReceipt(id: string) {
  if (!validInvitationReference(id)) throw new Error('Invalid invitation reference')
  const reference = id.toLowerCase()
  return { path: `/api/v1/me/invitation-redemptions/${reference}`, decoder: decodeEnvelope((value) => {
    const receipt = decodeInvitationReceipt(value)
    if (receipt.invitationId !== reference) throw new Error('Unexpected invitation receipt reference')
    return receipt
  }) }
}

export function fetchInvitationReceipt(id: string) {
  const { path, decoder } = ownReceipt(id)
  return requestJson(path, decoder)
}

export async function confirmInvitationRuleChanges(receipt: InvitationReceipt, changes: MemberServerConsent[]) {
  if (receipt.revision === null || receipt.reason !== 'CONSENT_STALE' || !changes.length) throw new Error('Consent snapshot unavailable')
  const { path, decoder } = ownReceipt(receipt.invitationId)
  return requestJson(`${path}/server-consents`, decoder, { method: 'POST', body: { revision: receipt.revision, changes, confirmed: true }, csrf: await fetchProof() })
}
export async function issueInvitation(kind: 'MEMBER_INVITATION' | 'BASIC_VISITOR', maximum: number, days: number, key: string, target?: string) {
  if (target && !uuid.test(target)) throw new Error('Invalid invitation target')
  return requestJson('/api/v1/admin/invitations', decodeEnvelope(decodeIssued), {
    method: 'POST', body: { kind, maxRedemptions: maximum, lifetimeDays: days, ...(target ? { targetPrincipalId: target } : {}) }, csrf: await fetchProof(), headers: { 'Idempotency-Key': key },
  })
}
export async function issueScopedInvitation(maximum: number, days: number, grants: InvitationGrantInput[], key: string, target?: string) {
  if ((target && !uuid.test(target)) || grants.length < 1 || grants.length > 10 || grants.some(g => !Object.hasOwn(visitorScopes, g.capability) || !uuid.test(g.scopeId) || (g.expiresAt !== null && !instant(g.expiresAt)))) throw new Error('Invalid scoped invitation')
  return requestJson('/api/v1/admin/invitations', decodeEnvelope(decodeIssued), { method: 'POST', body: { kind: 'SCOPED_VISITOR', maxRedemptions: maximum, lifetimeDays: days, grants, confirmed: true, ...(target ? { targetPrincipalId: target } : {}) }, csrf: await fetchProof(), headers: { 'Idempotency-Key': key } })
}
export async function issueMemberServerInvitation(days: number, grants: MemberServerGrant[], reason: string, target: string, key: string) {
  validateMemberGrants(grants); if (!Number.isInteger(days) || days < 1 || days > 30 || (target && !uuid.test(target)) || reason.length > 512) throw new Error('Invalid member invitation')
  return requestJson('/api/v1/admin/invitations', decodeEnvelope(decodeIssued), { method: 'POST', body: { kind: 'MEMBER_INVITATION', maxRedemptions: 1, lifetimeDays: days, targetPrincipalId: target || null, serverEntitlements: grants, reason: normalizeServerText(reason, 512, true, false), confirmed: true }, csrf: await fetchProof(), headers: { 'Idempotency-Key': key } })
}
export function fetchInvitationDetail(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid invitation reference')
  return requestJson(`/api/v1/admin/invitations/${id}`, decodeEnvelope((value) => {
    const invitation = decodeInvitation(value)
    if (invitation.invitationId !== id.toLowerCase() || invitation.alreadyRedeemed || invitation.alreadyMember) throw new Error('Unexpected administrative invitation preview')
    return invitation
  }))
}
export async function revokeInvitation(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid invitation reference')
  await requestJson(`/api/v1/admin/invitations/${id}/revoke`, () => undefined, { method: 'POST', csrf: await fetchProof() })
}
