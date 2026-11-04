import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { profileEtag } from './profile'
import { decodeServerDetail, normalizeServerText } from './servers'
import type { ServerDetail } from './servers'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface AvailableServers { qualificationOwnerAvailable: boolean, items: { serverId: string, name: string, revision: string }[] }
export interface RuleAcceptance { serverId: string, rulesId: string | null, rulesVersion: string, acceptedAt: string | null }
export interface CheckedServerRules { preview: ServerDetail, acceptance: RuleAcceptance }
export function decodeAvailableServers(value: unknown): AvailableServers {
  if (!isRecord(value) || typeof value.qualificationOwnerAvailable !== 'boolean' || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid participant list')
  const items = value.items.map((row) => {
    if (!isRecord(row) || typeof row.serverId !== 'string' || !uuid.test(row.serverId) || typeof row.name !== 'string' || normalizeServerText(row.name, 64, true, false) !== row.name || !revision(row.revision)) throw new Error('Invalid participant server')
    return { serverId: row.serverId, name: row.name, revision: row.revision }
  })
  if (new Set(items.map(row => row.serverId)).size !== items.length) throw new Error('Duplicate participant server')
  return { qualificationOwnerAvailable: value.qualificationOwnerAvailable, items }
}
export function decodeRuleAcceptance(value: unknown): RuleAcceptance {
  if (!isRecord(value) || typeof value.serverId !== 'string' || !uuid.test(value.serverId) || !revision(value.rulesVersion) || !(value.rulesId === null || (typeof value.rulesId === 'string' && uuid.test(value.rulesId))) || ((value.rulesVersion === '0') !== (value.rulesId === null)) || (value.acceptedAt !== null && !instant(value.acceptedAt)) || (value.rulesId === null && value.acceptedAt !== null)) throw new Error('Invalid rule acknowledgement')
  return { serverId: value.serverId, rulesId: value.rulesId as string | null, rulesVersion: value.rulesVersion, acceptedAt: value.acceptedAt as string | null }
}
function path(id: string) { if (!uuid.test(id)) throw new Error('Invalid server reference'); return `/api/v1/servers/${id}` }
export function fetchAvailableServers() { return requestJson('/api/v1/servers/available', decodeEnvelope(decodeAvailableServers)) }
export async function inspectServerRules(id: string): Promise<CheckedServerRules> {
  const base = path(id)
  const preview = await requestJson(`${base}/preview`, decodeServerDetail)
  const acceptance = await requestJson(`${base}/rule-acceptance`, decodeEnvelope(decodeRuleAcceptance))
  if (preview.serverId !== id || preview.state !== 'ACTIVE' || acceptance.serverId !== id || preview.rulesVersion !== acceptance.rulesVersion) throw new Error('Server rules changed during inspection')
  return { preview, acceptance }
}
export async function acceptServerRules(checked: CheckedServerRules) {
  const { preview, acceptance } = checked
  if (preview.serverId !== acceptance.serverId || preview.rulesVersion !== acceptance.rulesVersion || acceptance.rulesId === null || preview.rules === null || preview.state !== 'ACTIVE') throw new Error('Unconfirmed current rules')
  return requestJson(`${path(preview.serverId)}/rule-acceptance`, decodeEnvelope((value) => {
    const result = decodeRuleAcceptance(value)
    if (result.serverId !== preview.serverId || result.rulesId !== acceptance.rulesId || result.rulesVersion !== preview.rulesVersion || result.acceptedAt === null) throw new Error('Wrong acknowledged rules')
    return result
  }), { method: 'POST', body: { rulesId: acceptance.rulesId, rulesVersion: acceptance.rulesVersion, confirmed: true }, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(preview.revision) } })
}
