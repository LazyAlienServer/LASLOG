import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export interface Administrator { principalId: string, issuer: string, subject: string, active: boolean, member: boolean, suspended: boolean, usable: boolean }
export interface AdministratorOverview { revision: string, administrators: Administrator[] }
export interface AdministratorTarget { revision: string, target: Administrator }
export function decodeAdministrator(value: unknown): Administrator {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || typeof value.subject !== 'string' || !uuid.test(value.subject)
    || typeof value.issuer !== 'string' || !value.issuer.startsWith('https://')
    || !['active', 'member', 'suspended', 'usable'].every(key => typeof value[key] === 'boolean')
    || (value.usable && (!value.active || !value.member || value.suspended))) throw new Error('Invalid administrator state')
  return { principalId: value.principalId, issuer: value.issuer, subject: value.subject, active: value.active as boolean, member: value.member as boolean, suspended: value.suspended as boolean, usable: value.usable as boolean }
}
export function decodeAdministratorOverview(value: unknown): AdministratorOverview {
  if (!isRecord(value) || !revision(value.revision) || !Array.isArray(value.administrators) || value.administrators.length > 100) throw new Error('Invalid administrator overview')
  return { revision: value.revision, administrators: value.administrators.map(decodeAdministrator) }
}
export function decodeAdministratorTarget(value: unknown): AdministratorTarget {
  if (!isRecord(value) || !revision(value.revision)) throw new Error('Invalid target revision')
  return { revision: value.revision, target: decodeAdministrator(value.target) }
}
export function decodeAdministratorChange(value: unknown) {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || !revision(value.revision)
    || typeof value.active !== 'boolean' || typeof value.changed !== 'boolean') throw new Error('Invalid administrator change')
  return { principalId: value.principalId, active: value.active, changed: value.changed, revision: value.revision }
}
function reference(value: string) { if (!uuid.test(value)) throw new Error('Invalid profile reference'); return value }
export function fetchAdministrators() { return requestJson('/api/v1/admin/administrators', decodeEnvelope(decodeAdministratorOverview)) }
export function fetchAdministratorTarget(id: string) { return requestJson(`/api/v1/admin/administrators/targets/${reference(id)}`, decodeEnvelope(decodeAdministratorTarget)) }
export async function changeAdministrator(id: string, active: boolean, reason: string, expectedRevision: string) {
  return requestJson(`/api/v1/admin/administrators/${reference(id)}/assignment`, decodeEnvelope(decodeAdministratorChange), {
    method: 'POST', body: { active, reason, confirmed: true, expectedRevision }, csrf: await fetchProof(),
  })
}
