import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const instant = (value: unknown): value is string => typeof value === 'string'
  && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface HostClaim {
  claimId: string
  mode: 'BOOTSTRAP' | 'RECOVERY'
  state: 'ISSUED' | 'BOUND' | 'HOST_CONFIRMED' | 'ACTIVATED' | 'CLOSED' | 'EXPIRED'
  expiresAt: string
  recoveryExpiresAt: string | null
}
export interface RecoveryAdministrator { id: string, issuer: string, subject: string, active: boolean, member: boolean, suspended: boolean, usable: boolean }
export type RecoveryAction = 'ESTABLISH_SELF' | 'SUSPEND_ADMIN' | 'CLOSE_RECOVERY'
export interface RecoveryOperation { id: string, claimId: string, action: RecoveryAction, target: string | null, state: 'PREPARED' | 'HOST_CONFIRMED' | 'APPLIED' | 'CANCELLED', reason: string }
export interface RecoveryAudit { id: string, phase: string, time: string, operator: string | null, reason: string }
export function decodeHostClaim(value: unknown): HostClaim {
  if (!isRecord(value) || typeof value.claimId !== 'string' || !uuid.test(value.claimId)
    || !['BOOTSTRAP', 'RECOVERY'].includes(String(value.mode)) || !['ISSUED', 'BOUND', 'HOST_CONFIRMED', 'ACTIVATED', 'CLOSED', 'EXPIRED'].includes(String(value.state))
    || !instant(value.expiresAt) || (value.recoveryExpiresAt !== null && !instant(value.recoveryExpiresAt))
    || (value.mode === 'BOOTSTRAP' && (value.state === 'ACTIVATED' || value.recoveryExpiresAt !== null))
    || (value.state === 'ACTIVATED' && value.recoveryExpiresAt === null)) throw new Error('Invalid host claim')
  return value as unknown as HostClaim
}
export function decodeRecoveryOperation(value: unknown): RecoveryOperation | null {
  if (value === null) return null
  if (!isRecord(value) || typeof value.id !== 'string' || !uuid.test(value.id) || typeof value.claimId !== 'string' || !uuid.test(value.claimId)
    || !['ESTABLISH_SELF', 'SUSPEND_ADMIN', 'CLOSE_RECOVERY'].includes(String(value.action)) || !['PREPARED', 'HOST_CONFIRMED', 'APPLIED', 'CANCELLED'].includes(String(value.state))
    || typeof value.reason !== 'string' || !value.reason.trim() || value.reason.length > 512
    || (value.action === 'SUSPEND_ADMIN' ? typeof value.target !== 'string' || !uuid.test(value.target) : value.target !== null)) throw new Error('Invalid recovery operation')
  return { id: value.id, claimId: value.claimId, action: value.action as RecoveryAction, target: value.target as string | null, state: value.state as RecoveryOperation['state'], reason: value.reason }
}
export function decodeAdministrators(value: unknown): RecoveryAdministrator[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid administrator list')
  return value.map((row) => {
    if (!isRecord(row) || typeof row.id !== 'string' || !uuid.test(row.id) || typeof row.subject !== 'string' || !uuid.test(row.subject)
      || typeof row.issuer !== 'string' || !row.issuer.startsWith('https://') || !['active', 'member', 'suspended', 'usable'].every(key => typeof row[key] === 'boolean')
      || (row.usable && (!row.active || !row.member || row.suspended))) throw new Error('Invalid administrator')
    return row as unknown as RecoveryAdministrator
  })
}
export function decodeRecoveryAudit(value: unknown): RecoveryAudit[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid recovery audit')
  return value.map((row) => {
    if (!isRecord(row) || typeof row.id !== 'string' || !uuid.test(row.id) || typeof row.phase !== 'string' || !instant(row.time)
      || (row.operator !== null && typeof row.operator !== 'string') || typeof row.reason !== 'string') throw new Error('Invalid recovery audit row')
    return { id: row.id, phase: row.phase, time: row.time, operator: row.operator, reason: row.reason }
  })
}
function reference(value: string) { if (!uuid.test(value)) throw new Error('Invalid host reference'); return value }
export async function bindHostClaim(token: string) {
  return requestJson('/api/v1/host-claims/bind', decodeEnvelope(decodeHostClaim), { method: 'POST', body: { token, confirmed: true }, csrf: await fetchProof() })
}
export function fetchHostClaim(id: string) { return requestJson(`/api/v1/host-claims/${reference(id)}`, decodeEnvelope(decodeHostClaim)) }
export async function activateHostClaim(id: string) {
  return requestJson(`/api/v1/host-claims/${reference(id)}/activate`, decodeEnvelope(decodeHostClaim), { method: 'POST', body: { confirmed: true }, csrf: await fetchProof() })
}
export function fetchRecoveryAdministrators(id: string) { return requestJson(`/api/v1/recovery/${reference(id)}/administrators`, decodeEnvelope(decodeAdministrators)) }
export function fetchRecoveryAudit(id: string) { return requestJson(`/api/v1/recovery/${reference(id)}/audit`, decodeEnvelope(decodeRecoveryAudit)) }
export function fetchRecoveryOperation(id: string) { return requestJson(`/api/v1/recovery/${reference(id)}/operation`, decodeEnvelope(decodeRecoveryOperation)) }
export async function prepareRecovery(id: string, action: RecoveryAction, target: string | null, reason: string) {
  return requestJson(`/api/v1/recovery/${reference(id)}/operations`, decodeEnvelope(decodeRecoveryOperation), {
    method: 'POST', body: { action, targetPrincipalId: target, reason, confirmed: true }, csrf: await fetchProof(),
  })
}
export async function applyRecovery(id: string) {
  return requestJson(`/api/v1/recovery/operations/${reference(id)}/apply`, decodeEnvelope(decodeHostClaim), { method: 'POST', body: { confirmed: true }, csrf: await fetchProof() })
}
