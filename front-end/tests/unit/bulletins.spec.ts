import { afterEach, expect, it, vi } from 'vitest'
import { bulletinCreationScope, fetchBulletins, fixedBulletinScope, readAnnouncementConfirmation } from '../../app/utils/bulletins'
import type { BulletinFilters } from '../../app/utils/bulletins'

const scope = '00000000-0000-4000-8000-000000000001'
const other = '00000000-0000-4000-8000-000000000002'
const revision = '00000000-0000-4000-8000-000000000003'
const filters: BulletinFilters = { kind: 'PROJECT', id: scope, q: '', sort: 'NEWEST', archived: false, state: '', priority: '' }
const summary = { revisionId: revision, eligible: 3, confirmed: 1, pending: 2 }
const row = { id: other, scopeKind: 'PROJECT', scopeId: scope, scopeName: '红石项目', title: '发布说明', state: 'PUBLISHED', updatedAt: '2026-12-22T00:00:00Z', pinPosition: null, priority: 'IMPORTANT', confirmation: null }

function respond(data: unknown) {
  const fetch = vi.fn(async () => Response.json({ data }))
  vi.stubGlobal('fetch', fetch)
  return fetch
}
afterEach(() => vi.unstubAllGlobals())

it('never loads a fixed project as a server, platform or global scope', async () => {
  expect(fixedBulletinScope(scope, other)).toBeNull()
  expect(fixedBulletinScope(undefined, 'invalid')).toBeNull()
  const project = fixedBulletinScope(undefined, scope)
  if (!project) throw new Error('Expected an exact project scope')
  const fetch = respond({ canManage: true })
  await bulletinCreationScope('polls', project)
  expect(fetch).toHaveBeenCalledWith(`/api/v1/polls/creation-scope?scopeKind=PROJECT&scopeId=${scope}`, expect.objectContaining({ method: 'GET' }))
  respond({ total: 1, items: [{ ...row, scopeId: other }] })
  await expect(fetchBulletins('announcements', false, filters, 1)).rejects.toMatchObject({ kind: 'invalid-response' })
})

it('rejects a row outside the selected lifecycle or priority', async () => {
  respond({ total: 1, items: [row] })
  await expect(fetchBulletins('announcements', false, { ...filters, state: 'ARCHIVED' }, 1)).rejects.toMatchObject({ kind: 'invalid-response' })
  await expect(fetchBulletins('announcements', false, { ...filters, priority: 'URGENT' }, 1)).rejects.toMatchObject({ kind: 'invalid-response' })
  const fetch = respond({ total: 1, items: [{ ...row, state: 'ARCHIVED' }] })
  await expect(fetchBulletins('announcements', false, { ...filters, state: 'ARCHIVED', priority: 'IMPORTANT' }, 1, 50)).resolves.toMatchObject({ total: 1 })
  expect(fetch).toHaveBeenCalledWith(expect.stringMatching(/limit=50.*state=ARCHIVED.*priority=IMPORTANT/), expect.anything())
})

it('rejects manager-only progress in a browse response and mismatched revisions in a summary response', async () => {
  respond({ total: 1, items: [{ ...row, confirmation: summary }] })
  await expect(fetchBulletins('announcements', false, filters, 1)).rejects.toMatchObject({ kind: 'invalid-response' })
  await expect(fetchBulletins('announcements', true, filters, 1)).resolves.toMatchObject({ items: [{ confirmation: summary }] })
  respond(summary)
  await expect(readAnnouncementConfirmation(other, scope)).rejects.toMatchObject({ kind: 'invalid-response' })
})
