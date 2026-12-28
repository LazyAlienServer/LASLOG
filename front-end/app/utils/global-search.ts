import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import type { CsrfProof, Fetcher } from './api'
import { pageInstant, protectedCursor } from './protected-page'

export const searchTargets = {
  PEOPLE: { label: '成员', icon: 'users', path: '/people', api: '/api/v1/people', pagination: 'numbered' },
  SERVERS: { label: '服务器', icon: 'server', path: '/servers', api: '/api/v1/servers/available', pagination: 'all' },
  PROJECTS: { label: '项目', icon: 'cube', path: '/projects', api: '/api/v1/projects', pagination: 'cursor' },
  TASKS: { label: '任务', icon: 'check', path: '/projects/tasks', api: '/api/v1/projects/tasks', pagination: 'numbered' },
  WORKS: { label: '作品', icon: 'file', path: '/works', api: '/api/v1/works/catalogue', pagination: 'cursor' },
  ANNOUNCEMENTS: { label: '公告', icon: 'bell', path: '/announcements', api: '/api/v1/announcements/browse', pagination: 'numbered' },
} as const
export type SearchSection = keyof typeof searchTargets
export const searchSections = Object.keys(searchTargets) as SearchSection[]

export interface SearchHit {
  id: string
  title: string
  summary?: string
  snippet?: string
  handle?: string
  defaultGameName?: string
  hasAvatar?: boolean
  projectId?: string
  projectName?: string
  state?: string
  projectType?: string
  businessStatus?: string
  lifecycle?: string
  authorLabel?: string
  coverFileId?: string
  scopeKind?: string
  scopeName?: string
  publishedAt?: string
}
export type SearchBlock = { status: 'DATA' | 'EMPTY' | 'RESTRICTED' | 'UNAVAILABLE', items: SearchHit[], hasMore: boolean }
export type SearchPreview = Partial<Record<SearchSection, SearchBlock>>
export const searchTermLimit = 120
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const privateFetch: Fetcher = (path, options) => fetch(path, { ...options, referrerPolicy: 'no-referrer' })
const fields = {
  PEOPLE: ['handle', 'defaultGameName', 'hasAvatar'], SERVERS: ['summary'],
  PROJECTS: ['projectType', 'businessStatus', 'lifecycle', 'snippet'], TASKS: ['projectId', 'projectName', 'state'],
  WORKS: ['coverFileId', 'authorLabel', 'projectName', 'snippet'], ANNOUNCEMENTS: ['scopeKind', 'scopeName', 'publishedAt', 'snippet'],
} as const satisfies Record<SearchSection, readonly (keyof SearchHit)[]>

export function normalizeSearchTerm(value: string) {
  return value.replace(/[\p{Z} ]+/gu, ' ').trim()
}

export function searchTermValid(term: string) {
  return !!term && [...term].length <= searchTermLimit && !/[\p{Cc}\p{Cs}]/u.test(term)
}

function invalid(): never { throw new Error('Invalid search response') }
function resource(value: unknown): string {
  if (typeof value !== 'string' || !uuid.test(value)) return invalid()
  return value.toLowerCase()
}

function result(section: SearchSection, value: unknown): SearchHit {
  if (!isRecord(value) || typeof value.title !== 'string' || !value.title || value.title.length > 256
    || Object.keys(value).some(key => key !== 'id' && key !== 'title' && !(fields[section] as readonly string[]).includes(key))) return invalid()
  const item: SearchHit = { id: resource(value.id), title: value.title }
  for (const key of fields[section]) {
    const field = value[key]
    if (field === null || field === undefined) continue
    switch (key) {
      case 'hasAvatar': if (typeof field !== 'boolean') return invalid(); item[key] = field; break
      case 'coverFileId': case 'projectId': item[key] = resource(field); break
      case 'publishedAt': if (!pageInstant(field)) return invalid(); item[key] = field; break
      default: if (typeof field !== 'string' || field.length > 8192) return invalid(); item[key] = field
    }
  }
  if (section === 'TASKS' && (!item.projectId || !item.projectName || !['TODO', 'IN_PROGRESS', 'BLOCKED', 'COMPLETED'].includes(item.state ?? ''))) return invalid()
  if (section === 'PEOPLE' && (!item.handle || typeof item.hasAvatar !== 'boolean')) return invalid()
  if (section === 'ANNOUNCEMENTS' && (!item.publishedAt || !['PLATFORM', 'SERVER', 'PROJECT'].includes(item.scopeKind ?? ''))) return invalid()
  return item
}

export function searchPreview(term: string, sections: readonly SearchSection[], csrf: CsrfProof, signal: AbortSignal) {
  const path = '/api/v1/overview/search' + (sections.length === searchSections.length ? '' : `?sections=${sections.join(',')}`)
  return requestJson(path, decodeEnvelope((data): SearchPreview => {
    if (!isRecord(data) || !isRecord(data.sections) || Object.keys(data.sections).length !== sections.length) return invalid()
    const output: SearchPreview = {}
    for (const section of sections) {
      const block = data.sections[section]
      if (!isRecord(block) || !Array.isArray(block.items) || block.items.length > 3 || typeof block.hasMore !== 'boolean') return invalid()
      const { status, hasMore } = block
      if (status !== 'DATA' && status !== 'EMPTY' && status !== 'RESTRICTED' && status !== 'UNAVAILABLE') return invalid()
      if ((status === 'DATA') !== !!block.items.length || (hasMore && block.items.length !== 3)) return invalid()
      const items = block.items.map(value => result(section, value))
      if (new Set(items.map(hit => searchHitKey(section, hit))).size !== items.length) return invalid()
      output[section] = { status, hasMore, items }
    }
    return output
  }), { method: 'POST', body: { q: term }, csrf, signal }, privateFetch)
}

function ownerResult(section: SearchSection, value: unknown): SearchHit {
  if (!isRecord(value)) return invalid()
  switch (section) {
    case 'PEOPLE': return result(section, { id: value.principalId, title: value.displayName ?? `@${value.handle}`, handle: value.handle, defaultGameName: value.defaultGameName, hasAvatar: value.hasAvatar })
    case 'SERVERS': return result(section, { id: value.serverId, title: value.name, summary: value.summary })
    case 'PROJECTS': return result(section, { id: value.projectId, title: value.name, projectType: value.projectType, businessStatus: value.businessStatus, lifecycle: value.lifecycle, snippet: value.rank === 4 ? value.summary : null })
    case 'TASKS': return result(section, { id: value.taskId, title: value.title, projectId: value.projectId, projectName: value.projectName, state: value.state })
    case 'WORKS': {
      const author = Array.isArray(value.authors) && isRecord(value.authors[0]) ? value.authors[0] : null
      const authorLabel = author?.displayName ?? (typeof author?.handle === 'string' ? '@' + author.handle : null)
      return result(section, { id: value.workId, title: value.title, coverFileId: value.coverFileId, projectName: value.projectName, authorLabel })
    }
    case 'ANNOUNCEMENTS': return result(section, { id: value.id, title: value.title, scopeKind: value.scopeKind, scopeName: value.scopeName, publishedAt: value.publishedAt, snippet: value.rank === 4 ? value.summary : null })
  }
}

export const searchPageSize = 20
export function ownerSearch(section: SearchSection, q: string, page: number, cursor: string | null, signal: AbortSignal) {
  const target = searchTargets[section]
  const query = new URLSearchParams({ q })
  if (target.pagination !== 'all') query.set('limit', String(searchPageSize))
  if (target.pagination === 'numbered') query.set('page', String(page))
  if (cursor) query.set('cursor', cursor)
  if (section === 'PEOPLE' || section === 'PROJECTS' || section === 'ANNOUNCEMENTS' || section === 'WORKS') query.set('sort', 'RELEVANCE')
  if (section === 'PEOPLE') query.set('relationship', 'MEMBER')
  if (section === 'WORKS') { query.set('state', 'PUBLISHED'); query.set('relationship', 'READABLE') }
  return requestJson(`${target.api}?${query}`, decodeEnvelope((data) => {
    if (!isRecord(data) || !Array.isArray(data.items) || data.items.length > (target.pagination === 'all' ? 100 : searchPageSize)) return invalid()
    if (section === 'SERVERS') {
      if (typeof data.qualificationOwnerAvailable !== 'boolean') return invalid()
      if (!data.qualificationOwnerAvailable) throw new ApiFailure('http', 503, 'SEARCH_SECTION_UNAVAILABLE')
    }
    const items = data.items.map(value => ownerResult(section, value))
    if (new Set(items.map(hit => searchHitKey(section, hit))).size !== items.length) return invalid()
    if (target.pagination === 'numbered') {
      const count = data.total
      if (typeof count !== 'number' || !Number.isSafeInteger(count) || count < items.length) return invalid()
      return { items, total: count, nextCursor: null }
    }
    return { items, total: null, nextCursor: target.pagination === 'cursor' ? protectedCursor(data.nextCursor) : null }
  }), { signal }, privateFetch)
}

export function searchHitKey(section: SearchSection, hit: SearchHit) {
  return section === 'TASKS' ? `${hit.projectId}:${hit.id}` : hit.id
}

export function searchHitRoute(section: SearchSection, hit: SearchHit) {
  switch (section) {
    case 'PEOPLE': return `/profiles/${hit.id}`
    case 'SERVERS': return `/servers/${hit.id}`
    case 'PROJECTS': return `/projects/${hit.id}`
    case 'TASKS': return { path: `/projects/${hit.projectId}`, query: { tab: 'tasks', task: hit.id } }
    case 'WORKS': return `/works/${hit.id}`
    case 'ANNOUNCEMENTS': return { path: '/announcements', query: { id: hit.id } }
  }
}

export function highlightSearchText(value: string, term: string) {
  const literals = [...new Set(term.split(' ').filter(Boolean))].sort((a, b) => b.length - a.length)
  if (!literals.length) return [{ value, match: false }]
  const pattern = new RegExp(literals.map(t => t.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|'), 'giu')
  const parts: { value: string, match: boolean }[] = []
  let start = 0
  for (const match of value.matchAll(pattern)) {
    if (match.index > start) parts.push({ value: value.slice(start, match.index), match: false })
    parts.push({ value: match[0], match: true })
    start = match.index + match[0].length
  }
  if (start < value.length) parts.push({ value: value.slice(start), match: false })
  return parts
}
