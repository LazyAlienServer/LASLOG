import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { decodeEntitlementDetail, governanceReason } from './entitlement-governance'
import type { EntitlementDetail } from './entitlement-governance'
import { profileEtag } from './profile'
import { reasonExpired, retainedText } from './business-text'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const micros = (value: string) => BigInt(Date.parse(value)) * 1000n + BigInt((value.match(/\.(\d+)Z$/)?.[1] ?? '').padEnd(6, '0').slice(3))
export function laterExpiry(value: string, previous: string) { return instant(value) && instant(previous) && micros(value) > micros(previous) }
export interface EntitlementExtension { extensionId: string, revision: string, actorPrincipalId: string, previousExpiresAt: string, expiresAt: string | null, reason: string | null, extendedAt: string, reasonExpired?: boolean }
export interface CooldownSource { kind: 'WITHDRAWAL' | 'REJECTION' | 'ADMINISTRATIVE_REMOVAL', sourceId: string, endedAt: string, cooldownUntil: string }
export interface CheckedCooldown { principalId: string, serverId: string, serverRevision: string, cooldownUntil: string | null, impactDigest: string, sources: CooldownSource[] }
export function decodeExtensions(value: unknown): EntitlementExtension[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid extension history')
  const rows = value.map((row): EntitlementExtension => { if (!isRecord(row) || typeof row.extensionId !== 'string' || !uuid.test(row.extensionId) || !version(row.revision) || row.revision === '0' || typeof row.actorPrincipalId !== 'string' || !uuid.test(row.actorPrincipalId) || !instant(row.previousExpiresAt) || (row.expiresAt !== null && (typeof row.expiresAt !== 'string' || !laterExpiry(row.expiresAt, row.previousExpiresAt))) || !instant(row.extendedAt) || micros(row.extendedAt) >= micros(row.previousExpiresAt)) throw new Error('Invalid immutable extension'); const expired = reasonExpired(row.reasonExpired); return { extensionId: row.extensionId, revision: row.revision, actorPrincipalId: row.actorPrincipalId, previousExpiresAt: row.previousExpiresAt, expiresAt: row.expiresAt as string | null, reason: retainedText(row.reason, expired, 512), extendedAt: row.extendedAt, ...(row.reasonExpired === undefined ? {} : { reasonExpired: expired }) } })
  if (new Set(rows.map(row => row.extensionId)).size !== rows.length || new Set(rows.map(row => row.revision)).size !== rows.length) throw new Error('Duplicate extension')
  return rows
}
export function decodeCooldown(value: unknown): CheckedCooldown {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || typeof value.serverId !== 'string' || !uuid.test(value.serverId) || !version(value.serverRevision) || (value.cooldownUntil !== null && !instant(value.cooldownUntil)) || typeof value.impactDigest !== 'string' || !/^[0-9a-f]{64}$/.test(value.impactDigest) || !Array.isArray(value.sources) || value.sources.length > 100) throw new Error('Invalid cooldown snapshot')
  const sources = value.sources.map((row): CooldownSource => { if (!isRecord(row) || !['WITHDRAWAL', 'REJECTION', 'ADMINISTRATIVE_REMOVAL'].includes(String(row.kind)) || typeof row.sourceId !== 'string' || !uuid.test(row.sourceId) || !instant(row.endedAt) || !instant(row.cooldownUntil) || Date.parse(row.cooldownUntil) - Date.parse(row.endedAt) !== (row.kind === 'WITHDRAWAL' ? 86400000 : 604800000)) throw new Error('Invalid exact cooldown source'); return { kind: row.kind as CooldownSource['kind'], sourceId: row.sourceId, endedAt: row.endedAt, cooldownUntil: row.cooldownUntil } })
  if (new Set(sources.map(row => `${row.kind}:${row.sourceId}`)).size !== sources.length || (sources.length ? !sources.some(row => row.cooldownUntil === value.cooldownUntil) || sources.some(row => Date.parse(row.cooldownUntil) > Date.parse(value.cooldownUntil as string)) : value.cooldownUntil !== null)) throw new Error('Invalid cooldown union')
  return { principalId: value.principalId, serverId: value.serverId, serverRevision: value.serverRevision, cooldownUntil: value.cooldownUntil as string | null, impactDigest: value.impactDigest, sources }
}
function entitlementPath(server: string, id: string) { if (!uuid.test(server) || !uuid.test(id)) throw new Error('Invalid entitlement'); return `/api/v1/servers/${server}/entitlements/${id}` }
function cooldownPath(server: string, principal: string) { if (!uuid.test(server) || !uuid.test(principal)) throw new Error('Invalid cooldown target'); return `/api/v1/admin/servers/${server}/cooldowns/targets/${principal}` }
export function fetchExtensions(server: string, id: string, own: boolean) { return requestJson(`${entitlementPath(server, id)}/extensions${own ? '/me' : ''}`, decodeEnvelope(decodeExtensions)) }
export async function extendEntitlement(checked: EntitlementDetail, expiresAt: string | null, reason: string) {
  if (checked.state !== 'ACTIVE' || !checked.expiresAt || Date.parse(checked.expiresAt) <= Date.now() || (expiresAt !== null && (!instant(expiresAt) || micros(expiresAt) <= micros(checked.expiresAt)))) throw new Error('Not a later effective entitlement expiry')
  const body = { expiresAt, reason: governanceReason(reason), confirmed: true }
  return requestJson(`${entitlementPath(checked.serverId, checked.entitlementId)}/extend`, decodeEnvelope((value) => { const row = decodeEntitlementDetail(value); if (row.entitlementId !== checked.entitlementId || row.serverId !== checked.serverId || row.principalId !== checked.principalId || row.source !== checked.source || row.applicationId !== checked.applicationId || row.state !== 'ACTIVE' || BigInt(row.revision) !== BigInt(checked.revision) + 1n || (expiresAt === null ? row.expiresAt !== null : row.expiresAt === null || micros(row.expiresAt) !== micros(expiresAt))) throw new Error('Unconfirmed extension'); return row }), { method: 'POST', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}
export function fetchCooldown(server: string, principal: string) { return requestJson(cooldownPath(server, principal), decodeEnvelope((value) => { const row = decodeCooldown(value); if (row.serverId !== server || row.principalId !== principal) throw new Error('Wrong cooldown target'); return row })) }
export async function endCooldown(checked: CheckedCooldown, reason: string) {
  if (!checked.sources.length || checked.sources.some(row => Date.parse(row.endedAt) > Date.now() || Date.parse(row.cooldownUntil) <= Date.now())) throw new Error('Stale cooldown snapshot')
  const body = { reason: governanceReason(reason), confirmed: true, expectedImpactDigest: checked.impactDigest }
  return requestJson(`${cooldownPath(checked.serverId, checked.principalId)}/end`, decodeEnvelope((value) => { if (!isRecord(value) || typeof value.overrideId !== 'string' || !uuid.test(value.overrideId) || value.endedSources !== checked.sources.length) throw new Error('Invalid cooldown ending receipt'); return { overrideId: value.overrideId, endedSources: value.endedSources as number } }), { method: 'POST', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.serverRevision) } })
}
