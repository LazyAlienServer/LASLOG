import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { withExecution } from './game-execution'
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
