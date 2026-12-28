import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { fetchCurrentBrowserSessionRef } from './browser-sessions'
import { fetchEntry } from './entry'
import { pageInstant, pageTimeKey, protectedCursor } from './protected-page'

export type GovernanceKind = 'projects' | 'works'
export interface GovernanceRow { id: string; title: string; kind: string | null; byline: string | null; project: string | null; state: string; visibility: string; suspended: boolean; deleting: boolean; communityVisible: boolean; count: number | null; at: string }
export interface GovernancePage { items: GovernanceRow[]; nextCursor: string | null }
export interface GovernanceReturn {
  target: string; login: string; filters: Record<string, string>; cursors: (string | null)[];
  index: number; y: number; labels: Record<string, string>; selected: GovernanceRow
}
export const governanceId = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(value)
const nullableText = (value: unknown): value is string | null => value === null || typeof value === 'string'

export async function checkPlatformGovernance() {
  const before = await fetchCurrentBrowserSessionRef()
  const entry = await fetchEntry()
  if (entry.relationship !== 'MEMBER' || !entry.principalId || !entry.administrator || entry.initialization.state !== 'READY') throw new ApiFailure('http', 403, 'ACCESS_DENIED')
  const after = await fetchCurrentBrowserSessionRef()
  if (!before || before !== after) throw new ApiFailure('http', 401, 'SESSION_EXPIRED')
  return { ref: before, principal: entry.principalId }
}

export function fetchPlatformGovernance(kind: GovernanceKind, filters: Readonly<Record<string, string>>, cursor: string | null, signal: AbortSignal) {
  const q = new URLSearchParams(filters)
  q.set('limit', '20')
  if (cursor) q.set('cursor', protectedCursor(cursor)!)
  return requestJson(`/api/v1/platform/${kind}?${q}`, decodeEnvelope((value): GovernancePage => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20) throw new Error('Invalid governance page')
    const items = value.items.map((row): GovernanceRow => {
      if (!isRecord(row)) throw new Error('Invalid governance row')
      if (kind === 'projects') {
        if (!governanceId(row.projectId) || typeof row.name !== 'string' || !nullableText(row.type) || !nullableText(row.ownerLabel)
          || typeof row.lifecycle !== 'string' || typeof row.visibility !== 'string' || typeof row.suspended !== 'boolean'
          || !nullableText(row.deletion) || typeof row.memberCount !== 'number' || !Number.isSafeInteger(row.memberCount)
          || row.memberCount < 0 || !pageInstant(row.createdAt)) throw new Error('Invalid project governance row')
        return { id: row.projectId, title: row.name, kind: row.type, byline: row.ownerLabel, project: null,
          state: row.lifecycle, visibility: row.visibility, suspended: row.suspended, deleting: row.deletion !== null,
          communityVisible: row.visibility === 'MEMBER_VISIBLE' && !row.suspended, count: row.memberCount, at: row.createdAt }
      }
      if (!governanceId(row.workId) || typeof row.title !== 'string' || typeof row.ownerType !== 'string'
        || !nullableText(row.authorLabel) || !nullableText(row.projectName) || typeof row.state !== 'string'
        || typeof row.visibility !== 'string' || typeof row.communityVisible !== 'boolean'
        || typeof row.deleting !== 'boolean' || !pageInstant(row.updatedAt)) throw new Error('Invalid work governance row')
      return { id: row.workId, title: row.title, kind: row.ownerType, byline: row.authorLabel, project: row.projectName,
        state: row.state, visibility: row.visibility, suspended: false, deleting: row.deleting,
        communityVisible: row.communityVisible, count: null, at: row.updatedAt }
    })
    if (new Set(items.map(row => row.id)).size !== items.length || items.some((row, index) => {
      const last = items[index - 1]
      if (!last) return false
      const current = pageTimeKey(row.at)
      const previous = pageTimeKey(last.at)
      return current > previous || current === previous && row.id >= last.id
    })) throw new Error('Invalid governance page order')
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }), { signal })
}
