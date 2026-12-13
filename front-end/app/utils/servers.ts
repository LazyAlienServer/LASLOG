import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { profileEtag } from './profile'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface ServerLink { label: string, url: string }
export interface ServerDetail { serverId: string, name: string, summary: string | null, state: 'ACTIVE' | 'ARCHIVED', intake: 'OPEN' | 'PAUSED', revision: string, rulesVersion: string, rules: string | null, links: ServerLink[] }
export interface ManagedServers { platformAdministrator: boolean, items: { serverId: string, name: string, revision: string, source: 'SYSTEM_ROLE' | 'SCOPED_ASSIGNMENT', assignmentExpiresAt: string | null }[] }
export interface ServerRole { assignmentId: string, principalId: string, state: 'ACTIVE' | 'REVOKED' | 'EXPIRED' | 'MEMBERSHIP_REMOVAL', expiresAt: string | null }
export function normalizeServerText(value: string | null, maximum: number, required: boolean, multiline: boolean): string | null {
  if (value === null) { if (required) throw new Error('Required text'); return null }
  if (value.length > maximum * 2 + 128) throw new Error('Text too large')
  for (let index = 0; index < value.length; index++) {
    const code = value.charCodeAt(index)
    if (code >= 0xD800 && code <= 0xDBFF) { const next = value.charCodeAt(++index); if (!(next >= 0xDC00 && next <= 0xDFFF)) throw new Error('Invalid Unicode') }
    else if (code >= 0xDC00 && code <= 0xDFFF) throw new Error('Invalid Unicode')
  }
  if (multiline) value = value.replace(/\r\n?/g, '\n')
  if ([...value].some(char => { const code = char.codePointAt(0)!; return (code <= 31 || (code >= 127 && code <= 159)) && !(multiline && code === 10) })) throw new Error('Invalid control text')
  // Match Java String.strip, including its exclusion of nonbreaking separators.
  value = value.replace(/^[\u0020\u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000\n]+|[\u0020\u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000\n]+$/g, '')
  if ([...value].length > maximum || (required && !value)) throw new Error('Invalid text length')
  return value || null
}
export function safeServerUrl(value: string): string {
  const text = normalizeServerText(value, 2048, true, false)!
  const parsed = new URL(text)
  const authority = text.slice(8).split(/[/?#]/, 1)[0]!
  if (!/^https:\/\//i.test(text) || parsed.protocol !== 'https:' || !parsed.hostname || parsed.username || parsed.password || /[@\s\\]/u.test(authority) || /[^\x21-\x7E]/.test(authority) || /[\s\\]/u.test(text) || /\/(?:\.|\.\.)(?:\/|$)/.test(text.split(/[?#]/, 1)[0]!) || /%(?![0-9a-f]{2})/i.test(text)) throw new Error('Unsafe HTTPS link')
  const ascii = text.replace(/[^\x21-\x7E]/gu, char => encodeURIComponent(char))
  if (ascii.length > 2048) throw new Error('Encoded HTTPS link too long')
  return ascii
}
export function normalizeServerLinks(links: ServerLink[]): ServerLink[] {
  if (links.length > 20) throw new Error('Too many links')
  return links.map(link => ({ label: normalizeServerText(link.label, 64, true, false)!, url: safeServerUrl(link.url) }))
}
export function decodeManagedServers(value: unknown): ManagedServers {
  if (!isRecord(value) || typeof value.platformAdministrator !== 'boolean' || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid managed list')
  const platformAdministrator = value.platformAdministrator
  const items = value.items.map((row): ManagedServers['items'][number] => {
    if (!isRecord(row) || typeof row.serverId !== 'string' || !uuid.test(row.serverId) || typeof row.name !== 'string' || normalizeServerText(row.name, 64, true, false) !== row.name || !revision(row.revision) || row.source !== (platformAdministrator ? 'SYSTEM_ROLE' : 'SCOPED_ASSIGNMENT') || (row.assignmentExpiresAt !== null && !instant(row.assignmentExpiresAt)) || (platformAdministrator && row.assignmentExpiresAt !== null)) throw new Error('Invalid server scope')
    return { serverId: row.serverId, name: row.name, revision: row.revision, source: row.source as 'SYSTEM_ROLE' | 'SCOPED_ASSIGNMENT', assignmentExpiresAt: row.assignmentExpiresAt as string | null }
  })
  if (new Set(items.map(row => row.serverId)).size !== items.length) throw new Error('Duplicate server')
  return { platformAdministrator, items }
}
export function decodeServerDetail(value: unknown, response?: Response): ServerDetail {
  if (!isRecord(value) || typeof value.serverId !== 'string' || !uuid.test(value.serverId) || typeof value.name !== 'string' || !(value.summary === null || typeof value.summary === 'string') || !['ACTIVE', 'ARCHIVED'].includes(String(value.state)) || !['OPEN', 'PAUSED'].includes(String(value.intake)) || !revision(value.revision) || !revision(value.rulesVersion) || !(value.rules === null || typeof value.rules === 'string') || ((value.rulesVersion === '0') !== (value.rules === null)) || (value.intake === 'OPEN' && (value.rules === null || value.state !== 'ACTIVE')) || !Array.isArray(value.links) || value.links.length > 20) throw new Error('Invalid server detail')
  if (normalizeServerText(value.name, 64, true, false) !== value.name || normalizeServerText(value.summary, 500, false, true) !== value.summary || (value.rules !== null && normalizeServerText(value.rules, 10000, true, true) !== value.rules) || (response && response.headers.get('ETag') !== profileEtag(value.revision))) throw new Error('Invalid canonical server or ETag')
  const links = value.links.map((row) => { if (!isRecord(row) || typeof row.label !== 'string' || typeof row.url !== 'string' || normalizeServerText(row.label, 64, true, false) !== row.label || safeServerUrl(row.url) !== row.url) throw new Error('Invalid resource link'); return { label: row.label, url: row.url } })
  return { serverId: value.serverId, name: value.name, summary: value.summary, state: value.state as ServerDetail['state'], intake: value.intake as ServerDetail['intake'], revision: value.revision, rulesVersion: value.rulesVersion, rules: value.rules, links }
}
export function decodeServerRole(value: unknown): ServerRole {
  if (!isRecord(value) || typeof value.assignmentId !== 'string' || !uuid.test(value.assignmentId) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || !['ACTIVE', 'REVOKED', 'EXPIRED', 'MEMBERSHIP_REMOVAL'].includes(String(value.state)) || (value.expiresAt !== null && !instant(value.expiresAt))) throw new Error('Invalid server role')
  return { assignmentId: value.assignmentId, principalId: value.principalId, state: value.state as ServerRole['state'], expiresAt: value.expiresAt as string | null }
}
function path(id: string) { if (!uuid.test(id)) throw new Error('Invalid server reference'); return `/api/v1/servers/${id}` }
function detailFor(id: string) { return (body: unknown, response?: Response) => { const detail = decodeServerDetail(body, response); if (detail.serverId !== id) throw new Error('Wrong server'); return detail } }
export function fetchManagedServers() { return requestJson('/api/v1/servers', decodeEnvelope(decodeManagedServers)) }
export function fetchServer(id: string) { return requestJson(path(id), detailFor(id)) }
export function fetchServerRoles(id: string) { return requestJson(`${path(id)}/administrators`, decodeEnvelope((value) => { if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid roles'); const roles = value.map(decodeServerRole); if (new Set(roles.map(row => row.assignmentId)).size !== roles.length) throw new Error('Duplicate role'); return roles })) }
export async function createServer(name: string, summary: string, key: string) {
  const body = { name: normalizeServerText(name, 64, true, false), summary: normalizeServerText(summary, 500, false, true), confirmed: true }
  return requestJson('/api/v1/servers', decodeEnvelope((value) => { if (!isRecord(value) || typeof value.serverId !== 'string' || !uuid.test(value.serverId) || typeof value.repeated !== 'boolean') throw new Error('Invalid create receipt'); return { serverId: value.serverId, repeated: value.repeated } }), { method: 'POST', body, csrf: await fetchProof(), headers: { 'Idempotency-Key': key } })
}
export async function editServer(checked: ServerDetail, operation: 'PROFILE' | 'RULES' | 'LINKS', name: string, summary: string, rules: string, links: ServerLink[]) {
  const body = operation === 'PROFILE' ? { name: normalizeServerText(name, 64, true, false), summary: normalizeServerText(summary, 500, false, true), confirmed: true } : operation === 'RULES' ? { text: normalizeServerText(rules, 10000, true, true), confirmed: true } : { links: normalizeServerLinks(links), confirmed: true }
  return requestJson(`${path(checked.serverId)}${operation === 'PROFILE' ? '' : operation === 'RULES' ? '/rules' : '/resources'}`, detailFor(checked.serverId), { method: operation === 'RULES' ? 'POST' : 'PUT', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}
export function validServerReason(reason: string) {
  return !!reason.trim() && reason.length <= 512 && ![...reason].some(char => {
    const code = char.codePointAt(0)!
    return code < 32 || (code >= 127 && code <= 159)
  })
}
export function validServerAppointment(principal: string, expires: string) {
  return uuid.test(principal) && (!expires || (instant(expires) && Date.parse(expires) > Date.now()))
}
export async function changeServerRole(checked: ServerDetail, principal: string, expires: string, reason: string, assignment: string | null) {
  if (!validServerAppointment(principal, expires) || (assignment !== null && !uuid.test(assignment)) || !validServerReason(reason)) throw new Error('Invalid role change')
  const body = assignment === null ? { principalId: principal, expiresAt: expires || null, reason, confirmed: true } : { reason, confirmed: true }
  return requestJson(`${path(checked.serverId)}/administrators${assignment === null ? '' : `/${assignment}/revoke`}`, decodeEnvelope(decodeServerRole), { method: 'POST', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}
export async function changeServerIntake(checked: ServerDetail, intake: 'OPEN' | 'PAUSED', reason: string) {
  if (!validServerReason(reason) || (intake === 'OPEN' && !checked.rules)) throw new Error('Invalid intake change')
  return requestJson(`${path(checked.serverId)}/intake`, detailFor(checked.serverId), { method: 'PUT', body: { intake, reason, confirmed: true }, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}
