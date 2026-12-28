import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { withExecution } from './game-execution'
import { profileEtag } from './profile'
import { normalizeServerText } from './servers'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export interface GatewaySummary { gatewayId: string, name: string, state: 'ACTIVE' | 'REVOKED', revision: string, serverIds: string[] }
export function fetchGateways() {
  return requestJson('/api/v1/admin/gateways', decodeEnvelope((value): GatewaySummary[] => {
    if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid gateway list')
    const rows = value.map((row): GatewaySummary => {
      if (!isRecord(row) || typeof row.gatewayId !== 'string' || !uuid.test(row.gatewayId) || typeof row.name !== 'string' || !['ACTIVE', 'REVOKED'].includes(String(row.state)) || typeof row.revision !== 'string' || !/^(0|[1-9][0-9]{0,18})$/.test(row.revision) || BigInt(row.revision) > 9223372036854775807n || !Array.isArray(row.serverIds) || row.serverIds.some(id => typeof id !== 'string' || !uuid.test(id))) throw new Error('Invalid gateway')
      return { gatewayId: row.gatewayId, name: row.name, state: row.state as GatewaySummary['state'], revision: row.revision, serverIds: row.serverIds as string[] }
    })
    if (new Set(rows.map(row => row.gatewayId)).size !== rows.length) throw new Error('Duplicate gateway')
    return rows
  }))
}
export interface GatewayEndpoint { endpointId: string, serverName: string, address: string, port: number, present: boolean, revision: string, serverId: string | null }
function decodeEndpoint(value: unknown): GatewayEndpoint {
  if (!isRecord(value) || typeof value.endpointId !== 'string' || !uuid.test(value.endpointId) || typeof value.serverName !== 'string' || !/^[A-Za-z0-9_-]{1,64}$/.test(value.serverName) || typeof value.address !== 'string' || !/^[A-Za-z0-9._:%-]{1,255}$/.test(value.address) || typeof value.port !== 'number' || !Number.isInteger(value.port) || value.port < 1 || value.port > 65535 || typeof value.present !== 'boolean' || typeof value.revision !== 'string' || !/^(0|[1-9][0-9]{0,18})$/.test(value.revision) || BigInt(value.revision) > 9223372036854775807n || (value.serverId !== null && (typeof value.serverId !== 'string' || !uuid.test(value.serverId)))) throw new Error('Invalid endpoint')
  return { endpointId: value.endpointId, serverName: value.serverName, address: value.address, port: value.port, present: value.present, revision: value.revision, serverId: value.serverId as string | null }
}
export function fetchGatewayEndpoints(gateway: string) {
  if (!uuid.test(gateway)) throw new Error('Invalid gateway')
  return requestJson(`/api/v1/admin/gateways/${gateway}/endpoints`, decodeEnvelope((value) => {
    if (!isRecord(value) || !Array.isArray(value.endpoints) || value.endpoints.length > 100) throw new Error('Invalid inventory')
    const rows = value.endpoints.map(decodeEndpoint)
    if (new Set(rows.map(row => row.serverName)).size !== rows.length || new Set(rows.map(row => row.endpointId)).size !== rows.length) throw new Error('Duplicate endpoint')
    return rows
  }))
}
export async function bindGatewayEndpoint(gateway: string, endpoint: GatewayEndpoint, serverId: string | null, reason: string) {
  if (!uuid.test(gateway) || (serverId !== null && !uuid.test(serverId))) throw new Error('Invalid reference')
  return requestJson(`/api/v1/admin/gateways/${gateway}/endpoints/${endpoint.serverName}/binding`, decodeEnvelope(withExecution(decodeEndpoint)), { method: 'PUT', csrf: await fetchProof(), headers: { 'If-Match': `"v${endpoint.revision}"` }, body: { serverId, reason, confirmed: true } })
}
export async function createGateway(name: string, reason: string, key: string) {
  return requestJson('/api/v1/admin/gateways', decodeEnvelope((value) => {
    if (!isRecord(value) || typeof value.gatewayId !== 'string' || !uuid.test(value.gatewayId) || typeof value.repeated !== 'boolean' || (value.repeated ? value.credential !== null : typeof value.credential !== 'string' || !new RegExp(`^${value.gatewayId}\\.[A-Za-z0-9_-]{43}$`).test(value.credential))) throw new Error('Invalid gateway issuance')
    return { gatewayId: value.gatewayId, credential: value.credential as string | null, repeated: value.repeated }
  }), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key }, body: { name, reason, confirmed: true } })
}

export interface GatewayDetail extends GatewaySummary { credentialGeneration: string }
export interface GatewayIssued { gatewayId: string, revision: string, credentialGeneration: string, credential: string | null, repeated: boolean }
const decimal = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n

export interface ServerGatewayBindings {
  items: { gatewayId: string, gatewayName: string, endpointName: string, present: boolean, revision: string }[]
  hasMore: boolean
}

export function fetchServerGatewayBindings(serverId: string): Promise<ServerGatewayBindings> {
  if (!uuid.test(serverId)) throw new Error('Invalid business server')
  return requestJson(`/api/v1/admin/servers/${serverId}/gateway-bindings`, decodeEnvelope((value) => {
    if (!isRecord(value) || value.serverId !== serverId || !Array.isArray(value.items) || value.items.length > 100
      || typeof value.hasMore !== 'boolean' || (value.hasMore && value.items.length !== 100)) throw new Error('Invalid server binding summary')
    const items = value.items.map((row) => {
      if (!isRecord(row) || typeof row.gatewayId !== 'string' || !uuid.test(row.gatewayId)
        || typeof row.gatewayName !== 'string' || normalizeServerText(row.gatewayName, 64, true, false) !== row.gatewayName
        || typeof row.endpointName !== 'string' || !/^[A-Za-z0-9_-]{1,64}$/.test(row.endpointName)
        || typeof row.present !== 'boolean' || !decimal(row.revision)) throw new Error('Invalid server binding')
      return { gatewayId: row.gatewayId, gatewayName: row.gatewayName, endpointName: row.endpointName, present: row.present, revision: row.revision }
    })
    if (new Set(items.map(row => `${row.gatewayId}:${row.endpointName}`)).size !== items.length) throw new Error('Duplicate server binding')
    return { items, hasMore: value.hasMore }
  }))
}

function gatewayPath(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid gateway')
  return `/api/v1/admin/gateways/${id}`
}

export function fetchGatewayDetail(id: string) {
  return requestJson(gatewayPath(id), (value, response): GatewayDetail => {
    if (!isRecord(value) || value.gatewayId !== id || typeof value.name !== 'string' || normalizeServerText(value.name, 64, true, false) !== value.name || (value.state !== 'ACTIVE' && value.state !== 'REVOKED') || !decimal(value.revision) || !decimal(value.credentialGeneration) || value.credentialGeneration === '0' || !Array.isArray(value.serverIds) || value.serverIds.length > 100 || value.serverIds.some(server => typeof server !== 'string' || !uuid.test(server)) || new Set(value.serverIds).size !== value.serverIds.length || (value.state === 'REVOKED' && value.serverIds.length) || response?.headers.get('ETag') !== profileEtag(value.revision)) throw new Error('Invalid current gateway detail')
    return { gatewayId: id, name: value.name, state: value.state, revision: value.revision, credentialGeneration: value.credentialGeneration, serverIds: value.serverIds as string[] }
  })
}

async function changeGatewayCredential(checked: GatewayDetail, action: 'ROTATE' | 'REVOKE', reason: string, key: string) {
  const path = gatewayPath(checked.gatewayId)
  if (checked.state !== 'ACTIVE' || !decimal(checked.credentialGeneration) || checked.credentialGeneration === '0') throw new Error('Invalid gateway inspection')
  const expected = profileEtag(checked.revision)
  const rotate = action === 'ROTATE'
  const body = { reason: normalizeServerText(reason, 512, true, false)!, confirmed: true }
  return requestJson(`${path}/${rotate ? 'credentials/rotate' : 'revoke'}`, decodeEnvelope(withExecution((value): GatewayIssued => {
    if (!isRecord(value) || value.gatewayId !== checked.gatewayId || !decimal(value.revision) || BigInt(value.revision) !== BigInt(checked.revision) + 1n || !decimal(value.credentialGeneration) || BigInt(value.credentialGeneration) !== BigInt(checked.credentialGeneration) + (rotate ? 1n : 0n) || typeof value.repeated !== 'boolean') throw new Error('Invalid gateway mutation receipt')
    if (!rotate || value.repeated) {
      if (value.credential !== null) throw new Error('Unexpected replay or revoke secret')
    }
    else if (typeof value.credential !== 'string' || !new RegExp(`^${checked.gatewayId}\\.[A-Za-z0-9_-]{43}$`).test(value.credential)) throw new Error('Invalid replacement credential')
    return { gatewayId: checked.gatewayId, revision: value.revision, credentialGeneration: value.credentialGeneration, credential: value.credential as string | null, repeated: value.repeated }
  })), { method: 'POST', csrf: await fetchProof(), headers: { 'If-Match': expected, 'Idempotency-Key': key }, body })
}

export function rotateGatewayCredential(checked: GatewayDetail, reason: string, key: string) { return changeGatewayCredential(checked, 'ROTATE', reason, key) }
export function revokeGateway(checked: GatewayDetail, reason: string, key: string) { return changeGatewayCredential(checked, 'REVOKE', reason, key) }
