import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { profileEtag } from './profile'
import { normalizeServerText } from './servers'
import type { ServerDetail } from './servers'
import { reasonExpired, retainedText } from './business-text'
import { withExecution } from './game-execution'
import type { ExecutionState } from './game-execution'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const count = (value: unknown): value is number => Number.isInteger(value) && Number(value) >= 0 && Number(value) <= 1000
export interface LifecycleResult { serverId: string, state: 'ACTIVE' | 'ARCHIVED', intake: 'OPEN' | 'PAUSED', revision: string, changed: boolean, closedApplications: number, emailStatus: 'CHANNEL_UNAVAILABLE', executionState?: ExecutionState }
export interface LifecycleHistory { eventId: string, action: 'ARCHIVE' | 'RESTORE', actorPrincipalId: string, reason: string | null, revision: string, closedApplications: number, emailStatus: 'CHANNEL_UNAVAILABLE', occurredAt: string, reasonExpired?: boolean }
export function lifecycleReason(value: string) { if (value.length > 512) throw new Error('Reason too long'); return normalizeServerText(value, 512, true, false)! }
export function decodeLifecycleResult(value: unknown): LifecycleResult {
  if (!isRecord(value) || typeof value.serverId !== 'string' || !uuid.test(value.serverId) || !['ACTIVE', 'ARCHIVED'].includes(String(value.state)) || !['OPEN', 'PAUSED'].includes(String(value.intake)) || !version(value.revision) || typeof value.changed !== 'boolean' || !count(value.closedApplications) || value.emailStatus !== 'CHANNEL_UNAVAILABLE' || ((value.state === 'ARCHIVED' || value.changed) && value.intake !== 'PAUSED') || ((!value.changed || value.state === 'ACTIVE') && value.closedApplications !== 0)) throw new Error('Invalid lifecycle result')
  return { serverId: value.serverId, state: value.state as LifecycleResult['state'], intake: value.intake as LifecycleResult['intake'], revision: value.revision, changed: value.changed, closedApplications: value.closedApplications, emailStatus: 'CHANNEL_UNAVAILABLE' }
}
export function decodeLifecycleHistory(value: unknown): LifecycleHistory[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid lifecycle history')
  const rows = value.map((row): LifecycleHistory => {
    if (!isRecord(row) || typeof row.eventId !== 'string' || !uuid.test(row.eventId) || typeof row.actorPrincipalId !== 'string' || !uuid.test(row.actorPrincipalId) || !['ARCHIVE', 'RESTORE'].includes(String(row.action)) || !version(row.revision) || row.revision === '0' || !count(row.closedApplications) || (row.action === 'RESTORE' && row.closedApplications !== 0) || row.emailStatus !== 'CHANNEL_UNAVAILABLE' || !instant(row.occurredAt)) throw new Error('Invalid lifecycle evidence')
    const expired = reasonExpired(row.reasonExpired)
    return { eventId: row.eventId, action: row.action as LifecycleHistory['action'], actorPrincipalId: row.actorPrincipalId, reason: retainedText(row.reason, expired, 512), revision: row.revision, closedApplications: row.closedApplications, emailStatus: 'CHANNEL_UNAVAILABLE', occurredAt: row.occurredAt, ...(row.reasonExpired === undefined ? {} : { reasonExpired: expired }) }
  })
  if (new Set(rows.map(row => row.eventId)).size !== rows.length || rows.some((row, index) => index > 0 && BigInt(row.revision) >= BigInt(rows[index - 1]!.revision))) throw new Error('Invalid lifecycle history order')
  return rows
}
function path(server: string) { if (!uuid.test(server)) throw new Error('Invalid server'); return `/api/v1/servers/${server}` }
export function fetchLifecycleHistory(server: string) { return requestJson(`${path(server)}/lifecycle-history`, decodeEnvelope(decodeLifecycleHistory)) }
export async function changeServerLifecycle(checked: ServerDetail, action: 'ARCHIVE' | 'RESTORE', reason: string) {
  const body = { reason: lifecycleReason(reason), confirmed: true }
  return requestJson(`${path(checked.serverId)}/${action === 'ARCHIVE' ? 'archive' : 'restore'}`, decodeEnvelope(withExecution((value) => { const result = decodeLifecycleResult(value); if (result.serverId !== checked.serverId || result.state !== (action === 'ARCHIVE' ? 'ARCHIVED' : 'ACTIVE') || BigInt(result.revision) !== BigInt(checked.revision) + (result.changed ? 1n : 0n)) throw new Error('Unconfirmed lifecycle change'); return result })), { method: 'POST', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}
