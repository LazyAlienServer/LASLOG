import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { announcementDownload, readAnnouncementFiles } from './announcements'
import { pollFiles, pollPath } from './polls'
import { fetchWorkFiles, workFileContent } from './works'

export const storageResourceKinds = ['WORK', 'PROJECT', 'ANNOUNCEMENT', 'POLL'] as const
type StorageResourceKind = typeof storageResourceKinds[number]
export const storageResourceLabels: Record<StorageResourceKind, string> = { WORK: '作品', PROJECT: '项目', ANNOUNCEMENT: '公告', POLL: '投票' }
export const storageOwnerLabels = { WORK: '作品', PROJECT_MEDIA: '项目媒体', ANNOUNCEMENT: '公告', POLL: '投票' } as const
type StorageOwnerKind = keyof typeof storageOwnerLabels
const storageContentKinds = ['IMAGE', 'OTHER_OR_UNCLASSIFIED'] as const
type StorageContentKind = typeof storageContentKinds[number]
const maxOriginalBuckets = Object.keys(storageOwnerLabels).length * storageContentKinds.length
export type StorageFilters = { kind: StorageResourceKind | '', projectId: string | null, q: string, order: 'BYTES' | 'FILES' }
export type ProtectedFileRow = { id: string, name: string, size: string, href: string, preview?: string, usage?: string }
const base = '/api/v1/admin/storage'
const uuid = /^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/
const mediaExtension = /\.(?:jpe?g|png|webp|gif)$/i
function invalid(): never { throw new Error('Invalid storage response') }
function record(value: unknown) { return isRecord(value) ? value : invalid() }
function decimal(value: unknown) { return typeof value === 'string' && /^(?:0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n ? value : invalid() }
function integer(value: unknown) { return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0 ? value : invalid() }
function id(value: unknown) { return typeof value === 'string' && uuid.test(value) ? value : invalid() }
function resourceKind(value: unknown): StorageResourceKind {
  if (!storageResourceKinds.includes(value as StorageResourceKind)) invalid()
  return value as StorageResourceKind
}
function text(value: unknown) { return typeof value === 'string' && value.trim() && value.length <= 512 ? value : invalid() }
function cursor(value: unknown) { return value === null ? null : typeof value === 'string' && /^[A-Za-z0-9_-]{1,2048}$/.test(value) ? value : invalid() }
function when(value: unknown) { return typeof value === 'string' && /Z$/.test(value) && Number.isFinite(Date.parse(value)) ? value : invalid() }

export interface StorageResource { kind: StorageResourceKind, id: string, title: string, projectId: string | null, files: string, bytes: string, imageFiles: string, imageBytes: string }
interface StorageTransfer { active: number, limit: number, principalLimit: number, completed: string, failed: string, bytes: string, globalRejected: string, principalRejected: string }
interface StorageOriginal { ownerKind: StorageOwnerKind, contentKind: StorageContentKind, files: string, bytes: string }
interface StorageVolume { observedAt: string, totalBytes: string, usableBytes: string, pendingFiles: string, pendingBytes: string, originals: StorageOriginal[] }
export interface StorageSummary {
  ready: boolean
  volume: StorageVolume | null
  downloads: number
  downloadLimit: number
  upload: StorageTransfer
  ordinary: StorageTransfer
  preview: StorageTransfer
  derivatives: { queued: number, processing: number, failed: string, files: string | null, bytes: string | null }
}

function resource(value: unknown): StorageResource {
  const r = record(value)
  const data = { kind: resourceKind(r.kind), id: id(r.id), title: text(r.title), projectId: r.projectId === null ? null : id(r.projectId), files: decimal(r.files), bytes: decimal(r.bytes), imageFiles: decimal(r.imageFiles), imageBytes: decimal(r.imageBytes) }
  if (BigInt(data.imageFiles) > BigInt(data.files) || BigInt(data.imageBytes) > BigInt(data.bytes) || (data.kind === 'PROJECT' && data.projectId !== null)) invalid()
  return data
}
function transfer(value: unknown): StorageTransfer {
  const t = record(value)
  return { active: integer(t.active), limit: integer(t.limit), principalLimit: integer(t.principalLimit), completed: decimal(t.completed), failed: decimal(t.failed), bytes: decimal(t.bytes), globalRejected: decimal(t.globalRejected), principalRejected: decimal(t.principalRejected) }
}
function volume(value: unknown): StorageVolume {
  const v = record(value)
  if (!Array.isArray(v.originals) || v.originals.length > maxOriginalBuckets) invalid()
  const buckets = new Set<string>()
  return {
    observedAt: when(v.observedAt), totalBytes: decimal(v.totalBytes), usableBytes: decimal(v.usableBytes), pendingFiles: decimal(v.pendingFiles), pendingBytes: decimal(v.pendingBytes),
    originals: v.originals.map((item) => {
      const r = record(item)
      if (typeof r.ownerKind !== 'string' || !Object.hasOwn(storageOwnerLabels, r.ownerKind) || !storageContentKinds.includes(r.contentKind as StorageContentKind)) invalid()
      const ownerKind = r.ownerKind as StorageOwnerKind, contentKind = r.contentKind as StorageContentKind
      const bucket = `${ownerKind}:${contentKind}`
      if (buckets.has(bucket)) invalid()
      buckets.add(bucket)
      return { ownerKind, contentKind, files: decimal(r.files), bytes: decimal(r.bytes) }
    }),
  }
}
export function storageSummary(): Promise<StorageSummary> {
  return requestJson(`${base}/summary`, decodeEnvelope((value) => {
    const s = record(value), d = record(s.derivatives)
    if (typeof s.ready !== 'boolean' || (!s.ready && s.volume !== null)) invalid()
    return {
      ready: s.ready, volume: s.volume === null ? null : volume(s.volume), downloads: integer(s.downloads), downloadLimit: integer(s.downloadLimit),
      upload: transfer(s.upload), ordinary: transfer(s.ordinary), preview: transfer(s.preview),
      derivatives: { queued: integer(d.queued), processing: integer(d.processing), failed: decimal(d.failed), files: d.files === null ? null : decimal(d.files), bytes: d.bytes === null ? null : decimal(d.bytes) },
    }
  }))
}
export function storageResources(filters: StorageFilters, next: string | null) {
  const query = new URLSearchParams({ order: filters.order, limit: '20' })
  if (filters.kind) query.set('kind', filters.kind)
  if (filters.projectId) query.set('projectId', id(filters.projectId))
  if (filters.q) query.set('q', filters.q)
  if (next) query.set('cursor', cursor(next)!)
  return requestJson(`${base}/resources?${query}`, decodeEnvelope((value) => {
    const page = record(value)
    if (!Array.isArray(page.items) || page.items.length > 20) invalid()
    const items = page.items.map(resource)
    if (items.some(row => (filters.kind ? row.kind !== filters.kind : row.kind === 'PROJECT') || (filters.projectId && filters.projectId !== row.projectId))) invalid()
    return { items, nextCursor: cursor(page.nextCursor) }
  }))
}
export function storageDetail(type: StorageResourceKind, resourceId: string) {
  return requestJson(`${base}/resources/${resourceKind(type)}/${id(resourceId)}`, decodeEnvelope((value) => {
    const row = resource(value)
    return row.kind === type && row.id === resourceId ? row : invalid()
  }))
}
export function storageOwnerPage(row: StorageResource) {
  return { PROJECT: `/projects/${row.id}`, WORK: `/works?work=${row.id}`, ANNOUNCEMENT: `/announcements?id=${row.id}`, POLL: `/polls?poll=${row.id}` }[row.kind]
}
export async function storageFiles(row: StorageResource, next: string | null): Promise<{ items: ProtectedFileRow[], nextCursor: string | null }> {
  if (row.kind === 'WORK') {
    const page = await fetchWorkFiles(row.id, true, next)
    return { nextCursor: page.nextCursor, items: page.items.map(file => fileRow(file.fileId, file.name, file.size,
      workFileContent(row.id, file.fileId), mediaExtension.test(file.name) || file.uses.some(use => use === 'COVER' || use === 'INLINE_IMAGE'),
      file.usageState === 'UNUSED' ? '未引用' : file.uses.map(use => useLabels[use]).join('、'))) }
  }
  if (row.kind === 'ANNOUNCEMENT') {
    const files = await readAnnouncementFiles(row.id, false)
    return { nextCursor: null, items: files.map(file => fileRow(file.fileId, file.displayName, String(file.size), announcementDownload(row.id, file.fileId), file.mediaType.startsWith('image/'))) }
  }
  if (row.kind === 'POLL') {
    const files = await pollFiles(row.id)
    return { nextCursor: null, items: files.map(file => fileRow(file.id, file.name, String(file.size), `${pollPath(row.id)}/files/${file.id}/content`, mediaExtension.test(file.name))) }
  }
  return invalid()
}
const useLabels = { INLINE_IMAGE: '正文图片', COVER: '封面', DOWNLOAD_ATTACHMENT: '读者附件' }
function fileRow(id: string, name: string, size: string, href: string, image: boolean, usage?: string): ProtectedFileRow {
  return { id, name, size, href, preview: image ? `${href}?variant=preview` : undefined, usage }
}
export function storageError(cause: unknown) {
  if (cause instanceof ApiFailure) {
    if (cause.status === 401 || cause.status === 403) return '当前登录没有文件与存储管理权限。请重新确认平台管理员资格。'
    if (cause.status === 404) return '此资源已不可见、已清理或不属于当前范围。'
  }
  return '无法读取当前数据。请刷新重试；未确认的数据不会显示为零。'
}
export function storageBytes(value: string) {
  const bytes = BigInt(value)
  const units = ['字节', 'KiB', 'MiB', 'GiB', 'TiB', 'PiB', 'EiB']
  let unit = 0, scale = 1n
  while (unit < units.length - 1 && bytes >= scale * 1024n) { unit++; scale *= 1024n }
  return unit === 0 ? `${bytes.toLocaleString('zh-CN')} 字节` : `${(Number((bytes * 10n) / scale) / 10).toLocaleString('zh-CN')} ${units[unit]}`
}
