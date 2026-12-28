import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { decodeLikeState } from './content-likes'
import type { LikeState } from './content-likes'
import { fetchProof } from './csrf'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'
import { decodeMentionCandidates, decodeReferenceBody } from './resource-references'

export type WorkState = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED'
export type WorkVisibility = 'MEMBER_VISIBLE' | 'PRIVATE'
export type WorkRelationship = 'READABLE' | 'MANAGEABLE' | 'MINE' | 'PARTICIPATING'
export type WorkText = { title: string, summary: string | null, body: string | null }
export type Work = WorkText & { workId: string, owner: { type: 'PERSONAL' | 'PROJECT', id: string }, state: WorkState, everPublished: boolean, visibility: WorkVisibility | null, visitorAdmission: boolean | null, coverFileId: string | null, version: string, createdAt: string, updatedAt: string, likes: LikeState | null, referenceContent?: true }
const flags = ['readable', 'mutable', 'edit', 'publish', 'archive', 'visibilityManage', 'visitorAdmissionManage', 'attributionManage', 'draftDelete', 'deletionRequest', 'deletionCancel', 'owner', 'platformReview'] as const
export type WorkAuthority = Record<typeof flags[number], boolean>
const uses = ['INLINE_IMAGE', 'COVER', 'DOWNLOAD_ATTACHMENT'] as const
export type WorkFile = { fileId: string, name: string, size: string, uses: (typeof uses[number])[], usageState: 'USED' | 'UNUSED' }
export type WorkPage<T> = { items: T[], nextCursor: string | null }
const base = '/api/v1/works'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/
export const isWorkId = (v: unknown): v is string => typeof v === 'string' && uuid.test(v)
const fail = (): never => { throw new Error('Invalid work data') }
const refId = (v: unknown) => isWorkId(v) ? v : fail()
const path = (id: string) => `${base}/${refId(id)}`
const decimal = (v: unknown): v is string => typeof v === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(v) && BigInt(v) <= 9223372036854775807n
const etag = (v: string) => `"v${v}"`
const invalidText = /(?![\t\n\r])[\p{Cc}\p{Cs}]/u
const blank = /^[\p{Z}\t\n\r]*$/u
function text(s: unknown, limit: number, single = false): s is string {
  return typeof s === 'string' && !invalidText.test(s) && (!single || !/[\t\r\n\u2028\u2029]/u.test(s)) && [...s].length <= limit
}
export function workText(title: string, summary: string, body: string): WorkText {
  const normalizedSummary = summary.replace(/\r\n?/g, '\n')
  const normalizedBody = body.replace(/\r\n?/g, '\n')
  if (!text(title, 128, true) || blank.test(title) || !text(normalizedSummary, 2000) || normalizedSummary.includes('\t') || !text(normalizedBody, 100000)) throw new Error('标题须为非空单行（最多 128 字），简介最多 2000 字，正文最多 100000 字，不可含非法控制字符。')
  return { title, summary: blank.test(normalizedSummary) ? null : normalizedSummary, body: blank.test(normalizedBody) ? null : normalizedBody }
}
function work(value: unknown): Work {
  if (!isRecord(value) || !isWorkId(value.workId) || !isRecord(value.owner) || !isWorkId(value.owner.id)
    || (value.owner.type !== 'PERSONAL' && value.owner.type !== 'PROJECT') || !text(value.title, 128, true) || blank.test(value.title)
    || (value.summary !== null && !text(value.summary, 2000)) || (value.body !== null && !text(value.body, 100000))
    || (value.state !== 'DRAFT' && value.state !== 'PUBLISHED' && value.state !== 'ARCHIVED') || typeof value.everPublished !== 'boolean'
    || (value.state !== 'DRAFT' && !value.everPublished) || (value.coverFileId !== null && !isWorkId(value.coverFileId))
    || !decimal(value.version) || !pageInstant(value.createdAt) || !pageInstant(value.updatedAt)) return fail()
  const { owner, visibility, visitorAdmission } = value
  if (owner.type === 'PERSONAL' ? ((visibility !== 'MEMBER_VISIBLE' && visibility !== 'PRIVATE') || typeof visitorAdmission !== 'boolean') : (visibility !== null || visitorAdmission !== null)) return fail()
  const likes = value.likes == null ? null : decodeLikeState(value.likes)
  if ((value.state === 'DRAFT' && likes !== null) || (value.state === 'ARCHIVED' && likes?.canLike)) return fail()
  const tracked = value.referenceContent === true
  if (value.referenceContent !== undefined && (!tracked || value.body !== '')) return fail()
  return { workId: value.workId, owner: { type: owner.type as Work['owner']['type'], id: owner.id as string }, title: value.title, summary: value.summary,
    body: tracked ? null : value.body, state: value.state, everPublished: value.everPublished, visibility: visibility as Work['visibility'],
    visitorAdmission: visitorAdmission as Work['visitorAdmission'], coverFileId: value.coverFileId, version: value.version, createdAt: value.createdAt, updatedAt: value.updatedAt,
    likes, ...(tracked && { referenceContent: true }) }
}
function page<T>(v: unknown, decode: (v: unknown) => T, id: (v: T) => string): WorkPage<T> {
  if (!isRecord(v) || !Array.isArray(v.items) || v.items.length > 20) return fail()
  const items = v.items.map(decode)
  if (new Set(items.map(id)).size !== items.length) return fail()
  return { items, nextCursor: protectedCursor(v.nextCursor) }
}
export function fetchWork(id: string) {
  return requestJson(path(id), decodeEnvelope((v, response) => {
    const item = work(v)
    if (item.workId !== id || response?.headers.get('ETag') !== etag(item.version)) return fail()
    return item
  }))
}
export function fetchWorkPublicationMentions(id: string, version: string, signal?: AbortSignal) {
  if (!decimal(version)) return fail()
  return requestJson(`${path(id)}/publication-mentions?${new URLSearchParams({ version })}`, decodeEnvelope(decodeMentionCandidates), { signal })
}
export async function fetchWorkEditMentionCandidates(id: string, version: string, users: readonly string[], signal: AbortSignal) {
  if (!decimal(version) || users.length < 1 || users.length > 100 || users.some(user => !isWorkId(user))) return fail()
  const csrf = await fetchProof()
  signal.throwIfAborted()
  return requestJson(`${path(id)}/publication-mentions`, decodeEnvelope(decodeMentionCandidates), { method: 'POST', body: { version, users }, csrf, signal })
}
export function fetchWorkBody(id: string, view: 'reader' | 'author', expectedVersion: string, signal?: AbortSignal) {
  return requestJson(`${path(id)}/content?view=${view}`, decodeEnvelope((value, response) =>
    decodeReferenceBody(value, response, { version: expectedVersion, author: view === 'author' })), { signal })
}
export function fetchWorkAuthority(id: string) {
  return requestJson(`${path(id)}/authority`, decodeEnvelope((v, response): WorkAuthority => {
    if (!isRecord(v) || v.readable !== true || flags.some(flag => typeof v[flag] !== 'boolean') || response?.headers.has('ETag')) return fail()
    return Object.fromEntries(flags.map(flag => [flag, v[flag]])) as WorkAuthority
  }))
}
export async function workProjectCapability(project: string) {
  refId(project)
  const capability = 'project.work.create'
  return requestJson('/api/v1/me/authorization/explain', decodeEnvelope(v => {
    if (!isRecord(v) || v.capability !== capability || v.evaluatedPath !== 'PROJECT_WORK' || !pageInstant(v.recheckAt)) return fail()
    if (v.decision === 'DENIED') return false
    if (v.decision !== 'CANDIDATE' || v.scopeType !== 'PROJECT' || v.scopeId !== project || !Array.isArray(v.sources)) return fail()
    // SYSTEM_ROLE alone here can be the separately governed platform intervention path.
    return Date.parse(v.recheckAt) > Date.now() && v.sources.includes('SCOPED_ASSIGNMENT')
  }), { method: 'POST', body: { capability, resourceType: 'PROJECT', resourceId: project }, csrf: await fetchProof() })
}
export function validWorkFileName(v: unknown): v is string {
  return typeof v === 'string' && [...v].length >= 1 && [...v].length <= 255
    && !/[\p{Cc}\u2028\u2029<>:"/\\|?*\p{Cs}]/u.test(v) && !/[ .]$/.test(v)
}
function file(v: unknown): WorkFile {
  if (!isRecord(v) || !isWorkId(v.fileId) || !validWorkFileName(v.name) || !decimal(v.size) || !pageInstant(v.createdAt)
    || typeof v.sha256 !== 'string' || !/^[0-9a-f]{64}$/.test(v.sha256) || !Array.isArray(v.uses)) return fail()
  const purposes = v.uses
  if (purposes.join(',') !== uses.filter(use => purposes.includes(use)).join(',') || purposes.some(p => !uses.includes(p)) || v.usageState !== (purposes.length ? 'USED' : 'UNUSED')) return fail()
  return { fileId: v.fileId, name: v.name, size: v.size, uses: purposes, usageState: v.usageState as WorkFile['usageState'] }
}
export function fetchWorkFiles(id: string, management: boolean, cursor: string | null) {
  return requestJson(`${path(id)}/files${protectedPageQuery(cursor, 20)}&view=${management ? 'MANAGEMENT' : 'DOWNLOADS'}`, decodeEnvelope(v => page(v, value => {
    const entry = file(value)
    if (!management && !entry.uses.includes('DOWNLOAD_ATTACHMENT')) return fail()
    return entry
  }, v => v.fileId)))
}
export function fetchWorkFile(id: string, fileId: string) {
  return requestJson(`${path(id)}/files/${refId(fileId)}`, decodeEnvelope((v, response) => {
    const entry = file(v)
    const version = /^"v(\d+)"$/.exec(response?.headers.get('ETag') ?? '')?.[1]
    if (entry.fileId !== fileId || !decimal(version)) return fail()
    return { ...entry, version }
  }))
}
export function fetchWorkFileSummary(id: string) {
  return requestJson(`${path(id)}/files/summary`, decodeEnvelope(v => {
    if (!isRecord(v) || !decimal(v.fileBytes) || !decimal(v.unusedBytes) || !decimal(v.usedBytes) || !decimal(v.maxTotalBytes) || !decimal(v.filesVersion) || BigInt(v.unusedBytes) + BigInt(v.usedBytes) !== BigInt(v.fileBytes) || BigInt(v.maxTotalBytes) === 0n) return fail()
    return { fileBytes: v.fileBytes, maxTotalBytes: v.maxTotalBytes }
  }))
}
export function workFileContent(id: string, fileId: string, inline = false) {
  return `${path(id)}/files/${refId(fileId)}/content${inline ? '?disposition=inline' : ''}`
}
export type WorkIntent = { action: string, work?: string, target?: string, version?: string, fileVersion?: string, inventoryOnly?: boolean }
export type WorkOperation = { key: string, expect: WorkIntent }
export interface WorkReceipt { operationId: string, workId: string, targetId: string, workVersion: string | null }
function receipt(v: unknown, expected: WorkIntent): WorkReceipt {
  const validAction = isRecord(v) && ((v.action === expected.action && v.outcome === 'SUCCEEDED') || (expected.action === 'WORK_ATTRIBUTION_REQUESTED' && v.action === 'WORK_ATTRIBUTION_REQUEST_FOUND' && v.outcome === 'REPEATED'))
  if (!isRecord(v) || !isWorkId(v.operationId) || !isWorkId(v.workId) || !isWorkId(v.targetId) || !pageInstant(v.acceptedAt)
    || typeof v.repeated !== 'boolean' || !validAction
    || (expected.work && v.workId !== expected.work) || (expected.target && v.targetId !== expected.target)
    || (expected.inventoryOnly ? v.workVersion !== null : !decimal(v.workVersion)) || !decimal(v.filesVersion)
    || (expected.version !== undefined && v.workVersion !== expected.version)
    || (expected.fileVersion !== undefined && v.filesVersion !== expected.fileVersion)
    || (expected.action === 'WORK_CREATED' && v.targetId !== v.workId)) return fail()
  return { operationId: v.operationId, workId: v.workId, targetId: v.targetId, workVersion: v.workVersion as string | null }
}
export function readWorkOperation(operation: WorkOperation) {
  return requestJson('/api/v1/me/work-operations/by-key', decodeEnvelope(v => receipt(v, operation.expect)), { headers: { 'Idempotency-Key': operation.key } })
}
export async function submitWorkOperation(endpoint: string, method: 'POST' | 'PUT' | 'DELETE', operation: WorkOperation, body: Record<string, unknown>, version?: string) {
  return requestJson(endpoint, decodeEnvelope(v => receipt(v, operation.expect)), { method, body: { ...body, confirmed: true }, csrf: await fetchProof(), headers: { 'Idempotency-Key': operation.key, ...(version === undefined ? {} : { 'If-Match': etag(version) }) } })
}
export async function uploadWorkFile(id: string, selected: File, operation: WorkOperation) {
  if (!validWorkFileName(selected.name)) throw new Error('文件名须为 1–255 字，不可包含路径、控制字符或以空格、点结尾。')
  const query = new URLSearchParams({ fileName: selected.name, size: String(selected.size), confirmed: 'true' })
  return requestJson(`${path(id)}/files?${query}`, decodeEnvelope(v => receipt(v, operation.expect)), { method: 'POST', octetStream: selected, csrf: await fetchProof(), headers: { 'Idempotency-Key': operation.key } }, (url, init) => fetch(url, { ...init, signal: AbortSignal.timeout(30 * 60 * 1000) }))
}
export function describeWorkError(error: unknown) {
  if (!(error instanceof ApiFailure)) return '无法确认当前数据。请重新读取。'
  if (error.status === 412) return '版本已变更，未保存。请保留需要的内容并重新读取，再核对后提交。'
  if (error.status === 403 || error.status === 404) return '此内容目前无法访问，或当前操作未获授权。'
  if (error.status === 413) return '文件超出当前容量限制。'
  if (error.code === 'FILE_IN_USE') return '文件仍有用途，无法删除。'
  if (error.code === 'IMAGE_NOT_DISPLAYABLE') return '此文件不符合可显示图片要求，仍可作为普通附件。'
  if (error.code === 'WORK_READ_ONLY') return '作品当前只读，操作未保存。'
  if (error.code === 'FILE_UPLOAD_IN_PROGRESS') return '上传仍在处理，请稍后查询原操作。'
  if (error.code === 'RECENT_AUTHENTICATION_REQUIRED') return '此操作需要近期密码认证，请先在会话与安全页面完成认证。'
  if (error.kind === 'csrf-required') return '无法取得当前请求凭证，请检查登录会话。'
  return `${error.kind === 'http' ? '服务未确认请求' : '请求结果未知'}${error.code ? `（${error.code}）` : ''}。`
}
export function uncertainWorkOperation(error: unknown) {
  return error instanceof ApiFailure && (error.kind === 'network' || error.kind === 'invalid-response' || (error.status ?? 0) >= 500 || error.status === 408 || error.code === 'FILE_UPLOAD_IN_PROGRESS')
}

export interface WorkDeletion { requestId: string, workId: string, requestedAt: string, dueAt: string, state: 'WAITING' | 'HELD' | 'EXECUTING' | 'CANCELLED', revision: string }
export async function fetchWorkDeletion(id: string): Promise<WorkDeletion | null> {
  try {
    return await requestJson(`${path(id)}/deletion-requests/current`, decodeEnvelope((v, response): WorkDeletion => {
      if (!isRecord(v) || !isWorkId(v.requestId) || v.workId !== id || !pageInstant(v.requestedAt) || !pageInstant(v.dueAt) || !decimal(v.revision) || response?.headers.get('ETag') !== etag(v.revision)
        || (v.state !== 'WAITING' && v.state !== 'HELD' && v.state !== 'EXECUTING' && v.state !== 'CANCELLED')) return fail()
      return { requestId: v.requestId, workId: id, requestedAt: v.requestedAt, dueAt: v.dueAt, state: v.state, revision: v.revision }
    }))
  }
  catch (error) { if (error instanceof ApiFailure && error.status === 404 && error.code === 'RESOURCE_NOT_FOUND') return null; throw error }
}
