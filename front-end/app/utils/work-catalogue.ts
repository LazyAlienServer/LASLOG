import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { decodeLikeState } from './content-likes'
import type { LikeState } from './content-likes'
import { pageInstant, protectedCursor } from './protected-page'
import { isWorkId } from './works'
import type { WorkRelationship, WorkState } from './works'

export type WorkSort = '' | 'PUBLISHED_DESC' | 'UPDATED_DESC' | 'PUBLISHED_ASC'
export type Tag = { key: string; label: string }
export type WorkFilters = { q: string; state: WorkState; relationship: WorkRelationship; sort: WorkSort; author: string; project?: string; person?: string; tags: Tag[]; anyTag: boolean }
export type WorkCard = {
  workId: string; ownerType: 'PERSONAL' | 'PROJECT'; projectName: string | null; title: string; summary: string | null
  state: WorkState; firstPublishedAt: string | null; updatedAt: string; coverFileId: string | null
  authors: { handle: string | null; displayName: string | null }[]; authorCount: number; tags: Tag[]; likes: LikeState | null
}
export type CataloguePage = { items: WorkCard[]; nextCursor: string | null }
const catalogue = '/api/v1/works/catalogue'

export function workTag(value: string): Tag {
  if (/[\p{Cs}\p{Cc}\u2028\u2029]/u.test(value.replaceAll('\t', '')) || value.length > 512) throw new Error('标签不可含控制字符。')
  const label = value.replace(/[\p{Z}\t]+/gu, ' ').trim()
  if (!label || [...label].length > 32) throw new Error('标签须为 1–32 字。')
  const key = label.replace(/[Ａ-Ｚａ-ｚ０-９]/g, char => String.fromCharCode(char.charCodeAt(0) - 0xfee0)).replace(/[A-Z]/g, char => char.toLowerCase())
  return { key, label }
}

function tag(value: unknown): Tag {
  if (!isRecord(value) || typeof value.label !== 'string' || typeof value.key !== 'string') throw new Error('Invalid tag')
  const result = workTag(value.label)
  if (result.key !== value.key || result.label !== value.label) throw new Error('Invalid tag')
  return result
}

const text = (value: unknown): value is string | null => value === null || typeof value === 'string'
const handle = (value: unknown): value is string => typeof value === 'string' && value.length >= 3 && value.length <= 32 && /^[a-z0-9]+(?:[-_][a-z0-9]+)*$/.test(value)

export function decodeWorkCard(value: unknown, state: WorkState): WorkCard {
  if (!isRecord(value) || !isWorkId(value.workId) || typeof value.title !== 'string' || !text(value.summary)
    || (value.ownerType !== 'PERSONAL' && value.ownerType !== 'PROJECT') || !text(value.projectName) || value.state !== state
    || !pageInstant(value.updatedAt) || (value.firstPublishedAt !== null && !pageInstant(value.firstPublishedAt))
    || (value.coverFileId !== null && !isWorkId(value.coverFileId)) || !Array.isArray(value.authors) || !Array.isArray(value.tags)
    || value.authors.length > 3 || value.tags.length > 5 || typeof value.authorCount !== 'number' || !Number.isSafeInteger(value.authorCount)
    || value.authorCount < 0 || Math.min(3, value.authorCount) !== value.authors.length || Object.hasOwn(value, 'body')) throw new Error('Invalid catalogue card')
  const authors = value.authors.map((author) => {
    if (!isRecord(author) || (author.handle !== null && !handle(author.handle)) || !text(author.displayName) || (!author.handle && !author.displayName)) throw new Error('Invalid author')
    return { handle: author.handle, displayName: author.displayName }
  })
  const likes = value.likes == null ? null : decodeLikeState(value.likes)
  if ((state === 'DRAFT' && likes !== null) || (state === 'ARCHIVED' && likes?.canLike)) throw new Error('Invalid catalogue likes')
  return { workId: value.workId, ownerType: value.ownerType, projectName: value.projectName, title: value.title, summary: value.summary, state, firstPublishedAt: value.firstPublishedAt, updatedAt: value.updatedAt, coverFileId: value.coverFileId, authors, authorCount: value.authorCount, tags: value.tags.map(tag), likes }
}

export function fetchWorkCatalogue(scope: WorkFilters, cursor: string | null, signal: AbortSignal, anchor?: string): Promise<CataloguePage> {
  const query = new URLSearchParams({ limit: '20', state: scope.state, relationship: scope.relationship })
  if (scope.q) query.set('q', scope.q)
  if (scope.sort) query.set('sort', scope.sort)
  if (scope.author) query.set('author', scope.author)
  if (scope.project) query.set('project', scope.project)
  if (scope.person) query.set('person', scope.person)
  if (scope.tags.length) query.set('tags', JSON.stringify(scope.tags.map(item => item.key)))
  if (scope.anyTag) query.set('tagMatch', 'ANY')
  if (cursor) query.set('cursor', cursor)
  if (anchor) query.set('anchor', anchor)
  return requestJson(`${catalogue}?${query}`, decodeEnvelope((data) => {
    if (!isRecord(data) || !Array.isArray(data.items) || data.items.length > 20) throw new Error('Invalid catalogue page')
    const items = data.items.map(value => decodeWorkCard(value, scope.state))
    if (new Set(items.map(item => item.workId)).size !== items.length || (anchor && items[0]?.workId !== anchor)) throw new Error('Invalid catalogue position')
    return { items, nextCursor: protectedCursor(data.nextCursor) }
  }), { signal })
}

export function fetchWorkTagSuggestions(q: string, scope: { project?: string; person?: string; state?: WorkState }, signal: AbortSignal) {
  const query = new URLSearchParams({ q })
  if (scope.project) query.set('project', scope.project)
  if (scope.person) query.set('person', scope.person)
  if (scope.state) query.set('state', scope.state)
  return requestJson(`${catalogue}/tags?${query}`, decodeEnvelope((data) => {
    if (!isRecord(data) || !Array.isArray(data.items) || data.items.length > 10) throw new Error('Invalid tag choices')
    return data.items.map(tag)
  }), { signal })
}

export function fetchWorkTags(id: string, version: string, signal: AbortSignal) {
  return requestJson(`/api/v1/works/${id}/tags`, decodeEnvelope((data, response) => {
    if (!isRecord(data) || data.version !== version || response?.headers.get('ETag') !== `"v${version}"`) throw new ApiFailure('http', 412, 'VERSION_CONFLICT')
    if (!Array.isArray(data.items) || data.items.length > 5) throw new Error('Invalid work tags')
    return data.items.map((item) => {
      if (typeof item !== 'string') throw new Error('Invalid work tag')
      return workTag(item)
    })
  }), { signal })
}
