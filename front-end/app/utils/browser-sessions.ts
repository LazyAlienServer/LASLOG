import { decodeEnvelope, isRecord, requestJson } from './api'
import type { CsrfProof } from './api'
export interface BrowserSession { sessionRef: string, current: boolean, persistent: boolean, revision: string, createdAt: string, idleExpiresAt: string, absoluteExpiresAt: string }
export interface BrowserSessions { observedAt: string, currentSession: BrowserSession, items: BrowserSession[], nextCursor: string | null }
export interface BrowserSessionEndCommand { checked: Pick<BrowserSession, 'sessionRef' | 'current' | 'revision' | 'createdAt'>, key: string }
export interface BrowserSessionEnded { sessionRef: string, current: boolean, revision: string, endedAt: string, repeated: boolean, localState: 'ENDED', remoteTokenCleanup: 'NOT_ASSERTED' }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export const securityInstant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export const securityTimeKey = (value: string) => value.slice(0, 19) + value.slice(19, -1).replace('.', '').padEnd(6, '0')
export function securityCursor(value: unknown): string | null {
  if (value === null) return null
  if (typeof value !== 'string' || !/^[A-Za-z0-9_-]{1,2048}$/.test(value)) throw new Error('Invalid security continuation')
  return value
}
export function securityPageQuery(cursor: string | null, limit: number) {
  if (!Number.isInteger(limit) || limit < 1 || limit > 100) throw new Error('Invalid page size')
  const checked = securityCursor(cursor)
  return `?limit=${limit}${checked === null ? '' : `&cursor=${encodeURIComponent(checked)}`}`
}
function decodeBrowserSession(value: unknown, current: boolean, observedAt: string): BrowserSession {
  if (!isRecord(value) || typeof value.sessionRef !== 'string' || !uuid.test(value.sessionRef) || value.current !== current || typeof value.persistent !== 'boolean' || !revision(value.revision) || !securityInstant(value.createdAt) || !securityInstant(value.idleExpiresAt) || !securityInstant(value.absoluteExpiresAt) || securityTimeKey(value.createdAt) > securityTimeKey(observedAt) || securityTimeKey(value.idleExpiresAt) <= securityTimeKey(observedAt) || securityTimeKey(value.idleExpiresAt) > securityTimeKey(value.absoluteExpiresAt)) throw new Error('Invalid usable browser login')
  return { sessionRef: value.sessionRef, current, persistent: value.persistent, revision: value.revision, createdAt: value.createdAt, idleExpiresAt: value.idleExpiresAt, absoluteExpiresAt: value.absoluteExpiresAt }
}
export function decodeBrowserSessions(value: unknown): BrowserSessions {
  if (!isRecord(value) || !securityInstant(value.observedAt) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid browser inventory')
  const observedAt = value.observedAt; const currentSession = decodeBrowserSession(value.currentSession, true, observedAt)
  const items = value.items.map(row => decodeBrowserSession(row, false, observedAt))
  if (new Set([currentSession.sessionRef, ...items.map(row => row.sessionRef)]).size !== items.length + 1 || items.some((row, index) => index > 0 && (securityTimeKey(row.createdAt) > securityTimeKey(items[index - 1]!.createdAt) || (securityTimeKey(row.createdAt) === securityTimeKey(items[index - 1]!.createdAt) && row.sessionRef >= items[index - 1]!.sessionRef)))) throw new Error('Invalid browser inventory order')
  return { observedAt, currentSession, items, nextCursor: securityCursor(value.nextCursor) }
}
export function fetchBrowserSessions(cursor: string | null = null, limit = 20) { return requestJson(`/api/v1/me/browser-sessions${securityPageQuery(cursor, limit)}`, decodeEnvelope(decodeBrowserSessions)) }
export async function fetchCurrentBrowserSessionRef() { return (await fetchBrowserSessions(null, 1)).currentSession.sessionRef }
export function endBrowserSession({ checked, key }: BrowserSessionEndCommand, csrf: CsrfProof): Promise<BrowserSessionEnded> {
  if (!uuid.test(checked.sessionRef) || !revision(checked.revision) || typeof checked.current !== 'boolean') throw new Error('Invalid browser login inspection')
  return requestJson(`/api/v1/me/browser-sessions/${checked.sessionRef}/end`, decodeEnvelope((value): BrowserSessionEnded => {
    if (!isRecord(value) || value.sessionRef !== checked.sessionRef || value.current !== checked.current || !revision(value.revision) || BigInt(value.revision) !== BigInt(checked.revision) + 1n || !securityInstant(value.endedAt) || securityTimeKey(value.endedAt) < securityTimeKey(checked.createdAt) || typeof value.repeated !== 'boolean' || value.localState !== 'ENDED' || value.remoteTokenCleanup !== 'NOT_ASSERTED') throw new Error('Invalid local end receipt')
    return { sessionRef: checked.sessionRef, current: checked.current, revision: value.revision, endedAt: value.endedAt, repeated: value.repeated, localState: 'ENDED', remoteTokenCleanup: 'NOT_ASSERTED' }
  }), { method: 'POST', csrf, headers: { 'Idempotency-Key': key }, body: { confirmed: true, expectedRevision: checked.revision } })
}
export function securityLocalTime(instant: string) { return new Date(instant).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'long' }) }
