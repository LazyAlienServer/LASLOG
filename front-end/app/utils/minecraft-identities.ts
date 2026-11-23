import { decodeEnvelope, isRecord, requestJson } from './api'
import { securityCursor, securityInstant, securityPageQuery, securityTimeKey } from './browser-sessions'
export interface MinecraftIdentity { mode: 'PREMIUM' | 'OFFLINE', identityUuid: string, linkedAt: string }
export interface MinecraftIdentities { observedAt: string, account: { serviceAccess: 'ALLOWED', relationship: 'MEMBER' | 'VISITOR', platformAccess: 'ACTIVE' }, items: MinecraftIdentity[], nextCursor: string | null }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export function decodeMinecraftIdentities(value: unknown): MinecraftIdentities {
  if (!isRecord(value) || !securityInstant(value.observedAt) || !isRecord(value.account) || value.account.serviceAccess !== 'ALLOWED' || value.account.platformAccess !== 'ACTIVE' || !['MEMBER', 'VISITOR'].includes(String(value.account.relationship)) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid own identity overview')
  const observedAt = value.observedAt
  const items = value.items.map((row): MinecraftIdentity => {
    if (!isRecord(row) || !['PREMIUM', 'OFFLINE'].includes(String(row.mode)) || typeof row.identityUuid !== 'string' || !uuid.test(row.identityUuid) || !securityInstant(row.linkedAt) || securityTimeKey(row.linkedAt) > securityTimeKey(observedAt)) throw new Error('Invalid own identity')
    return { mode: row.mode as MinecraftIdentity['mode'], identityUuid: row.identityUuid, linkedAt: row.linkedAt }
  })
  if (new Set(items.map(row => `${row.mode}:${row.identityUuid}`)).size !== items.length || items.some((row, index) => index > 0 && securityTimeKey(row.linkedAt) > securityTimeKey(items[index - 1]!.linkedAt))) throw new Error('Invalid identity page order')
  return { observedAt, account: { serviceAccess: 'ALLOWED', relationship: value.account.relationship as 'MEMBER' | 'VISITOR', platformAccess: 'ACTIVE' }, items, nextCursor: securityCursor(value.nextCursor) }
}
export function fetchMinecraftIdentities(cursor: string | null = null, limit = 20) { return requestJson(`/api/v1/me/minecraft-identities${securityPageQuery(cursor, limit)}`, decodeEnvelope(decodeMinecraftIdentities)) }
