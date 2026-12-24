import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { fetchProjectAuthority } from './projects'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'

const base = '/api/v1/announcements'
const operations = '/api/v1/me/announcement-operations'
export const announcementId = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value)
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const time = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const tag = /^"[0-9a-f]{64}"$/
const priorities = ['NORMAL', 'IMPORTANT', 'URGENT'] as const
const states = ['DRAFT', 'PUBLISHED', 'ARCHIVED', 'WITHDRAWN'] as const
const scopes = ['PLATFORM', 'SERVER', 'PROJECT'] as const
export type ScopeKind = typeof scopes[number]
export type Priority = typeof priorities[number]
export type AnnouncementState = typeof states[number]
export interface Scope { scopeKind: ScopeKind, scopeId: string | null }
export interface Presentation { priority: Priority, requiresAck: boolean, visitorAdmission: boolean, expiresAt: string | null }
export interface Content { title: string, body: string }
export interface Announcement extends Scope, Presentation {
  announcementId: string, state: AnnouncementState, pinPosition: number | null, version: string, revisionId: string | null,
  title: string | null, body: string | null, updatedAt: string, withdrawnAt: string | null, withdrawalExplanation: string | null
}
export interface CheckedAnnouncement extends Announcement { etag: string }
export interface Attachment { fileId: string, displayName: string, mediaType: string, size: number }
export interface Acknowledgement { principalId: string, acknowledged: boolean, acknowledgedAt: string | null }
export type Command = 'SAVE_DRAFT' | 'PUBLISH' | 'CORRECT' | 'PRESENTATION' | 'ARCHIVE' | 'RESTORE' | 'WITHDRAW' | 'CANCEL_DRAFT'
const commandList: Command[] = ['SAVE_DRAFT', 'PUBLISH', 'CORRECT', 'PRESENTATION', 'ARCHIVE', 'RESTORE', 'WITHDRAW', 'CANCEL_DRAFT']
const _extraActions = ['CREATED', 'PIN_CHANGED', 'ACKNOWLEDGED', 'DRAFT_DELETED', 'DRAFT_FILES_CHANGED', 'FILE_UPLOADED'] as const
export type ReceiptAction = `ANNOUNCEMENT_${Command | typeof _extraActions[number]}`
export interface Receipt {
  operationId: string, announcementId: string, action: ReceiptAction, targetId: string | null,
  outcome: 'SUCCEEDED', version: string, acceptedAt: string, repeated: boolean
}
export interface OperationSnapshot { key: string, action: ReceiptAction, announcementId: string | null, targetId?: string, operationId?: string }

function oneOf<T extends string>(value: unknown, options: readonly T[]): value is T { return options.some(option => option === value) }
function invalid(): never { throw new Error('Invalid announcement data') }
function record(value: unknown) { return isRecord(value) ? value : invalid() }
function plain(value: unknown): value is string { return typeof value === 'string' && !/(?![\t\n\r])[\p{Cc}\p{Cs}]/u.test(value) }
function title(value: unknown): value is string { return plain(value) && !!value.trim() && !/[\r\n]/.test(value) }
export function announcementContent(input: Content): Content {
  if (!title(input.title) || !plain(input.body)) invalid()
  return { title: input.title, body: input.body.replace(/\r\n?/g, '\n') }
}
export function announcementExpiry(input: string) {
  if (!input) return null
  const date = new Date(input)
  if (!Number.isFinite(date.valueOf()) || date.valueOf() <= Date.now()) invalid()
  return date.toISOString()
}
export function announcementScope(scopeKind: ScopeKind, id: string): Scope {
  if (!oneOf(scopeKind, scopes) || (scopeKind !== 'PLATFORM' && !announcementId(id))) invalid()
  return { scopeKind, scopeId: scopeKind === 'PLATFORM' ? null : id.toLowerCase() }
}
const path = (id: string) => announcementId(id) ? `${base}/${id.toLowerCase()}` : invalid()
function detail(value: unknown): Announcement {
  const r = record(value)
  if (!announcementId(r.announcementId) || !oneOf(r.scopeKind, scopes) || !(r.scopeKind === 'PLATFORM' ? r.scopeId === null : announcementId(r.scopeId))
    || !oneOf(r.state, states) || !oneOf(r.priority, priorities) || typeof r.requiresAck !== 'boolean' || (r.requiresAck && r.priority === 'NORMAL')
    || typeof r.visitorAdmission !== 'boolean' || (r.expiresAt !== null && !time(r.expiresAt)) || !version(r.version) || !time(r.updatedAt)
    || (r.pinPosition !== null && (r.state !== 'PUBLISHED' || typeof r.pinPosition !== 'number' || ![1, 2, 3].includes(r.pinPosition)))
    || (r.state === 'DRAFT' || r.state === 'WITHDRAWN' ? r.revisionId !== null : !announcementId(r.revisionId))
    || (r.state === 'WITHDRAWN' ? (r.title !== null || r.body !== null || !time(r.withdrawnAt) || !plain(r.withdrawalExplanation) || !r.withdrawalExplanation.trim())
      : (!title(r.title) || !plain(r.body) || r.withdrawnAt !== null || r.withdrawalExplanation !== null))) invalid()
  return { announcementId: r.announcementId, scopeKind: r.scopeKind, scopeId: r.scopeId as string | null, state: r.state, priority: r.priority,
    requiresAck: r.requiresAck, visitorAdmission: r.visitorAdmission, expiresAt: r.expiresAt, pinPosition: r.pinPosition,
    version: r.version, revisionId: r.revisionId as string | null, title: r.title as string | null, body: r.body as string | null,
    updatedAt: r.updatedAt, withdrawnAt: r.withdrawnAt as string | null, withdrawalExplanation: r.withdrawalExplanation as string | null }
}
function page<T>(value: unknown, decode: (value: unknown) => T, id: (item: T) => string) {
  const r = record(value)
  if (!Array.isArray(r.items) || r.items.length > 20) invalid()
  const items = r.items.map(decode)
  if (new Set(items.map(id)).size !== items.length) invalid()
  return { items, nextCursor: protectedCursor(r.nextCursor) }
}
export function readAnnouncements(scope: Scope, archived: boolean, cursor: string | null, overview = false) {
  const query = new URLSearchParams({ scopeKind: scope.scopeKind })
  if (scope.scopeId) query.set('scopeId', scope.scopeId)
  if (overview) query.set('view', 'SERVER_OVERVIEW')
  else query.set('archived', String(archived))
  const target = overview ? `${base}?${query}` : `${base}${protectedPageQuery(cursor, 20)}&${query}`
  return requestJson(target, decodeEnvelope(value => {
    const result = page(value, row => {
      const item = detail(row)
      if (item.scopeKind !== scope.scopeKind || item.scopeId !== scope.scopeId
        || (overview ? item.state !== 'PUBLISHED' : !archived && item.state === 'ARCHIVED')) invalid()
      return item
    }, row => row.announcementId)
    if (overview && (result.items.length > 3 || result.nextCursor !== null)) invalid()
    return result
  }))
}
export function readAnnouncement(id: string) {
  return requestJson(path(id), decodeEnvelope((value, response): CheckedAnnouncement => {
    const item = detail(value)
    const etag = response?.headers.get('ETag')
    if (item.announcementId !== id || !etag || !tag.test(etag)) invalid()
    return { ...item, etag }
  }))
}
export function readAnnouncementAuthority(id: string) {
  return requestJson(`${path(id)}/authority`, decodeEnvelope(value => {
    const { canManage } = record(value)
    return typeof canManage === 'boolean' ? canManage : invalid()
  }))
}
export async function checkAnnouncementScope(scope: Scope, existingAnnouncement: string | null = null) {
  if (scope.scopeKind === 'PROJECT' && scope.scopeId) {
    const authority = await fetchProjectAuthority(scope.scopeId)
    if (!authority.mutable) return 'denied'
    if (authority.owner) return 'allowed'
    if (authority.relationship !== 'ADMINISTRATOR') return 'denied'
    // V71 does not expose this delegation in the project scope projection.
    // Use domain authority when a reference is available; otherwise the command
    // itself still checks the exact delegation, without platform intervention.
    if (existingAnnouncement) {
      const row = await readAnnouncement(existingAnnouncement)
      if (row.scopeKind === 'PROJECT' && row.scopeId === scope.scopeId) return await readAnnouncementAuthority(existingAnnouncement) ? 'allowed' : 'denied'
    }
    return 'candidate'
  }
  const capability = `${scope.scopeKind.toLowerCase()}.announcement.manage`
  // Ask the resource-owning capability evaluator. SYSTEM_ROLE is inherited for
  // server management only; project composition never uses intervention authority.
  return requestJson('/api/v1/me/authorization/explain', decodeEnvelope(value => {
    const r = record(value)
    const evaluatedPath = scope.scopeKind === 'PLATFORM' ? 'PLATFORM_ADMIN' : `${scope.scopeKind}_ADMIN`
    if (r.protocolVersion !== 1 || typeof r.catalogRevision !== 'string' || !/^[0-9a-f]{64}$/.test(r.catalogRevision)
      || r.capability !== capability || r.evaluatedPath !== evaluatedPath || !pageInstant(r.recheckAt) || !Array.isArray(r.sources)) invalid()
    if (r.decision === 'DENIED' || r.decision === 'UNAVAILABLE') {
      if (r.sources.length || r.scopeType !== null || r.scopeId !== null) invalid()
      return r.decision === 'DENIED' ? 'denied' : 'unknown'
    }
    if (r.decision !== 'CANDIDATE' || r.reason !== 'AUTHORITY_PRESENT' || r.scopeType !== scope.scopeKind || r.scopeId !== scope.scopeId || r.sources.length !== 1) invalid()
    if (r.sources[0] !== (scope.scopeKind === 'PLATFORM' ? 'SYSTEM_ROLE' : 'SCOPED_ASSIGNMENT') && !(scope.scopeKind === 'SERVER' && r.sources[0] === 'SYSTEM_ROLE')) return 'denied'
    return Date.parse(r.recheckAt) > Date.now() ? 'allowed' : 'unknown'
  }), { method: 'POST', csrf: await fetchProof(), body: { capability, resourceType: scope.scopeKind, resourceId: scope.scopeId } })
}
export function readAnnouncementDraft(item: CheckedAnnouncement) {
  return requestJson(`${path(item.announcementId)}/draft`, decodeEnvelope(value => {
    if (value === null && item.state !== 'DRAFT') return null
    const r = record(value)
    if (r.announcementId !== item.announcementId || r.baseRevision !== item.revisionId || !title(r.title) || !plain(r.body) || !time(r.updatedAt)) invalid()
    return { title: r.title, body: r.body, updatedAt: r.updatedAt }
  }))
}
function ack(value: unknown): Acknowledgement {
  const r = record(value)
  if (!announcementId(r.principalId) || typeof r.acknowledged !== 'boolean' || (r.acknowledged ? !time(r.acknowledgedAt) : r.acknowledgedAt !== null)) invalid()
  return { principalId: r.principalId, acknowledged: r.acknowledged, acknowledgedAt: r.acknowledgedAt as string | null }
}
export function readAnnouncementOwnAck(id: string, principal: string) {
  return requestJson(`${path(id)}/acknowledgements/self`, decodeEnvelope(value => {
    const item = ack(value)
    if (item.principalId !== principal) invalid()
    return item
  }))
}
export function readAnnouncementAudience(id: string, cursor: string | null) {
  return requestJson(`${path(id)}/acknowledgements${protectedPageQuery(cursor, 20)}`, decodeEnvelope(value => page(value, ack, row => row.principalId)))
}
const mediaTypes = { jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', webp: 'image/webp', gif: 'image/gif', pdf: 'application/pdf', txt: 'text/plain', md: 'text/markdown' } as const
export const announcementFileAccept = Object.keys(mediaTypes).map(extension => `.${extension}`).join(',')
export function readAnnouncementFiles(id: string, draft: boolean) {
  return requestJson(`${path(id)}/files${draft ? '?draft=true' : ''}`, decodeEnvelope((value): Attachment[] => {
    if (!Array.isArray(value) || value.length > 10) invalid()
    const items = value.map((row): Attachment => {
      const r = record(row)
      if (r.announcementId !== id || !announcementId(r.fileId) || !title(r.displayName) || typeof r.mediaType !== 'string' || !Object.values<string>(mediaTypes).includes(r.mediaType)
        || typeof r.size !== 'number' || !Number.isInteger(r.size) || r.size < 1 || r.size > 20_000_000) invalid()
      return { fileId: r.fileId, displayName: r.displayName, mediaType: r.mediaType, size: r.size }
    })
    if (new Set(items.map(row => row.fileId)).size !== items.length || items.reduce((sum, row) => sum + row.size, 0) > 50_000_000) invalid()
    return items
  }))
}
export function announcementDownload(id: string, fileId: string) { return announcementId(fileId) ? `${path(id)}/files/${fileId}/content` : invalid() }
function receipt(value: unknown, snapshot: OperationSnapshot): Receipt {
  const r = record(value)
  if (!announcementId(r.operationId) || (snapshot.operationId !== undefined && r.operationId !== snapshot.operationId)
    || !announcementId(r.announcementId) || (snapshot.announcementId !== null && r.announcementId !== snapshot.announcementId)
    || r.action !== snapshot.action || r.outcome !== 'SUCCEEDED' || (r.targetId !== null && !announcementId(r.targetId)) || (snapshot.targetId !== undefined && r.targetId !== snapshot.targetId)
    || (['ANNOUNCEMENT_PUBLISH', 'ANNOUNCEMENT_CORRECT', 'ANNOUNCEMENT_ACKNOWLEDGED', 'ANNOUNCEMENT_FILE_UPLOADED'].includes(snapshot.action) && r.targetId === null)
    || !version(r.version) || !time(r.acceptedAt) || typeof r.repeated !== 'boolean') invalid()
  return { operationId: r.operationId, announcementId: r.announcementId, action: snapshot.action, targetId: r.targetId, outcome: r.outcome, version: r.version, acceptedAt: r.acceptedAt, repeated: r.repeated }
}
export function readAnnouncementOperation(snapshot: OperationSnapshot) {
  if (snapshot.operationId !== undefined && !announcementId(snapshot.operationId)) invalid()
  return requestJson(`${operations}/${snapshot.operationId ?? 'by-key'}`, decodeEnvelope(value => receipt(value, snapshot)), {
    headers: snapshot.operationId ? {} : { 'Idempotency-Key': snapshot.key },
  })
}
async function write(path: string, method: 'PUT' | 'POST' | 'DELETE', snapshot: OperationSnapshot, body: object, etag?: string) {
  return requestJson(path, decodeEnvelope(value => receipt(value, snapshot)), {
    method, body: { ...body, confirmed: true }, csrf: await fetchProof(), headers: { 'Idempotency-Key': snapshot.key, 'If-Match': etag },
  })
}
export function createAnnouncement(scope: Scope, content: Content, presentation: Presentation, snapshot: OperationSnapshot) {
  return write(base, 'POST', snapshot, { ...scope, ...announcementContent(content), ...presentation })
}
export function commandAnnouncement(item: CheckedAnnouncement, action: Command, snapshot: OperationSnapshot, input: Partial<Content & Presentation & { explanation: string, notifyAudience: boolean }> = {}) {
  if (!commandList.includes(action) || (action === 'WITHDRAW' && (!plain(input.explanation) || !input.explanation.trim()))) invalid()
  return write(`${path(item.announcementId)}/commands`, 'POST', snapshot, {
    version: item.version, action, title: input.title ?? null, body: input.body ?? null,
    priority: input.priority ?? null, expiresAt: input.expiresAt ?? null, explanation: input.explanation ?? null,
    requiresAck: input.requiresAck ?? false, visitorAdmission: input.visitorAdmission ?? false,
    notifyAudience: input.notifyAudience ?? false, revisionId: item.revisionId,
  }, item.etag)
}
export function acknowledgeAnnouncement(item: CheckedAnnouncement, snapshot: OperationSnapshot) {
  if (!item.revisionId || !item.requiresAck || item.state !== 'PUBLISHED') invalid()
  return write(`${path(item.announcementId)}/acknowledgements`, 'POST', snapshot, { revisionId: item.revisionId })
}
export function pinAnnouncement(item: CheckedAnnouncement, position: '1' | '2' | '3' | null, snapshot: OperationSnapshot) {
  return write(`${path(item.announcementId)}/pin`, 'PUT', snapshot, { version: item.version, position }, item.etag)
}
export function deleteAnnouncementDraft(item: CheckedAnnouncement, snapshot: OperationSnapshot) {
  return write(`${path(item.announcementId)}/draft`, 'DELETE', snapshot, { version: item.version }, item.etag)
}
export function replaceAnnouncementFiles(item: CheckedAnnouncement, files: Attachment[], snapshot: OperationSnapshot) {
  return write(`${path(item.announcementId)}/draft/files`, 'PUT', snapshot, { version: item.version, fileIds: files.map(file => file.fileId) }, item.etag)
}
export function validateAnnouncementFile(file: File, files: Attachment[]) {
  const dot = file.name.lastIndexOf('.')
  const extension = dot < 0 ? '' : file.name.slice(dot + 1).toLowerCase()
  const mediaType = Object.hasOwn(mediaTypes, extension) ? mediaTypes[extension as keyof typeof mediaTypes] : null
  if (!mediaType || !title(file.name) || [...file.name].length > 255 || /[<>:"/\\|?*\t\u2028\u2029]/.test(file.name) || file.size < 1 || file.size > 20_000_000 || files.length >= 10 || files.reduce((sum, row) => sum + row.size, file.size) > 50_000_000) invalid()
  return mediaType
}
export async function uploadAnnouncementFile(item: CheckedAnnouncement, file: File, files: Attachment[], snapshot: OperationSnapshot) {
  const query = new URLSearchParams({ fileName: file.name, mediaType: validateAnnouncementFile(file, files), size: String(file.size), confirmed: 'true' })
  return requestJson(`${path(item.announcementId)}/files?${query}`, decodeEnvelope(value => receipt(value, snapshot)), {
    method: 'POST', octetStream: file, csrf: await fetchProof(), headers: { 'Idempotency-Key': snapshot.key },
  })
}
export function announcementFailure(error: unknown) {
  if (!(error instanceof ApiFailure)) return '输入无效，或已读取的状态不再匹配。请检查输入并重新读取。'
  if (error.kind === 'csrf-required') return '未取得安全凭据，请重新检查会话。'
  if (error.kind !== 'http') return '未能确认服务端结果。'
  if (error.status === 404) return '未找到记录，或当前没有读取权限。'
  if (error.status === 401 || error.status === 403) return '当前会话或操作权限不足。'
  if (error.status === 412 || error.status === 409) return '当前状态已改变或不允许此操作。请重新读取后核对。'
  if (error.status === 400 || error.status === 413 || error.status === 422) return '服务端拒绝了提交，请检查字段、附件类型及大小。'
  return '服务暂未完成请求。'
}
