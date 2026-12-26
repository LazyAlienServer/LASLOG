import { decodeEnvelope, isRecord, requestJson } from './api'
import { decodeProjectState } from './project-state'
import type { ProjectFilters, ProjectState } from './project-state'
import { pageInstant, protectedCursor } from './protected-page'
import { decodeWorkCard } from './work-catalogue'
import { isWorkId } from './works'

export const projectRelationships = { OWNER: '负责人', ADMINISTRATOR: '项目管理员', MEMBER: '项目成员' } as const

const absoluteUpdate = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Shanghai' })
const relativeUpdate = new Intl.RelativeTimeFormat('zh-CN')

export function projectUpdateLabel(at: string, now = Date.now()) {
  const age = (now - Date.parse(at)) / 1000
  if (age < 0 || age >= 604800) return absoluteUpdate.format(new Date(at))
  if (age < 60) return '刚刚'
  if (age < 3600) return relativeUpdate.format(-Math.floor(age / 60), 'minute')
  if (age < 86400) return relativeUpdate.format(-Math.floor(age / 3600), 'hour')
  return relativeUpdate.format(-Math.floor(age / 86400), 'day')
}
export type PersonProjectFilters = Omit<ProjectFilters, 'q'> & { relationship?: keyof typeof projectRelationships }
export type PersonProject = ProjectState & {
  projectId: string, name: string, lifecycle: 'ACTIVE' | 'ARCHIVED', relationship: keyof typeof projectRelationships, activityAt: string,
}

function invalid(): never { throw new Error('Invalid community profile projection') }
function count(value: unknown): number {
  return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0 ? value : invalid()
}
function base(person: string) {
  if (!isWorkId(person)) return invalid()
  return `/api/v1/profiles/${person}`
}
function project(value: unknown): PersonProject {
  if (!isRecord(value) || !isWorkId(value.projectId) || typeof value.name !== 'string' || !value.name.trim()
    || (value.lifecycle !== 'ACTIVE' && value.lifecycle !== 'ARCHIVED') || !pageInstant(value.activityAt)
    || typeof value.relationship !== 'string' || !Object.hasOwn(projectRelationships, value.relationship)) return invalid()
  return { ...decodeProjectState(value), projectId: value.projectId, name: value.name,
    lifecycle: value.lifecycle, relationship: value.relationship as PersonProject['relationship'], activityAt: value.activityAt }
}
function projectRows(value: unknown, limit: number) {
  if (!Array.isArray(value) || value.length > limit) return invalid()
  const items = value.map(project)
  if (new Set(items.map(item => item.projectId)).size !== items.length) return invalid()
  return items
}

export function fetchPersonSummary(person: string, previews: boolean, signal: AbortSignal) {
  return requestJson(`${base(person)}/community-summary${previews ? '' : '?preview=false'}`, decodeEnvelope((value) => {
    if (!isRecord(value) || !isRecord(value.totals) || !Array.isArray(value.works) || value.works.length > (previews ? 3 : 0)) return invalid()
    const totals = { personalWorks: count(value.totals.personalWorks), participatingWorks: count(value.totals.participatingWorks),
      projects: count(value.totals.projects), receivedLikes: count(value.totals.receivedLikes) }
    const works = value.works.map(item => decodeWorkCard(item, 'PUBLISHED'))
    const projects = projectRows(value.projects, previews ? 3 : 0)
    if (new Set(works.map(work => work.workId)).size !== works.length) return invalid()
    return { totals, works, projects }
  }), { signal })
}

export function fetchPersonProjects(person: string, filters: PersonProjectFilters, cursor: string | null, signal: AbortSignal) {
  const query = new URLSearchParams({ limit: '20' })
  for (const [name, value] of Object.entries(filters)) if (value) query.set(name, value)
  if (cursor) query.set('cursor', cursor)
  return requestJson(`${base(person)}/projects?${query}`, decodeEnvelope((value) => {
    if (!isRecord(value)) return invalid()
    const items = projectRows(value.items, 20)
    if (items.some(row => filters.lifecycle && row.lifecycle !== filters.lifecycle
      || filters.projectType && (row.projectType ?? 'UNCLASSIFIED') !== filters.projectType
      || filters.businessStatus && (row.businessStatus ?? 'UNCLASSIFIED') !== filters.businessStatus
      || filters.relationship && row.relationship !== filters.relationship)) return invalid()
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }), { signal })
}
