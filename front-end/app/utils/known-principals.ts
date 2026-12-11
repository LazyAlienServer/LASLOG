import { decodeEnvelope, isRecord, requestJson } from './api'
import { protectedCursor, protectedPageQuery } from './protected-page'
import { normalizeProfileText } from './profile'
export interface KnownPrincipal { principalId: string, displayName: string | null, handle: string | null, hasAvatar: boolean, kind: 'MEMBER' | 'VISITOR' | 'UNENTERED' | 'DELETED_USER' }
export interface KnownPrincipals { items: KnownPrincipal[], nextCursor: string | null }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const canonicalPeopleHandle = /^[a-z0-9]+(?:[-_][a-z0-9]+)*$/
export function isPeopleHandle(value: unknown): value is string {
  return typeof value === 'string' && value.length >= 3 && value.length <= 32 && canonicalPeopleHandle.test(value)
}
export function decodeKnownPrincipal(row: unknown): KnownPrincipal {
  if (!isRecord(row) || typeof row.principalId !== 'string' || !uuid.test(row.principalId)
    || (row.displayName !== null && (typeof row.displayName !== 'string' || normalizeProfileText(row.displayName, 64, false) !== row.displayName))
    || (row.handle !== null && !isPeopleHandle(row.handle)) || typeof row.hasAvatar !== 'boolean'
    || (row.kind !== 'MEMBER' && row.kind !== 'VISITOR' && row.kind !== 'UNENTERED' && row.kind !== 'DELETED_USER')) throw new Error('Invalid local principal projection')
  return { principalId: row.principalId, displayName: row.displayName, handle: row.handle, hasAvatar: row.hasAvatar, kind: row.kind }
}
export function decodeScopedPerson(value: unknown, principal: string) {
  if (value === null) return null
  const person = decodeKnownPrincipal(value)
  if (person.principalId !== principal) throw new Error('Wrong summary principal')
  return person
}
export function personName(person: { displayName: string | null, handle: string | null, kind?: KnownPrincipal['kind'] } | null) {
  if (!person) return '人员资料不可用'
  if (person.kind === 'DELETED_USER') return '已删除用户'
  return person.displayName ?? (person.handle ? `@${person.handle}` : '未命名用户')
}
export function peopleSearchQuery(cursor: string | null, q: string) {
  return `${protectedPageQuery(cursor, 20)}${q ? `&q=${encodeURIComponent(q)}` : ''}`
}
export function decodeKnownPrincipals(value: unknown): KnownPrincipals {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid known-principal page')
  const items = value.items.map(decodeKnownPrincipal)
  if (items.some((row, index) => index > 0 && row.principalId <= items[index - 1]!.principalId)) throw new Error('Invalid known-principal order')
  return { items, nextCursor: protectedCursor(value.nextCursor) }
}
export function fetchEntitlementPrincipals(server: string, cursor: string | null = null, q = '') {
  if (!uuid.test(server)) throw new Error('Invalid picker server')
  return requestJson(`/api/v1/servers/${server}/entitlements/targets${peopleSearchQuery(cursor, q)}`, decodeEnvelope(decodeKnownPrincipals))
}
