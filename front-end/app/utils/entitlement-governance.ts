import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { executionRead } from './game-execution'
import { profileEtag } from './profile'
import { normalizeServerText } from './servers'
import { decodeOwnEntitlements } from './whitelist-review'
import type { OwnEntitlement } from './whitelist-review'
import { decodeEntitlementSupport } from './entitlement-support'
import type { EntitlementSupport } from './entitlement-support'
import { entitlementTextFields, expiredTextFields, retainedText, textEtag } from './business-text'
import { decodeScopedPerson } from './known-principals'
import type { KnownPrincipal } from './known-principals'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface GovernanceTarget { principalId: string, member: boolean, suspended: boolean, terminal: boolean, serverRevision: string, pendingApplicationId: string | null, entitlements: Omit<OwnEntitlement, 'serverId' | 'applicationId'>[], visitorQualified: boolean, support: EntitlementSupport, person: KnownPrincipal | null }
export interface EntitlementDetail extends OwnEntitlement { principalId: string, eligibility: 'MEMBER' | 'VISITOR', grant: { grantorPrincipalId: string, reason: string | null, selfGrant: boolean, grantedAt: string } | null, ending: { actorPrincipalId: string, action: 'ADMINISTRATIVE_REMOVAL' | 'VOLUNTARY_SURRENDER', reason: string | null, endedAt: string, emailStatus: 'CHANNEL_UNAVAILABLE' | null } | null, invitation: { invitationId: string, issuerPrincipalId: string, reason: string | null, rulesId: string, rulesVersion: string, grantedAt: string } | null, expiredTextFields?: string[] }
export type GameExecutionState = 'ENFORCEMENT_PENDING' | 'APPLIED' | 'NOT_REQUIRED'
export interface GameExecutionStatus { state: GameExecutionState, pendingCommands: string, appliedCommands: string }
export function decodeGameExecutionStatus(value: unknown): GameExecutionStatus {
  if (!isRecord(value) || !['ENFORCEMENT_PENDING', 'APPLIED', 'NOT_REQUIRED'].includes(String(value.state)) || !version(value.pendingCommands) || !version(value.appliedCommands)) throw new Error('Invalid execution status')
  const pending = BigInt(value.pendingCommands); const applied = BigInt(value.appliedCommands)
  if (value.state !== (pending > 0n ? 'ENFORCEMENT_PENDING' : applied > 0n ? 'APPLIED' : 'NOT_REQUIRED')) throw new Error('Contradictory execution status')
  return { state: value.state as GameExecutionState, pendingCommands: value.pendingCommands, appliedCommands: value.appliedCommands }
}
export function fetchEntitlementExecution(server: string, id: string, own: boolean, signal?: AbortSignal) { if (!uuid.test(id)) throw new Error('Invalid entitlement'); return executionRead(`${base(server)}/${id}/execution${own ? '/me' : ''}`, decodeGameExecutionStatus, signal) }
export function governanceReason(value: string): string { if (value.length > 512) throw new Error('Reason too long'); return normalizeServerText(value, 512, true, false)! }
export function decodeGovernanceTarget(value: unknown): GovernanceTarget {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || typeof value.member !== 'boolean' || typeof value.suspended !== 'boolean' || typeof value.terminal !== 'boolean' || !version(value.serverRevision) || (value.pendingApplicationId !== null && (typeof value.pendingApplicationId !== 'string' || !uuid.test(value.pendingApplicationId))) || !Array.isArray(value.entitlements) || value.entitlements.length > 100) throw new Error('Invalid target')
  const entitlements = value.entitlements.map((row) => {
    if (!isRecord(row) || typeof row.entitlementId !== 'string' || !uuid.test(row.entitlementId) || !['APPLICATION_APPROVAL', 'DIRECT_GRANT', 'MEMBER_INVITATION'].includes(String(row.source)) || !['ACTIVE', 'EXPIRED', 'MEMBERSHIP_REMOVAL', 'ADMINISTRATIVE_REMOVAL', 'VOLUNTARY_SURRENDER', 'VISITOR_ACCESS_ENDED'].includes(String(row.state)) || !version(row.revision) || !instant(row.createdAt) || (row.expiresAt !== null && (!instant(row.expiresAt) || Date.parse(row.expiresAt) <= Date.parse(row.createdAt))) || (row.endedAt !== null && (!instant(row.endedAt) || Date.parse(row.endedAt) < Date.parse(row.createdAt))) || ((row.state === 'ACTIVE') !== (row.endedAt === null)) || (row.state === 'EXPIRED' && row.expiresAt === null)) throw new Error('Invalid target entitlement')
    return { entitlementId: row.entitlementId, source: row.source as OwnEntitlement['source'], state: row.state as OwnEntitlement['state'], revision: row.revision, createdAt: row.createdAt, expiresAt: row.expiresAt as string | null, endedAt: row.endedAt as string | null }
  })
  if (new Set(entitlements.map(row => row.entitlementId)).size !== entitlements.length) throw new Error('Duplicate entitlement')
  if (typeof value.visitorQualified !== 'boolean') throw new Error('Invalid qualification snapshot')
  const support = decodeEntitlementSupport(value.support); if (support.principalId !== value.principalId) throw new Error('Wrong support principal')
  return { principalId: value.principalId, member: value.member, suspended: value.suspended, terminal: value.terminal, serverRevision: value.serverRevision, pendingApplicationId: value.pendingApplicationId as string | null, entitlements, visitorQualified: value.visitorQualified, support, person: decodeScopedPerson(value.person, value.principalId) }
}
export function decodeEntitlementDetail(value: unknown, response?: Response): EntitlementDetail {
  const row = decodeOwnEntitlements([value])[0]!
  if (!isRecord(value)) throw new Error('Invalid entitlement detail')
  const expired = expiredTextFields(value.expiredTextFields, entitlementTextFields, row.state !== 'ACTIVE')
  if (typeof value.principalId !== 'string' || !uuid.test(value.principalId) || (response && response.headers.get('ETag') !== textEtag(row.revision, expired, entitlementTextFields))) throw new Error('Invalid detail identity or ETag')
  let grant: EntitlementDetail['grant'] = null
  if (row.source === 'DIRECT_GRANT') {
    const g = value.grant
    if (!isRecord(g) || typeof g.grantorPrincipalId !== 'string' || !uuid.test(g.grantorPrincipalId) || typeof g.selfGrant !== 'boolean' || g.selfGrant !== (g.grantorPrincipalId === value.principalId) || g.grantedAt !== row.createdAt) throw new Error('Invalid direct grant attribution')
    grant = { grantorPrincipalId: g.grantorPrincipalId, reason: retainedText(g.reason, expired.includes('grant.reason'), 512), selfGrant: g.selfGrant, grantedAt: g.grantedAt as string }
  }
  else if (value.grant !== null || expired.includes('grant.reason')) throw new Error('Grant on approval source')
  let ending: EntitlementDetail['ending'] = null
  if (['ADMINISTRATIVE_REMOVAL', 'VOLUNTARY_SURRENDER'].includes(row.state)) {
    const e = value.ending
    if (!isRecord(e) || typeof e.actorPrincipalId !== 'string' || !uuid.test(e.actorPrincipalId) || e.action !== row.state || e.endedAt !== row.endedAt || (row.state === 'ADMINISTRATIVE_REMOVAL' ? e.emailStatus !== 'CHANNEL_UNAVAILABLE' : e.actorPrincipalId !== value.principalId || e.reason !== null || e.emailStatus !== null || expired.includes('ending.reason'))) throw new Error('Invalid ending evidence')
    retainedText(e.reason, expired.includes('ending.reason'), 512, row.state === 'ADMINISTRATIVE_REMOVAL')
    ending = { actorPrincipalId: e.actorPrincipalId, action: e.action as 'ADMINISTRATIVE_REMOVAL' | 'VOLUNTARY_SURRENDER', reason: e.reason as string | null, endedAt: e.endedAt as string, emailStatus: e.emailStatus as 'CHANNEL_UNAVAILABLE' | null }
  }
  else if (value.ending !== null || expired.includes('ending.reason')) throw new Error('Ending on nonmanual state')
  if (!['MEMBER', 'VISITOR'].includes(String(value.eligibility)) || (row.state === 'VISITOR_ACCESS_ENDED' && value.eligibility !== 'VISITOR') || (row.state === 'MEMBERSHIP_REMOVAL' && value.eligibility !== 'MEMBER')) throw new Error('Invalid immutable eligibility origin')
  let invitation: EntitlementDetail['invitation'] = null
  if (row.source === 'MEMBER_INVITATION') { const source = value.invitation; if (value.eligibility !== 'MEMBER' || !isRecord(source) || typeof source.invitationId !== 'string' || !uuid.test(source.invitationId) || typeof source.issuerPrincipalId !== 'string' || !uuid.test(source.issuerPrincipalId) || typeof source.rulesId !== 'string' || !uuid.test(source.rulesId) || !version(source.rulesVersion) || source.rulesVersion === '0' || source.grantedAt !== row.createdAt) throw new Error('Invalid sealed invitation source'); invitation = { invitationId: source.invitationId, issuerPrincipalId: source.issuerPrincipalId, reason: retainedText(source.reason, expired.includes('invitation.reason'), 512), rulesId: source.rulesId, rulesVersion: source.rulesVersion, grantedAt: source.grantedAt as string } }
  else if ((value.invitation !== undefined && value.invitation !== null) || expired.includes('invitation.reason')) throw new Error('Invitation attribution on another source')
  return { ...row, principalId: value.principalId, grant, ending, eligibility: value.eligibility as EntitlementDetail['eligibility'], invitation, ...(value.expiredTextFields === undefined ? {} : { expiredTextFields: expired }) }
}
function base(server: string) { if (!uuid.test(server)) throw new Error('Invalid server'); return `/api/v1/servers/${server}/entitlements` }
export function fetchGovernanceTarget(server: string, principal: string) { if (!uuid.test(principal)) throw new Error('Invalid target'); return requestJson(`${base(server)}/targets/${principal}`, decodeEnvelope((value) => { const target = decodeGovernanceTarget(value); if (target.principalId !== principal || target.support.serverId !== server) throw new Error('Wrong target'); return target })) }
export function fetchEntitlementDetail(server: string, id: string, own = false) { if (!uuid.test(id)) throw new Error('Invalid entitlement'); return requestJson(`${base(server)}/${id}${own ? '/me' : ''}`, (value, response) => { const result = decodeEntitlementDetail(value, response); if (result.serverId !== server || result.entitlementId !== id) throw new Error('Wrong entitlement'); return result }) }
export async function grantEntitlement(server: string, checked: GovernanceTarget, reason: string, expires: string, key: string) {
  if ((!checked.member && !checked.visitorQualified) || checked.suspended || checked.terminal || checked.pendingApplicationId || (expires && (!instant(expires) || Date.parse(expires) <= Date.now()))) throw new Error('Unconfirmed direct grant target')
  const body = { principalId: checked.principalId, expiresAt: expires || null, reason: governanceReason(reason), confirmed: true }
  return requestJson(base(server), decodeEnvelope((value) => { if (!isRecord(value) || typeof value.entitlementId !== 'string' || !uuid.test(value.entitlementId) || typeof value.repeated !== 'boolean') throw new Error('Invalid direct grant receipt'); return { entitlementId: value.entitlementId, repeated: value.repeated } }), { method: 'POST', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.serverRevision), 'Idempotency-Key': key } })
}
export async function endEntitlement(checked: EntitlementDetail, action: 'remove' | 'surrender', reason = '') {
  const body = action === 'remove' ? { reason: governanceReason(reason), confirmed: true } : { confirmed: true }
  return requestJson(`${base(checked.serverId)}/${checked.entitlementId}/${action}`, decodeEnvelope((value, response): EntitlementDetail & { executionState?: GameExecutionState } => { const row = decodeEntitlementDetail(value); const reconciled = checked.eligibility === 'VISITOR' && ['VISITOR_ACCESS_ENDED', 'EXPIRED'].includes(row.state); if (row.entitlementId !== checked.entitlementId || row.serverId !== checked.serverId || row.principalId !== checked.principalId || row.source !== checked.source || row.eligibility !== checked.eligibility || row.applicationId !== checked.applicationId || (!reconciled && row.state !== (action === 'remove' ? 'ADMINISTRATIVE_REMOVAL' : 'VOLUNTARY_SURRENDER'))) throw new Error('Unconfirmed ending'); const state = response?.headers.get('X-Game-Execution'); if (!state) { if (response?.status === 202) throw new Error('Missing pending execution status'); return row } if (!['ENFORCEMENT_PENDING', 'APPLIED', 'NOT_REQUIRED'].includes(state) || (response?.status === 202) !== (state === 'ENFORCEMENT_PENDING')) throw new Error('Contradictory execution receipt'); return { ...row, executionState: state as GameExecutionState } }), { method: 'POST', body, csrf: await fetchProof(), headers: { 'If-Match': textEtag(checked.revision, checked.expiredTextFields, entitlementTextFields) } })
}
