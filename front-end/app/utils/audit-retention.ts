import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import type { Fetcher } from './api'
import { fetchProof } from './csrf'
import { lifecycleReason } from './server-lifecycle'
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const count = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export interface RetentionStatus { policyVersion: 'w07-o1' | 'w07-p1', notificationDays: 90, historyDays: 90, sharedCompletedAt: string | null, securityCompletedAt: string | null, lastFailedAt: string | null, legacyNotifications: string, dueNotifications: string, dueAudits: string, pinnedAudits: string, dueEndedSessions: string, pinnedEndedSessions: string, business?: { endedYears: 2, completedAt: string | null, dueFields: string, protectedFields: string } }
export function decodeRetentionStatus(value: unknown): RetentionStatus {
  if (!isRecord(value) || !['w07-o1', 'w07-p1'].includes(String(value.policyVersion)) || value.notificationDays !== 90 || value.historyDays !== 90
    || !['sharedCompletedAt', 'securityCompletedAt', 'lastFailedAt'].every(key => value[key] === null || instant(value[key]))
    || !['legacyNotifications', 'dueNotifications', 'dueAudits', 'pinnedAudits', 'dueEndedSessions', 'pinnedEndedSessions'].every(key => count(value[key]))
    || BigInt(value.pinnedAudits as string) > BigInt(value.dueAudits as string) || BigInt(value.pinnedEndedSessions as string) > BigInt(value.dueEndedSessions as string)) throw new Error('Invalid retention status')
  if (value.policyVersion === 'w07-p1' && (!isRecord(value.business) || value.business.endedYears !== 2 || !(value.business.completedAt === null || instant(value.business.completedAt)) || !count(value.business.dueFields) || !count(value.business.protectedFields))) throw new Error('Invalid business retention status')
  return { policyVersion: value.policyVersion, notificationDays: 90, historyDays: 90, sharedCompletedAt: value.sharedCompletedAt, securityCompletedAt: value.securityCompletedAt, lastFailedAt: value.lastFailedAt, legacyNotifications: value.legacyNotifications, dueNotifications: value.dueNotifications, dueAudits: value.dueAudits, pinnedAudits: value.pinnedAudits, dueEndedSessions: value.dueEndedSessions, pinnedEndedSessions: value.pinnedEndedSessions, ...(value.policyVersion === 'w07-p1' ? { business: value.business } : {}) } as RetentionStatus
}
export function fetchRetentionStatus() { return requestJson('/api/v1/admin/retention/status', decodeEnvelope(decodeRetentionStatus)) }
export function auditExportBody(fromAt: string, untilAt: string, action: string, reason: string) {
  fromAt = fromAt.trim(); untilAt = untilAt.trim(); action = action.trim()
  if (!instant(fromAt) || !instant(untilAt) || Date.parse(untilAt) <= Date.parse(fromAt) || Date.parse(untilAt) - Date.parse(fromAt) > 31 * 86400000 || (action !== '' && !/^[A-Z][A-Z0-9_]{1,47}$/.test(action))) throw new Error('Invalid audit selection')
  return { fromAt, untilAt, action: action || null, reason: lifecycleReason(reason), confirmed: true }
}
export const auditCsvHeader = 'eventId,occurredAt,actorKind,actorIssuer,actorSsoSubject,action,targetId,outcome\r\n'
export async function fetchAuditFile(body: ReturnType<typeof auditExportBody>, fetcher: Fetcher = globalThis.fetch): Promise<{ id: string, blob: Blob }> {
  const proof = await fetchProof()
  if (!/^X-(?:CSRF|XSRF)-TOKEN$/i.test(proof.headerName) || !proof.token || proof.token.length > 4096 || /[\r\n]/.test(proof.token)) throw new ApiFailure('csrf-required')
  let response: Response
  try { response = await fetcher('/api/v1/admin/audit/export', { method: 'POST', credentials: 'same-origin', cache: 'no-store', redirect: 'error', signal: AbortSignal.timeout(8000), headers: { Accept: 'text/csv, application/json', 'Content-Type': 'application/json', [proof.headerName]: proof.token }, body: JSON.stringify(body) }) }
  catch { throw new ApiFailure('network') }
  if (!response.ok) {
    let error: unknown
    try { error = await response.json() } catch { error = null }
    const code = isRecord(error) && isRecord(error.error) && typeof error.error.code === 'string' && /^[A-Z0-9_]{1,80}$/.test(error.error.code) ? error.error.code : null
    throw new ApiFailure('http', response.status, code, response.headers.get('X-Request-Id'))
  }
  const id = response.headers.get('X-Export-Id')
  if (!id || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id) || !/^text\/csv(?:;|$)/i.test(response.headers.get('Content-Type') ?? '') || !response.body) throw new ApiFailure('invalid-response')
  const reader = response.body.getReader(); const chunks: Uint8Array[] = []; let length = 0
  try { while (true) { const part = await reader.read(); if (part.done) break; length += part.value.byteLength; if (length > 4 * 1024 * 1024) { void reader.cancel(); throw new ApiFailure('invalid-response') } chunks.push(part.value) } }
  catch (value) { if (value instanceof ApiFailure) throw value; throw new ApiFailure('network') }
  const bytes = new Uint8Array(length); let offset = 0
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength }
  try { if (!new TextDecoder('utf-8', { fatal: true }).decode(bytes).startsWith(auditCsvHeader)) throw new Error('Invalid CSV header') } catch { throw new ApiFailure('invalid-response') }
  return { id, blob: new Blob([bytes.buffer], { type: 'text/csv;charset=UTF-8' }) }
}
