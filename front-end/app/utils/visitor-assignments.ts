import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { withExecution } from './game-execution'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const decimal = (v: unknown): v is string => typeof v === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(v) && BigInt(v) <= 9223372036854775807n
const instant = (v: unknown): v is string => typeof v === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(v) && Number.isFinite(Date.parse(v))
export const visitorScopes: Record<string, string> = { 'server.content.read': 'SERVER', 'project.content.read': 'PROJECT', 'work.read': 'WORK', 'announcement.read': 'ANNOUNCEMENT', 'poll.read': 'POLL', 'poll.vote': 'POLL', 'server.access.qualify': 'SERVER' }
export function visitorLabel(key: string) {
  const labels: Record<string, string> = { 'server.content.read': '服务器已准入内容读取', 'project.content.read': '项目已准入内容读取', 'work.read': '指定个人作品读取', 'announcement.read': '指定公告读取', 'poll.read': '指定投票读取', 'poll.vote': '指定投票参与（仍需独立读取资格）', 'server.access.qualify': '指定服务器申请资格（非白名单或游戏准入）' }
  return labels[key] ?? '未知能力不可授予'
}
export interface VisitorCapability { key: string, scopeType: string, ownerAvailable: boolean }
export interface VisitorAssignment { id: string, capability: string, scopeType: string, scopeId: string, state: 'ACTIVE' | 'REVOKED' | 'EXPIRED', expiresAt: string | null, revision: string, ownerAvailable: boolean }
export interface VisitorTarget { principalId: string, issuer: string, subject: string, revision: string, assignments: VisitorAssignment[] }
export function decodeVisitorCatalog(value: unknown): VisitorCapability[] {
  if (!Array.isArray(value) || value.length !== 7) throw new Error('Invalid visitor catalog')
  const rows = value.map((row) => {
    if (!isRecord(row) || typeof row.key !== 'string' || !Object.hasOwn(visitorScopes, row.key) || typeof row.scopeType !== 'string' || visitorScopes[row.key] !== row.scopeType || typeof row.ownerAvailable !== 'boolean') throw new Error('Unknown visitor capability')
    return { key: row.key, scopeType: row.scopeType as string, ownerAvailable: row.ownerAvailable }
  })
  if (new Set(rows.map(row => row.key)).size !== 7) throw new Error('Duplicate visitor capability')
  return rows
}
export function decodeVisitorAssignment(value: unknown): VisitorAssignment {
  if (!isRecord(value) || typeof value.id !== 'string' || !uuid.test(value.id) || typeof value.capability !== 'string'
    || !Object.hasOwn(visitorScopes, value.capability) || typeof value.scopeType !== 'string' || visitorScopes[value.capability] !== value.scopeType || typeof value.scopeId !== 'string' || !uuid.test(value.scopeId)
    || !['ACTIVE', 'REVOKED', 'EXPIRED'].includes(String(value.state)) || !decimal(value.revision) || typeof value.ownerAvailable !== 'boolean'
    || (value.expiresAt !== null && !instant(value.expiresAt))) throw new Error('Invalid visitor assignment')
  return { id: value.id, capability: value.capability, scopeType: value.scopeType as string, scopeId: value.scopeId, state: value.state as VisitorAssignment['state'], expiresAt: value.expiresAt, revision: value.revision, ownerAvailable: value.ownerAvailable }
}
export function decodeVisitorAssignments(value: unknown) { if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid visitor assignments'); return value.map(decodeVisitorAssignment) }
export function decodeVisitorTarget(value: unknown): VisitorTarget {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || typeof value.subject !== 'string' || !uuid.test(value.subject)
    || typeof value.issuer !== 'string' || !value.issuer.startsWith('https://') || !decimal(value.revision)) throw new Error('Invalid visitor target')
  return { principalId: value.principalId, issuer: value.issuer, subject: value.subject, revision: value.revision, assignments: decodeVisitorAssignments(value.assignments) }
}
function reference(value: string) { if (!uuid.test(value)) throw new Error('Invalid assignment reference'); return value }
function expiry(value: string) { const text = value.trim(); if (!text) return null; if (!instant(text)) throw new Error('Invalid UTC expiration'); return text }
export function fetchVisitorCatalog() { return requestJson('/api/v1/visitor-capabilities', decodeEnvelope(decodeVisitorCatalog)) }
export function fetchVisitorTarget(id: string) { return requestJson(`/api/v1/admin/visitor-assignments/targets/${reference(id)}`, decodeEnvelope(decodeVisitorTarget)) }
export function fetchOwnVisitorAssignments() { return requestJson('/api/v1/me/visitor-assignments', decodeEnvelope(decodeVisitorAssignments)) }
export async function createVisitorAssignment(target: VisitorTarget, capability: string, scopeId: string, expiresAt: string, reason: string) {
  if (!Object.hasOwn(visitorScopes, capability)) throw new Error('Unknown visitor capability')
  return requestJson('/api/v1/admin/visitor-assignments', decodeEnvelope(decodeVisitorAssignment), { method: 'POST', body: { principalId: target.principalId, capability, scopeId: reference(scopeId), expiresAt: expiry(expiresAt), reason, confirmed: true, expectedRevision: target.revision }, csrf: await fetchProof() })
}
export async function changeVisitorExpiry(target: VisitorTarget, id: string, expiresAt: string, reason: string) {
  return requestJson(`/api/v1/admin/visitor-assignments/${reference(id)}`, decodeEnvelope(withExecution(decodeVisitorAssignment)), { method: 'PUT', body: { expiresAt: expiry(expiresAt), reason, confirmed: true, expectedRevision: target.revision }, csrf: await fetchProof() })
}
export async function revokeVisitorAssignment(target: VisitorTarget, id: string, reason: string) {
  return requestJson(`/api/v1/admin/visitor-assignments/${reference(id)}/revoke`, decodeEnvelope(withExecution(decodeVisitorAssignment)), { method: 'POST', body: { reason, confirmed: true, expectedRevision: target.revision }, csrf: await fetchProof() })
}
