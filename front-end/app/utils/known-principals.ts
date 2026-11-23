import { decodeEnvelope, isRecord, requestJson } from './api'
import { protectedCursor, protectedPageQuery } from './protected-page'
import { normalizeProfileText } from './profile'
export interface KnownPrincipal { principalId: string, displayName: string | null }
export interface KnownPrincipals { items: KnownPrincipal[], nextCursor: string | null }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export function decodeKnownPrincipals(value: unknown): KnownPrincipals {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid known-principal page')
  const items = value.items.map((row): KnownPrincipal => {
    if (!isRecord(row) || typeof row.principalId !== 'string' || !uuid.test(row.principalId) || (row.displayName !== null && (typeof row.displayName !== 'string' || normalizeProfileText(row.displayName, 64, false) !== row.displayName))) throw new Error('Invalid local principal projection')
    return { principalId: row.principalId, displayName: row.displayName as string | null }
  })
  if (items.some((row, index) => index > 0 && row.principalId <= items[index - 1]!.principalId)) throw new Error('Invalid known-principal order')
  return { items, nextCursor: protectedCursor(value.nextCursor) }
}
export function fetchEntitlementPrincipals(server: string, cursor: string | null = null) {
  if (!uuid.test(server)) throw new Error('Invalid picker server')
  return requestJson(`/api/v1/servers/${server}/entitlements/targets${protectedPageQuery(cursor, 20)}`, decodeEnvelope(decodeKnownPrincipals))
}
