import { afterEach, expect, it, vi } from 'vitest'
import { fetchOverview } from '../../app/utils/overview'
import { fetchPersonProjects, fetchPersonSummary, projectUpdateLabel } from '../../app/utils/person-overview'

const person = '019a0000-0000-7000-8000-000000000031'
const project = '019a0000-0000-7000-8000-000000000032'
const at = '2026-12-26T08:00:00Z'
const signal = new AbortController().signal
const totals = { personalWorks: 0, participatingWorks: 2, projects: 1, receivedLikes: 0 }
const row = { projectId: project, name: '图书馆修复', lifecycle: 'ACTIVE', projectType: 'ENGINEERING', businessStatus: 'PREPARING', relationship: 'MEMBER', activityAt: at }

function respond(data: unknown) {
  const fetcher = vi.fn(async () => Response.json({ data }))
  vi.stubGlobal('fetch', fetcher)
  return fetcher
}
afterEach(() => vi.unstubAllGlobals())

it('preserves confirmed profile zeros and rejects a missing metric or out-of-scope preview', async () => {
  respond({ totals, works: [], projects: [] })
  await expect(fetchPersonSummary(person, false, signal)).resolves.toMatchObject({ totals })
  respond({ totals: { ...totals, personalWorks: null }, works: [], projects: [] })
  await expect(fetchPersonSummary(person, false, signal)).rejects.toMatchObject({ kind: 'invalid-response' })
  respond({ totals, works: [], projects: [row] })
  await expect(fetchPersonSummary(person, false, signal)).rejects.toMatchObject({ kind: 'invalid-response' })
})

it('blocks a project page response that ignores a requested filter', async () => {
  const fetcher = respond({ items: [row], nextCursor: null })
  await expect(fetchPersonProjects(person, { lifecycle: 'ARCHIVED', relationship: 'OWNER' }, 'pageOne', signal)).rejects.toMatchObject({ kind: 'invalid-response' })
  expect(fetcher).toHaveBeenCalledWith(`/api/v1/profiles/${person}/projects?limit=20&lifecycle=ARCHIVED&relationship=OWNER&cursor=pageOne`, expect.objectContaining({ cache: 'no-store' }))
})

it('never accepts the rollup of a different project in a current home card', async () => {
  const empty = { status: 'EMPTY', items: [] }
  respond({ entry: { principalId: person, relationship: 'MEMBER', administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } },
    sections: { PROFILE: empty, IDENTITIES: empty, SERVERS: empty, WORKS: empty, ANNOUNCEMENTS: empty, MANAGEMENT: empty, PROJECTS: { status: 'DATA', items: [{
      id: project, title: '图书馆修复', detail: 'ACTIVE', at,
      project: { type: 'ENGINEERING', businessStatus: 'PREPARING', relationship: 'MEMBER', ongoingTasks: null,
        progress: { projectId: person, projectType: 'ENGINEERING', lastActivity: at, primary: null,
          engineeringTasks: { total: 0, completed: 0, percent: null }, overallPercent: null } },
    }] } },
  })
  await expect(fetchOverview()).rejects.toMatchObject({ kind: 'invalid-response' })
})

it('uses hours for elapsed updates and gives skewed timestamps a precise local date, never a future interval', () => {
  expect(projectUpdateLabel(at, Date.parse('2026-12-26T10:15:00Z'))).toBe('2小时前')
  expect(projectUpdateLabel(at, Date.parse('2026-12-26T05:45:00Z'))).toBe('2026年12月26日 16:00')
})
