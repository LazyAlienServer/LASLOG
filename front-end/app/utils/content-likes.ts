import { decodeEnvelope, isRecord, requestJson } from './api'
import { pageInstant, protectedCursor, protectedPageQuery } from './protected-page'
import type { CsrfProof } from './api'

export type LikeState = { count: string, likedByMe: boolean, canLike: boolean, canSeePeople: boolean }
export type LikeTarget = { kind: 'WORK', id: string } | { kind: 'PROJECT_POST', id: string, project: string }
export type Liker = { principalId: string, displayName: string | null, handle: string, likedAt: string }
export type LikeNoticeKind = 'WORK_LIKES' | 'PROJECT_POST_LIKES'
export const contentId = (v: unknown): v is string => typeof v === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(v)
const count = (v: unknown): v is string => typeof v === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(v) && BigInt(v) <= 9223372036854775807n
const fail = (): never => { throw new Error('Invalid like projection') }
const handle = (v: unknown): v is string => typeof v === 'string' && /^[a-z0-9]+(?:[-_][a-z0-9]+)*$/i.test(v)
function likePath(target: LikeTarget) {
  if (!contentId(target.id) || (target.kind === 'PROJECT_POST' && !contentId(target.project))) return fail()
  return target.kind === 'WORK' ? '/api/v1/works/' + target.id : '/api/v1/projects/' + target.project + '/posts/' + target.id
}

export function decodeLikeState(value: unknown): LikeState {
  if (!isRecord(value) || !count(value.count) || typeof value.likedByMe !== 'boolean' || typeof value.canLike !== 'boolean'
    || typeof value.canSeePeople !== 'boolean' || (value.canLike && !value.canSeePeople) || (value.likedByMe && value.count === '0')) return fail()
  return { count: value.count, likedByMe: value.likedByMe, canLike: value.canLike, canSeePeople: value.canSeePeople }
}

export function setLike(target: LikeTarget, desired: boolean, csrf: CsrfProof) {
  return requestJson(likePath(target) + '/like', decodeEnvelope(value => {
    const state = decodeLikeState(value)
    if (state.likedByMe !== desired || !state.canLike) return fail()
    return state
  }), { method: 'PUT', body: { liked: desired }, csrf })
}

export function fetchLikers(target: LikeTarget, cursor: string | null) {
  return requestJson(likePath(target) + '/likes' + protectedPageQuery(cursor, 20), decodeEnvelope(value => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20) return fail()
    const items = value.items.map((person): Liker => {
      if (!isRecord(person) || !contentId(person.principalId) || (person.displayName != null && typeof person.displayName !== 'string')
        || !handle(person.handle) || !pageInstant(person.likedAt)) return fail()
      return { principalId: person.principalId, displayName: person.displayName ?? null, handle: person.handle, likedAt: person.likedAt }
    })
    if (new Set(items.map(person => person.principalId)).size !== items.length) return fail()
    return { items, nextCursor: protectedCursor(value.nextCursor ?? null) }
  }))
}

export function fetchLikeNotice(kind: LikeNoticeKind, event: string) {
  if (!contentId(event)) return fail()
  const path = kind === 'WORK_LIKES' ? '/api/v1/me/work-like-notices/' : '/api/v1/me/post-like-notices/'
  return requestJson(path + event, decodeEnvelope(value => {
    if (!isRecord(value) || !isRecord(value.summary)) return fail()
    const { currentCount, windowCount, recentLikers } = value.summary
    if (!count(currentCount) || !count(windowCount) || BigInt(windowCount) > BigInt(currentCount)
      || !Array.isArray(recentLikers) || recentLikers.length > 3) return fail()
    const recent = recentLikers.map((person) => {
      if (!isRecord(person) || !handle(person.handle)
        || (person.displayName !== null && typeof person.displayName !== 'string')) return fail()
      return { handle: person.handle, displayName: person.displayName }
    })
    if (kind === 'WORK_LIKES' && contentId(value.workId)) {
      return { currentCount, windowCount, recent, path: '/works?work=' + value.workId }
    }
    if (kind === 'PROJECT_POST_LIKES' && contentId(value.projectId) && contentId(value.postId)) {
      return { currentCount, windowCount, recent, path: '/projects/' + value.projectId + '?tab=activity&post=' + value.postId }
    }
    return fail()
  }))
}
