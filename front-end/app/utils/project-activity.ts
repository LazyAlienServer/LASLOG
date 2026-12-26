import { decodeEnvelope, isRecord, projectPostTag, requestJson } from './api'
import type { CsrfProof } from './api'
import { contentId, decodeLikeState } from './content-likes'
import type { LikeState } from './content-likes'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'
import { normalizeServerText } from './servers'

export const activityFilters = { ALL: '全部', POST: '成员动态', WORK: '作品发布', EVENT: '项目事件' } as const
export type ActivityFilter = keyof typeof activityFilters
export const activityEvents = { PROJECT_STARTED: '项目启动', PROJECT_COMPLETED: '项目完成', STAGE_COMPLETED: '阶段完成', MILESTONE_COMPLETED: '里程碑完成' } as const
export type ActivityItem = { id: string, occurredAt: string } & (
  { type: 'POST', author: string | null, body: string, imageIds: string[], editedAt: string | null, etag: string,
    likes: LikeState, canEdit: boolean, canRemove: boolean, canPin: boolean }
  | { type: 'WORK', title: string, summary: string | null, coverId: string | null, likes: LikeState }
  | { type: 'EVENT', title: string | null, event: keyof typeof activityEvents, progressId: string | null, completionId?: string }
)
export type ActivityPage = { items: ActivityItem[], pinned: Extract<ActivityItem, { type: 'POST' }> | null, canPost: boolean, readOnly: boolean, nextCursor: string | null }
const fail = (): never => { throw new Error('Invalid project activity projection') }
const id = (value: unknown) => contentId(value) ? value : fail()
const projectPath = (project: string) => '/api/v1/projects/' + id(project)
const postPath = (project: string, post: string) => projectPath(project) + '/posts/' + id(post)

function nullableText(value: unknown): string | null {
  return value == null ? null : typeof value === 'string' ? value : fail()
}

export function decodeActivityItem(value: unknown): ActivityItem {
  if (!isRecord(value) || !contentId(value.id) || !pageInstant(value.occurredAt)) return fail()
  const base = { id: value.id, occurredAt: value.occurredAt }
  if (value.type === 'POST') {
    if (typeof value.body !== 'string' || normalizeServerText(value.body, 2000, true, true) !== value.body
      || !Array.isArray(value.imageIds) || value.imageIds.length > 9 || !value.imageIds.every(contentId)
      || new Set(value.imageIds).size !== value.imageIds.length || !projectPostTag(value.etag, value.id)
      || (value.editedAt != null && !pageInstant(value.editedAt)) || typeof value.canEdit !== 'boolean'
      || typeof value.canRemove !== 'boolean' || typeof value.canPin !== 'boolean' || (value.canEdit && !value.canRemove)) return fail()
    return { ...base, type: value.type, author: nullableText(value.author), body: value.body, imageIds: value.imageIds, editedAt: value.editedAt ?? null,
      etag: value.etag, likes: decodeLikeState(value.likes), canEdit: value.canEdit, canRemove: value.canRemove, canPin: value.canPin }
  }
  if (value.type === 'WORK') {
    if (typeof value.title !== 'string' || !value.title || (value.coverId != null && !contentId(value.coverId))) return fail()
    return { ...base, type: value.type, title: value.title, summary: nullableText(value.summary), coverId: value.coverId ?? null, likes: decodeLikeState(value.likes) }
  }
  if (value.type !== 'EVENT' || typeof value.event !== 'string' || !Object.hasOwn(activityEvents, value.event)
    || (value.progressId != null && !contentId(value.progressId)) || value.likes != null
    || (value.completionId != null && (value.event !== 'PROJECT_COMPLETED' || !contentId(value.completionId)))) return fail()
  return { ...base, type: value.type, title: nullableText(value.title), event: value.event as keyof typeof activityEvents,
    progressId: value.progressId ?? null, ...(value.completionId != null ? { completionId: id(value.completionId) } : {}) }
}

export function decodeProjectActivity(value: unknown, filter: ActivityFilter): ActivityPage {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20
    || typeof value.canPost !== 'boolean' || typeof value.readOnly !== 'boolean' || (value.readOnly && value.canPost)) return fail()
  const items = value.items.map(decodeActivityItem)
  const pinned = value.pinned == null ? null : decodeActivityItem(value.pinned)
  const keys = new Set(items.map(item => item.type + ':' + item.id))
  if (items.length !== keys.size || (filter !== 'ALL' && items.some(item => item.type !== filter))
    || (pinned && (pinned.type !== 'POST' || keys.has('POST:' + pinned.id) || (filter !== 'ALL' && filter !== 'POST')))) return fail()
  return { items, pinned, canPost: value.canPost, readOnly: value.readOnly, nextCursor: protectedCursor(value.nextCursor ?? null) }
}

export function fetchProjectActivity(project: string, filter: ActivityFilter, cursor: string | null) {
  return requestJson(projectPath(project) + '/activity' + protectedPageQuery(cursor, 20) + '&filter=' + filter,
    decodeEnvelope(v => decodeProjectActivity(v, filter)))
}

export function fetchProjectPost(project: string, post: string) {
  return requestJson(postPath(project, post) + '?representation=versioned', decodeEnvelope((value, response) => {
    const row = decodeActivityItem(value)
    if (row.type !== 'POST' || row.id !== post || !/^"[0-9a-f]{64}"$/.test(response?.headers.get('ETag') ?? '')) return fail()
    return row
  }))
}

export function createProjectPost(project: string, body: string, imageIds: string[], key: string, csrf: CsrfProof, stagedPostId?: string) {
  return requestJson(projectPath(project) + '/posts', decodeEnvelope(value => {
    if (!isRecord(value)) return fail()
    return id(value.postId)
  }), { method: 'POST', body: { body, imageIds, ...(stagedPostId ? { stagedPostId: id(stagedPostId) } : {}) }, headers: { 'Idempotency-Key': key }, csrf })
}

export function mutateProjectPost(project: string, post: Extract<ActivityItem, { type: 'POST' }>, command: { body: string, imageIds: string[] } | { pinned: boolean } | { confirmed: true }, csrf: CsrfProof) {
  const path = postPath(project, post.id) + ('pinned' in command ? '/pin' : '')
  return requestJson(path, decodeEnvelope(value => {
    if (!isRecord(value) || Object.keys(value).length !== 0) return fail()
  }), { method: 'confirmed' in command ? 'DELETE' : 'PUT', body: command, headers: { 'If-Match': post.etag }, csrf })
}
