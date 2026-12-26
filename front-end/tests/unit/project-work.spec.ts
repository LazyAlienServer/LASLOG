import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchProjectWorkList, fetchWorkTask, prepareWorkCommand, submitWorkCommand } from '../../app/utils/project-work'
import { requestJson } from '../../app/utils/api'

const project = '019a0000-0000-7000-8000-000000000201'
const task = '019a0000-0000-7000-8000-000000000205'
const other = '019a0000-0000-7000-8000-000000000206'
const projectPath = `/api/v1/projects/${project}`
const taskPath = `${projectPath}/tasks/${task}`
const proof = { headerName: 'X-CSRF-TOKEN', token: 'fixture-proof' }
const hash = 'b'.repeat(64)
const tag = `"task-${task}-8-${hash}"`
const progressTag = `"progress-${project}-41"`
const date = '2026-12-24T06:00:00.123456Z'
const base = { projectId: project, taskId: task, stageId: null, title: '手动巡检', priority: 'HIGH', state: 'TODO', deadline: date, createdAt: date, updatedAt: date }
function reply(data: unknown, etag?: string) {
  return new Response(JSON.stringify({ data }), { headers: { 'Content-Type': 'application/json', ...(etag ? { ETag: etag } : {}) } })
}
afterEach(() => vi.unstubAllGlobals())

describe('V95 task transport', () => {
  it('accepts strong ETags only for the matching task or progress command paths', async () => {
    const transport = vi.fn(async () => reply(true))
    for (const [path, expected] of [[`${taskPath}/edit`, tag], [`${projectPath}/tasks`, progressTag], [`${projectPath}/progress/stages/${other}/move`, progressTag]]) {
      await requestJson(path!, value => value, { method: 'POST', csrf: proof, headers: { 'If-Match': expected } }, transport)
    }
    for (const [path, expected] of [[`${taskPath}/edit`, progressTag], [`${projectPath}/tasks`, tag], [`${taskPath}/edit`, tag.replace(task, other)], [`${taskPath}/edit`, `W/${tag}`], [`${taskPath}/edit`, '"v8"'], [`${taskPath}/authority`, tag], [`${taskPath}/edit?other=true`, tag]]) {
      await expect(requestJson(path!, value => value, { method: 'POST', csrf: proof, headers: { 'If-Match': expected } }, transport)).rejects.toThrow('Invalid expected version')
    }
    expect(transport).toHaveBeenCalledTimes(3)
  })

  it('keeps an untouched Markdown body and exact deadline on a priority-only change and rejects a mismatched receipt', async () => {
    const body = { title: '手动巡检', description: '## 开工\n\n   **车道**', stageId: null, participantCap: 2, deadline: date, priority: 'LOW' as const }
    const command = prepareWorkCommand(project, tag, { kind: 'taskEdit', taskId: task, input: body })
    const transport = vi.fn(async (path: string, init: RequestInit) => {
      expect(path).toBe(`${taskPath}/edit`)
      expect(new Headers(init.headers).get('If-Match')).toBe(tag)
      expect(new Headers(init.headers).get('Idempotency-Key')).toBe(command.key)
      expect(JSON.parse(String(init.body))).toEqual({ ...body, confirmed: true })
      return reply({ projectId: project, operationId: other, targetId: other, acceptedAt: date, action: 'PROJECT_TASK_EDITED', outcome: 'SUCCEEDED', repeated: false, notificationStatus: 'NOT_REQUIRED' })
    })
    vi.stubGlobal('fetch', transport)
    await expect(submitWorkCommand(command, proof)).rejects.toMatchObject({ kind: 'invalid-response' })
    expect(transport).toHaveBeenCalledTimes(1)
  })

  it('keeps outstanding, unassigned and ungrouped as independent project scopes', async () => {
    const execution = { canChangeState: false, canComplete: false, canReopen: false }
    const row = { ...base, businessStatus: 'IN_PROGRESS', lifecycle: 'ACTIVE', actions: execution }
    const fetcher = vi.fn(async (input: string) => {
      const url = new URL(input, 'https://example.test')
      expect(url.pathname).toBe(`${projectPath}/tasks`)
      expect(Object.fromEntries(url.searchParams)).toEqual({ page: '1', limit: '20', completion: 'OUTSTANDING', assignment: 'UNASSIGNED', grouping: 'UNGROUPED' })
      return reply({ total: 1, items: [{ ...row, stageId: other, state: 'COMPLETED' }] })
    })
    vi.stubGlobal('fetch', fetcher)
    await expect(fetchProjectWorkList(project, {
      page: 1, limit: 20, q: '', sort: 'PRIORITY', state: '', priority: '', due: 'ANY',
      completion: 'OUTSTANDING', assignment: 'UNASSIGNED', grouping: 'UNGROUPED',
    }, null)).rejects.toMatchObject({ kind: 'invalid-response' })
  })

  it('rejects mismatched detail revisions and partial pages rather than acting on them', async () => {
    const detail = { ...base, creatorId: null, description: null, participantCap: null, completedAt: null, completedBy: null, completionNote: null, revision: '9', participants: [], checklist: [], dependencies: [] }
    const transport = vi.fn()
      .mockResolvedValueOnce(reply(detail, tag))
      .mockResolvedValueOnce(reply({ items: [{ ...base, businessStatus: 'PREPARING', lifecycle: 'ACTIVE' }], total: 2 }))
    vi.stubGlobal('fetch', transport)
    await expect(fetchWorkTask(project, task)).rejects.toMatchObject({ kind: 'invalid-response' })
    await expect(fetchProjectWorkList(project, { page: 1, limit: 20, q: '', sort: 'PRIORITY', state: '', priority: '', due: 'ANY' }, null)).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})
