import { ApiFailure, decodeEnvelope, requestJson } from './api'
import type { CsrfProof, Fetcher } from './api'
import { projectCompletionWrite } from './project-completion'
import { readAnnouncements } from './announcements'
import type { Scope } from './announcements'
import { fetchProof } from './csrf'
import { fetchPeoplePage } from './people'
import { listPolls } from './polls'
import { fetchProjects } from './projects'
import { fetchProjectWorkList, fetchWorkProgress } from './project-work'
import { decodeResourceProjection, resourceFromLocation } from './resource-references'
import { projectResource, resourceKey, resourceKinds } from './resource-picker'
import type { ResourceKey, ResourceKind, ResourcePickerAdapter, ResourceProjection } from './resource-picker'
import { fetchAvailableServers } from './server-rules'
import { fetchWorkCatalogue } from './work-catalogue'

type Owner = { kind: 'work' | 'announcement' | 'poll', id: string, bulletinScope?: Scope }
  | { kind: 'description' | 'task' | 'task-completion' | 'stage', projectId: string, id?: string }
  | { kind: 'project-completion', projectId: string, projectName: string, sessionRef: string }
type CandidatePage = { keys: ResourceKey[], next?: string }
export interface ReferenceAuthoring {
  picker: ResourcePickerAdapter
  resolve: (targets: readonly ResourceKey[], signal: AbortSignal) => Promise<readonly ResourceProjection[]>
}

const roots = { work: 'works', announcement: 'announcements', poll: 'polls' } as const
const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i

export function scopedReferenceAuthoring(owner: Owner): ReferenceAuthoring {
  let endpoint: string
  let bulletinScope: Scope | undefined
  if ('projectId' in owner) {
    const { projectId, kind } = owner
    const id = 'id' in owner ? owner.id : undefined
    if (!uuid.test(projectId) || (id !== undefined && !uuid.test(id))) throw new Error('Invalid owner identity')
    const path = kind === 'project-completion' ? 'completions' : kind === 'description' ? 'media/description'
      : kind === 'stage' ? 'progress/stages' : 'tasks'
    const field = kind === 'task' ? '?field=description' : kind === 'task-completion' ? '?field=completion' : ''
    endpoint = `/api/v1/projects/${projectId}/${path}${id ? `/${id}` : ''}/reference-targets${field}`
    bulletinScope = { scopeKind: 'PROJECT', scopeId: projectId }
  } else {
    if (!uuid.test(owner.id)) throw new Error('Invalid owner identity')
    endpoint = `/api/v1/${roots[owner.kind]}/${owner.id}/reference-targets`
    bulletinScope = owner.bulletinScope
  }
  async function resolve(input: readonly ResourceKey[], signal: AbortSignal) {
    if (!input.length) return []
    signal.throwIfAborted()
    const requested = new Set(input.map(resourceKey))
    if (input.length > 100 || requested.size !== input.length || input.some(({ kind, id }) => !resourceKinds.includes(kind) || !uuid.test(id))) throw new Error('Invalid resource target')
    const lookup = (csrf: CsrfProof, fetcher?: Fetcher) => requestJson(endpoint, decodeEnvelope((value, response) => {
      if (response?.headers.has('ETag') || !Array.isArray(value) || value.length > input.length) throw new Error('Invalid resource lookup')
      const seen = new Set<string>()
      return value.map((row) => {
        const projection = decodeResourceProjection(row), key = resourceKey(projection)
        if (!requested.has(key) || seen.has(key)) throw new Error('Unrequested resource')
        seen.add(key)
        return projection
      })
    }), { method: 'POST', body: { targets: input.map(({ kind, id }) => ({ kind, id })) }, csrf, signal }, fetcher)
    if (owner.kind === 'project-completion') return projectCompletionWrite(owner.sessionRef, signal, lookup)
    const csrf = await fetchProof()
    signal.throwIfAborted()
    return lookup(csrf)
  }
  const picker: ResourcePickerAdapter = {
    kinds: resourceKinds,
    ...(owner.kind === 'project-completion' ? {
      initialProject: { kind: 'project', id: owner.projectId, title: owner.projectName },
    } : {}),
    async search(kind, query, project, next, signal) {
      const direct = !next && parseDirect(kind, query, project)
      if (direct) return { items: (await resolve([direct], signal)).filter(item => !projectResource(kind) || item.projectId === project?.id) }
      const candidate = projectResource(kind)
        ? await discoverPlanning(kind, query, project, next, signal) : await discover(kind, query, next, bulletinScope, signal)
      signal.throwIfAborted()
      const safe = await resolve(candidate.keys, signal)
      const filterLocally = kind !== 'user' && kind !== 'work' && kind !== 'task'
      const normalized = query.toLocaleLowerCase()
      return { items: filterLocally && normalized ? safe.filter(item => item.title.toLocaleLowerCase().includes(normalized)) : safe, next: candidate.next }
    },
    async qualify(target, signal) { return (await resolve([target], signal))[0] },
  }
  return { picker, resolve }
}

async function discoverPlanning(kind: ResourceKind, query: string, project: ResourceKey | undefined,
  next: string | undefined, signal: AbortSignal): Promise<CandidatePage> {
  if (project?.kind !== 'project') return { keys: [] }
  if (kind === 'task') {
    const page = next === undefined ? 1 : Number(next)
    if (!Number.isSafeInteger(page) || page < 1) throw new Error('Invalid task picker page')
    const limit = 20
    const result = await fetchProjectWorkList(project.id, { page, limit, q: query, sort: 'PRIORITY', state: '', priority: '', due: 'ANY' }, null, signal)
    return { keys: result.items.map(row => ({ kind, id: row.taskId })), next: page * limit < result.total ? String(page + 1) : undefined }
  }
  const progress = await fetchWorkProgress(project.id, signal)
  if (progress.projectType !== (kind === 'stage' ? 'ENGINEERING' : 'LONG_TERM')) return { keys: [] }
  return { keys: progress.stages.map(row => ({ kind, id: row.stageId })) }
}

function parseDirect(kind: ResourceKind, query: string, project: ResourceKey | undefined): ResourceKey | undefined {
  if (uuid.test(query)) return { kind, id: query.toLowerCase() }
  if (!import.meta.client) return
  const found = resourceFromLocation(query, location.origin)
  if (!found || (found.kind !== kind && !(kind === 'milestone' && found.kind === 'stage'))
    || (projectResource(kind) && found.projectId !== project?.id)) return
  return { kind, id: found.id }
}

async function discover(kind: ResourceKind, query: string, next: string | undefined, scope: Scope | undefined, signal: AbortSignal): Promise<CandidatePage> {
  signal.throwIfAborted()
  const cursor = next ?? null
  const bulletin = scope ?? { scopeKind: 'PLATFORM', scopeId: null }
  const keys = (ids: readonly string[], next: string | null = null) => ({ keys: ids.map(id => ({ id, kind })), next: next ?? undefined })
  try {
    switch (kind) {
      case 'user': {
        const index = next === undefined ? 1 : Number(next)
        if (!Number.isSafeInteger(index) || index < 1) throw new Error('Invalid user picker page')
        const limit = 20
        const page = await fetchPeoplePage(index, limit, 'HANDLE_ASC', query.replace(/^@/, ''), '', signal)
        return keys(page.items.map(person => person.principalId), index * limit < page.total ? String(index + 1) : null)
      }
      case 'project': {
        const page = await fetchProjects('READABLE', cursor, undefined, signal)
        return keys(page.items.map(project => project.projectId), page.nextCursor)
      }
      case 'work': {
        const page = await fetchWorkCatalogue({ q: query, state: 'PUBLISHED', relationship: 'READABLE', sort: '', author: '', tags: [], anyTag: false }, cursor, signal)
        return keys(page.items.map(work => work.workId), page.nextCursor)
      }
      case 'server': {
        return keys((await fetchAvailableServers(signal)).items.map(server => server.serverId))
      }
      case 'announcement': {
        const page = await readAnnouncements(bulletin, false, cursor, false, signal)
        return keys(page.items.map(item => item.announcementId), page.nextCursor)
      }
      case 'poll': {
        const page = await listPolls(bulletin.scopeKind, bulletin.scopeId ?? '', false, cursor, false, signal)
        return keys(page.items.map(item => item.id), page.cursor)
      }
      default: throw new Error('Missing project resource discovery')
    }
  } catch (error) {
    if (error instanceof ApiFailure && error.status === 404) return { keys: [] }
    throw error
  }
}
