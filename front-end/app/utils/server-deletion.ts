import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { lifecycleReason } from './server-lifecycle'
import { reasonExpired, retainedText } from './business-text'
const uuid = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value)
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export type DeletionAction = 'REQUEST' | 'CANCEL' | 'HOLD' | 'UNHOLD'
export interface ServerDeletion { serverId: string, serverRevision: string | null, serverState: 'ACTIVE' | 'ARCHIVED' | null, requestId: string | null, state: 'NONE' | 'WAITING' | 'HELD' | 'CANCELLED' | 'EXECUTING' | 'DELETED', revision: string, requestedAt: string | null, dueAt: string | null, irreversibleAt: string | null, emailStatus: 'CHANNEL_UNAVAILABLE' }
export interface DeletionHistory { eventId: string, serverId: string, requestId: string, actorId: string, action: DeletionAction, reason: string | null, occurredAt: string, retainUntil: string, reasonExpired?: boolean }
export function decodeDeletionHistory(value: unknown): DeletionHistory[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid deletion history')
  return value.map((row) => {
    if (!isRecord(row) || !uuid(row.eventId) || !uuid(row.serverId) || !uuid(row.requestId) || !uuid(row.actorId) || !['REQUEST', 'CANCEL', 'HOLD', 'UNHOLD'].includes(String(row.action)) || !instant(row.occurredAt) || !instant(row.retainUntil) || Date.parse(row.retainUntil) <= Date.parse(row.occurredAt)) throw new Error('Invalid deletion history row')
    const expired = reasonExpired(row.reasonExpired)
    return { eventId: row.eventId, serverId: row.serverId, requestId: row.requestId, actorId: row.actorId, action: row.action, reason: retainedText(row.reason, expired, 512), occurredAt: row.occurredAt, retainUntil: row.retainUntil, ...(row.reasonExpired === undefined ? {} : { reasonExpired: expired }) } as DeletionHistory
  })
}
export function fetchDeletionHistory(server: string) { if (!uuid(server)) throw new Error('Invalid server reference'); return requestJson(`/api/v1/servers/${server}/deletion-history`, decodeEnvelope((value) => { const rows = decodeDeletionHistory(value); if (rows.some(row => row.serverId !== server)) throw new Error('Mismatched history scope'); return rows })) }
export function decodeServerDeletion(value: unknown): ServerDeletion {
  if (!isRecord(value) || !uuid(value.serverId) || !revision(value.revision) || !(value.serverRevision === null || revision(value.serverRevision)) || !['ACTIVE', 'ARCHIVED', null].includes(value.serverState as never)
    || !['NONE', 'WAITING', 'HELD', 'CANCELLED', 'EXECUTING', 'DELETED'].includes(String(value.state)) || value.emailStatus !== 'CHANNEL_UNAVAILABLE'
    || (['NONE', 'DELETED'].includes(String(value.state)) ? value.requestId !== null || value.revision !== '0' || value.requestedAt !== null || value.dueAt !== null : !uuid(value.requestId) || !instant(value.requestedAt) || !instant(value.dueAt) || Date.parse(value.dueAt) - Date.parse(value.requestedAt) !== 30 * 86400000)
    || (['EXECUTING', 'DELETED'].includes(String(value.state)) ? !instant(value.irreversibleAt) : value.irreversibleAt !== null)
    || (value.state !== 'DELETED' && (value.serverRevision === null || value.serverState === null))) throw new Error('Invalid server deletion snapshot')
  if (value.state === 'DELETED' && (value.serverRevision !== null || value.serverState !== null)) throw new Error('Deleted server must expose only tombstone metadata')
  return { serverId: value.serverId, serverRevision: value.serverRevision, serverState: value.serverState, requestId: value.requestId, state: value.state, revision: value.revision, requestedAt: value.requestedAt, dueAt: value.dueAt, irreversibleAt: value.irreversibleAt, emailStatus: value.emailStatus } as ServerDeletion
}
export function deletionActions(value: ServerDeletion): DeletionAction[] {
  if (value.serverState !== 'ARCHIVED') return []
  if (value.state === 'NONE' || value.state === 'CANCELLED') return ['REQUEST']
  if (value.state === 'WAITING') return ['CANCEL', 'HOLD']
  if (value.state === 'HELD') return ['CANCEL', 'UNHOLD']
  return []
}
export function fetchServerDeletion(server: string) { if (!uuid(server)) throw new Error('Invalid server reference'); return requestJson(`/api/v1/servers/${server}/deletion`, decodeEnvelope(decodeServerDeletion)) }
export async function changeServerDeletion(checked: ServerDeletion, action: DeletionAction, reason: string) {
  if (!deletionActions(checked).includes(action) || !checked.serverRevision) throw new Error('Uninspected deletion command')
  return requestJson(`/api/v1/servers/${checked.serverId}/deletion`, decodeEnvelope(decodeServerDeletion), { method: 'POST', body: { serverId: checked.serverId, action, requestId: checked.requestId, expectedRequestRevision: checked.revision, reason: lifecycleReason(reason), confirmed: true }, headers: { 'If-Match': `"v${checked.serverRevision}"` }, csrf: await fetchProof() })
}
export const deletionActionLabel: Record<DeletionAction, string> = { REQUEST: '申请永久删除（等待30天）', CANCEL: '取消待执行删除', HOLD: '暂缓删除执行', UNHOLD: '解除暂缓（保留原截止）' }
