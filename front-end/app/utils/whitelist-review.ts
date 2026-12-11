import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { profileEtag } from './profile'
import { normalizeServerText } from './servers'
import { decodeApplicationDetail } from './whitelist-applications'
import type { ApplicationDetail } from './whitelist-applications'
import { decodeScopedPerson } from './known-principals'
import type { KnownPrincipal } from './known-principals'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface ReviewQueueItem { applicationId: string, principalId: string, revision: string, rulesVersion: string, submittedAt: string, selfReview: boolean, person: KnownPrincipal | null }
export interface ReviewPreview { application: ApplicationDetail, applicantPrincipalId: string, acceptedRules: string, renewalOriginal: { entitlementId: string, revision: string, state: OwnEntitlement['state'], expiresAt: string | null } | null }
export interface OwnEntitlement { entitlementId: string, serverId: string, applicationId: string | null, source: 'APPLICATION_APPROVAL' | 'DIRECT_GRANT' | 'MEMBER_INVITATION', state: 'ACTIVE' | 'EXPIRED' | 'MEMBERSHIP_REMOVAL' | 'ADMINISTRATIVE_REMOVAL' | 'VOLUNTARY_SURRENDER' | 'VISITOR_ACCESS_ENDED', revision: string, createdAt: string, expiresAt: string | null, endedAt: string | null }
export function decodeReviewQueue(value: unknown): ReviewQueueItem[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid review queue')
  const items = value.map((row) => { if (!isRecord(row) || typeof row.applicationId !== 'string' || !uuid.test(row.applicationId) || typeof row.principalId !== 'string' || !uuid.test(row.principalId) || !version(row.revision) || !version(row.rulesVersion) || row.rulesVersion === '0' || !instant(row.submittedAt) || typeof row.selfReview !== 'boolean') throw new Error('Invalid review reference'); return { applicationId: row.applicationId, principalId: row.principalId, revision: row.revision, rulesVersion: row.rulesVersion, submittedAt: row.submittedAt, selfReview: row.selfReview, person: decodeScopedPerson(row.person, row.principalId) } })
  if (new Set(items.map(row => row.applicationId)).size !== items.length) throw new Error('Duplicate review references')
  return items
}
export function decodeReviewPreview(value: unknown, response?: Response): ReviewPreview {
  if (isRecord(value) && isRecord(value.data)) { if (!isRecord(value.data.application) || !isRecord(value.data.application.renewal)) throw new Error('Only renewal preview uses status envelope'); return decodeReviewPreview(value.data) }
  if (!isRecord(value) || typeof value.applicantPrincipalId !== 'string' || !uuid.test(value.applicantPrincipalId) || typeof value.acceptedRules !== 'string' || normalizeServerText(value.acceptedRules, 10000, true, true) !== value.acceptedRules) throw new Error('Invalid review preview')
  const application = decodeApplicationDetail(value.application, response); let renewalOriginal: ReviewPreview['renewalOriginal'] = null
  if (application.renewal) { const r = value.renewalOriginal; if (!isRecord(r) || r.entitlementId !== application.renewal.entitlementId || !version(r.revision) || !['ACTIVE', 'EXPIRED', 'MEMBERSHIP_REMOVAL', 'ADMINISTRATIVE_REMOVAL', 'VOLUNTARY_SURRENDER', 'VISITOR_ACCESS_ENDED'].includes(String(r.state)) || (r.expiresAt !== null && !instant(r.expiresAt))) throw new Error('Invalid current renewal original'); renewalOriginal = { entitlementId: r.entitlementId as string, revision: r.revision, state: r.state as OwnEntitlement['state'], expiresAt: r.expiresAt as string | null } }
  else if (value.renewalOriginal !== null) throw new Error('Unexpected renewal original')
  return { application, applicantPrincipalId: value.applicantPrincipalId, acceptedRules: value.acceptedRules, renewalOriginal }
}
export function decodeOwnEntitlements(value: unknown): OwnEntitlement[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid own entitlement history')
  const rows = value.map((row): OwnEntitlement => {
    if (!isRecord(row) || !['entitlementId', 'serverId'].every(key => typeof row[key] === 'string' && uuid.test(row[key] as string)) || !['APPLICATION_APPROVAL', 'DIRECT_GRANT', 'MEMBER_INVITATION'].includes(String(row.source)) || (row.source !== 'APPLICATION_APPROVAL' ? row.applicationId !== null : typeof row.applicationId !== 'string' || !uuid.test(row.applicationId)) || !['ACTIVE', 'EXPIRED', 'MEMBERSHIP_REMOVAL', 'ADMINISTRATIVE_REMOVAL', 'VOLUNTARY_SURRENDER', 'VISITOR_ACCESS_ENDED'].includes(String(row.state)) || !version(row.revision) || !instant(row.createdAt) || (row.expiresAt !== null && (!instant(row.expiresAt) || Date.parse(row.expiresAt) <= Date.parse(row.createdAt))) || (row.endedAt !== null && (!instant(row.endedAt) || Date.parse(row.endedAt) < Date.parse(row.createdAt))) || ((row.state === 'ACTIVE') !== (row.endedAt === null)) || (row.state === 'EXPIRED' && row.expiresAt === null)) throw new Error('Invalid independent entitlement')
    return { entitlementId: row.entitlementId as string, serverId: row.serverId as string, applicationId: row.applicationId as string | null, source: row.source as OwnEntitlement['source'], state: row.state as OwnEntitlement['state'], revision: row.revision, createdAt: row.createdAt, expiresAt: row.expiresAt as string | null, endedAt: row.endedAt as string | null }
  })
  if (new Set(rows.map(row => row.entitlementId)).size !== rows.length) throw new Error('Duplicate entitlement')
  return rows
}
function base(server: string) { if (!uuid.test(server)) throw new Error('Invalid server reference'); return `/api/v1/servers/${server}` }
export function fetchReviewQueue(server: string) { return requestJson(`${base(server)}/applications/review-queue`, decodeEnvelope(decodeReviewQueue)) }
export function fetchReviewPreview(server: string, application: string) { if (!uuid.test(application)) throw new Error('Invalid application'); return requestJson(`${base(server)}/applications/${application}/review-preview`, (value, response) => { const result = decodeReviewPreview(value, response); if (result.application.serverId !== server || result.application.applicationId !== application) throw new Error('Wrong review target'); return result }) }
export async function reviewApplication(checked: ReviewPreview, decision: 'APPROVE' | 'REJECT', note: string, expires: string) {
  if (note.length > 512) throw new Error('Review note too long')
  const normalized = normalizeServerText(note, 512, false, false)
  if (decision === 'REJECT' && (!normalized || expires)) throw new Error('Rejection requires reason, no expiry')
  if (expires && (!instant(expires) || Date.parse(expires) <= Date.now())) throw new Error('Invalid entitlement expiry')
  if (checked.application.renewal && !checked.renewalOriginal) throw new Error('Unchecked original entitlement')
  return requestJson(`${base(checked.application.serverId)}/applications/${checked.application.applicationId}/review`, decodeEnvelope((value) => { if (!isRecord(value) || typeof value.alreadyProcessed !== 'boolean') throw new Error('Invalid review result'); const result = decodeApplicationDetail(value.application); if (result.serverId !== checked.application.serverId || result.applicationId !== checked.application.applicationId || result.state === 'SUBMITTED') throw new Error('Unprocessed review'); return { application: result, alreadyProcessed: value.alreadyProcessed } }), { method: 'POST', body: { decision, note: normalized, expiresAt: expires || null, confirmed: true, ...(checked.renewalOriginal ? { expectedEntitlementRevision: checked.renewalOriginal.revision } : {}) }, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.application.revision) } })
}
export function fetchOwnEntitlements(server: string) { return requestJson(`${base(server)}/entitlements/me`, decodeEnvelope((value) => { const rows = decodeOwnEntitlements(value); if (rows.some(row => row.serverId !== server)) throw new Error('Wrong entitlement server'); return rows })) }
