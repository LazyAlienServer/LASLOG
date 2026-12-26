import { decodeEnvelope, isRecord, requestJson } from './api'
import { decodeEntry } from './entry'
import { optionalGameName } from './profile-activity'
import { projectRelationships } from './person-overview'
import { decodeProjectState } from './project-state'
import type { ProjectState } from './project-state'
import { decodePrimaryProgress } from './project-work'
import type { PrimaryProgress } from './project-work'
import { pageInstant } from './protected-page'
import { decodeWorkspaceActions } from './workspace-actions'
import type { WorkspaceActions } from './workspace-actions'

const limits = { PROFILE: 1, IDENTITIES: 3, SERVERS: 6, PROJECTS: 3, WORKS: 3, ANNOUNCEMENTS: 5, MANAGEMENT: 2 } as const
export type Section = keyof typeof limits
export type SummaryCard = {
  id: string, title: string | null, detail: string | null, at: string | null,
  gameName?: string, defaultDisplay?: boolean, hasAvatar?: boolean, project?: ProjectSummary,
}
type ProjectSummary = ProjectState & {
  relationship: keyof typeof projectRelationships, progress: PrimaryProgress | null, ongoingTasks: number | null, coverId: string | null,
}
type OwnSummary = { bio: string | null, projects: number | null, works: number | null, likes: number | null }
export type SummaryBlock = { status: 'DATA' | 'EMPTY' | 'UNAVAILABLE' | 'RESTRICTED', items: SummaryCard[], summary?: OwnSummary }
export type Overview = { entry: ReturnType<typeof decodeEntry>, sections: Partial<Record<Section, SummaryBlock>>, actions: WorkspaceActions | null }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function invalid(): never { throw new Error('Invalid workspace overview') }

function nullableCount(value: unknown) {
  if (value === null) return null
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) return invalid()
  return value
}

function ownSummary(value: unknown): OwnSummary {
  if (!isRecord(value) || !(value.bio === null || typeof value.bio === 'string')) return invalid()
  return { bio: value.bio, projects: nullableCount(value.projects), works: nullableCount(value.works), likes: nullableCount(value.likes) }
}

function card(value: unknown, section: Section): SummaryCard {
  if (!isRecord(value) || typeof value.id !== 'string' || !uuid.test(value.id)) return invalid()
  const title = value.title ?? null, detail = value.detail ?? null, at = value.at ?? null
  if ((section !== 'PROFILE' || title !== null) && typeof title !== 'string') return invalid()
  if (section === 'MANAGEMENT' && !['PLATFORM', 'SERVER', 'PROJECT'].includes(String(title))) return invalid()
  if (detail !== null && typeof detail !== 'string') return invalid()
  if (at !== null && !pageInstant(at)) return invalid()
  const result: SummaryCard = { id: value.id, title, detail, at }
  if (section === 'IDENTITIES') {
    if (title !== 'PREMIUM' && title !== 'OFFLINE') return invalid()
    if (value.defaultDisplay !== undefined && typeof value.defaultDisplay !== 'boolean') return invalid()
    result.gameName = optionalGameName(value.gameName)
    result.defaultDisplay = value.defaultDisplay
  } else if (section === 'PROFILE') {
    if (value.hasAvatar !== undefined && typeof value.hasAvatar !== 'boolean') return invalid()
    result.hasAvatar = value.hasAvatar
  } else if (section === 'PROJECTS' && value.project !== undefined) {
    const data = value.project
    if (!isRecord(data) || (detail !== 'ACTIVE' && detail !== 'ARCHIVED') || !at
      || typeof data.relationship !== 'string' || !Object.hasOwn(projectRelationships, data.relationship)) return invalid()
    const state = decodeProjectState({ projectType: data.type, businessStatus: data.businessStatus })
    const ongoingTasks = nullableCount(data.ongoingTasks)
    if ((state.projectType === 'LONG_TERM') !== (ongoingTasks !== null)) return invalid()
    if ((state.projectType === null) !== (data.progress === null)) return invalid()
    const coverId = data.coverId ?? null
    if (coverId !== null && (typeof coverId !== 'string' || !uuid.test(coverId))) return invalid()
    result.project = { ...state, ongoingTasks, coverId, relationship: data.relationship as ProjectSummary['relationship'],
      progress: state.projectType ? decodePrimaryProgress(data.progress, result.id, state.projectType) : null }
  }
  return result
}

function fetchSections(requested: Section[], includeActions: boolean, signal?: AbortSignal) {
  const query = [...requested, ...(includeActions ? ['ACTIONS'] : [])].join(',')
  return requestJson('/api/v1/overview/home?sections=' + query, decodeEnvelope((value): Overview => {
    if (!isRecord(value) || !isRecord(value.sections)) return invalid()
    const entry = decodeEntry(value.entry)
    const sections: Overview['sections'] = {}
    for (const name of requested) {
      const block = value.sections[name]
      if (!isRecord(block) || !Array.isArray(block.items) || block.items.length > limits[name]) return invalid()
      const { status } = block
      if (status !== 'DATA' && status !== 'EMPTY' && status !== 'UNAVAILABLE' && status !== 'RESTRICTED') return invalid()
      if ((status === 'DATA') !== (block.items.length > 0) || (entry.initialization.state !== 'READY' && status !== 'RESTRICTED')) return invalid()
      const items = block.items.map(item => card(item, name))
      if ((name === 'MANAGEMENT' || name === 'PROFILE') && items.some(item => item.id !== entry.principalId)) return invalid()
      sections[name] = { status, items, ...(name === 'PROFILE' && status === 'DATA' && block.summary !== undefined
        ? { summary: ownSummary(block.summary) } : {}) }
    }
    const actions = includeActions && entry.principalId && value.actions !== undefined ? decodeWorkspaceActions(value.actions, entry.principalId) : null
    return { entry, sections, actions }
  }), { signal })
}

export function fetchOverview(section?: Section) {
  return section ? fetchSections([section], false) : fetchSections(Object.keys(limits) as Section[], true)
}

export async function fetchActionPreview(principal: string, signal: AbortSignal) {
  const result = await fetchSections([], true, signal)
  if (result.entry.principalId !== principal || !result.actions) return invalid()
  return result.actions
}
