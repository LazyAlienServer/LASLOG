import { decodeEnvelope, isRecord, requestJson } from './api'
import { protectedCursor, pageInstant, protectedPageQuery, pageTimeKey } from './protected-page'
export interface MinecraftConnection { connectionId: string, mode: 'PREMIUM' | 'OFFLINE', minecraftUuid: string, exactName: string, state: 'IDENTITY_CONFIRMED' | 'ENDED', stateVersion: string, createdAt: string, confirmedAt: string, expiresAt: string, endedAt: string | null, physicalState: 'UNKNOWN' | 'PHYSICAL_CLOSED', physicalClosedAt: string | null, serverId?: string, lastAllowedAt?: string }
export interface MinecraftConnectionPage { items: MinecraftConnection[], nextCursor: string | null }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export function decodeMinecraftConnection(value: unknown, server?: string): MinecraftConnection {
  if (!isRecord(value) || typeof value.connectionId !== 'string' || !uuid.test(value.connectionId) || !['PREMIUM', 'OFFLINE'].includes(String(value.mode)) || typeof value.minecraftUuid !== 'string' || !uuid.test(value.minecraftUuid) || typeof value.exactName !== 'string' || !/^[A-Za-z0-9_]{1,16}$/.test(value.exactName) || !['IDENTITY_CONFIRMED', 'ENDED'].includes(String(value.state)) || !revision(value.stateVersion) || !pageInstant(value.createdAt) || !pageInstant(value.confirmedAt) || !pageInstant(value.expiresAt) || pageTimeKey(value.confirmedAt) < pageTimeKey(value.createdAt) || pageTimeKey(value.expiresAt) <= pageTimeKey(value.createdAt) || (value.endedAt !== null && (!pageInstant(value.endedAt) || pageTimeKey(value.endedAt) < pageTimeKey(value.createdAt))) || ((value.state === 'ENDED') !== (value.endedAt !== null)) || !['UNKNOWN', 'PHYSICAL_CLOSED'].includes(String(value.physicalState)) || (value.physicalState === 'UNKNOWN' ? value.physicalClosedAt !== null : !pageInstant(value.physicalClosedAt))) throw new Error('Invalid retained connection projection')
  if (server === undefined && ('serverId' in value || 'lastAllowedAt' in value)) throw new Error('Unexpected scope in own connection')
  if (server !== undefined && (value.serverId !== server || !pageInstant(value.lastAllowedAt))) throw new Error('Wrong connection server projection')
  return { connectionId: value.connectionId, mode: value.mode as MinecraftConnection['mode'], minecraftUuid: value.minecraftUuid, exactName: value.exactName, state: value.state as MinecraftConnection['state'], stateVersion: value.stateVersion, createdAt: value.createdAt, confirmedAt: value.confirmedAt, expiresAt: value.expiresAt, endedAt: value.endedAt as string | null, physicalState: value.physicalState as MinecraftConnection['physicalState'], physicalClosedAt: value.physicalClosedAt as string | null, ...(server === undefined ? {} : { serverId: server, lastAllowedAt: value.lastAllowedAt as string }) }
}
export function decodeMinecraftConnectionPage(value: unknown, server?: string): MinecraftConnectionPage {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid connection page')
  const items = value.items.map(row => decodeMinecraftConnection(row, server))
  if (new Set(items.map(row => row.connectionId)).size !== items.length || items.some((row, index) => index > 0 && (pageTimeKey(row.createdAt) > pageTimeKey(items[index - 1]!.createdAt) || (pageTimeKey(row.createdAt) === pageTimeKey(items[index - 1]!.createdAt) && row.connectionId >= items[index - 1]!.connectionId)))) throw new Error('Invalid connection page order')
  return { items, nextCursor: protectedCursor(value.nextCursor) }
}
export type ConnectionScope =
  | { kind: 'own' }
  | { kind: 'server' | 'gateway', id: string }

export function connectionPath(scope: ConnectionScope) {
  if (scope.kind === 'own') return '/api/v1/me/minecraft/connections'
  if (!uuid.test(scope.id)) throw new Error('Invalid connection scope')
  return scope.kind === 'server' ? `/api/v1/servers/${scope.id}/connections` : `/api/v1/platform/gateways/${scope.id}/minecraft/connections`
}

export function fetchMinecraftConnections(scope: ConnectionScope, cursor: string | null = null) {
  return requestJson(`${connectionPath(scope)}${protectedPageQuery(cursor, 20)}`, decodeEnvelope((value) => {
    if (scope.kind === 'gateway' && (!isRecord(value) || !Array.isArray(value.items)
      || value.items.some(row => !isRecord(row) || row.gatewayId !== scope.id))) throw new Error('Wrong gateway connection page')
    return decodeMinecraftConnectionPage(value, scope.kind === 'server' ? scope.id : undefined)
  }))
}

export function fetchMinecraftConnection(id: string, scope: ConnectionScope) {
  if (!uuid.test(id)) throw new Error('Invalid connection')
  return requestJson(`${connectionPath(scope)}/${id}`, decodeEnvelope((value) => {
    if (scope.kind === 'gateway' && (!isRecord(value) || value.gatewayId !== scope.id)) throw new Error('Wrong gateway connection')
    const row = decodeMinecraftConnection(value, scope.kind === 'server' ? scope.id : undefined)
    if (row.connectionId !== id) throw new Error('Wrong connection detail')
    return row
  }))
}
