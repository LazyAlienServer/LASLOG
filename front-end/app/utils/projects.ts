import { decodeEnvelope, isRecord, requestJson } from './api'
import { protectedCursor, pageInstant, protectedPageQuery, pageTimeKey } from './protected-page'
import { projectProfileText } from './project-profile'
import { decodeKnownPrincipal } from './known-principals'
import type { KnownPrincipal } from './known-principals'
import { decodeProjectState } from './project-state'
import type { ProjectFilters, ProjectState } from './project-state'
import { decodePrimaryProgress } from './project-work'
import type { PrimaryProgress } from './project-work'
export type ProjectRelationship = 'READABLE' | 'MANAGEABLE' | 'MINE'
export interface ProjectSummary extends ProjectState { projectId: string, name: string, summary: string | null, lifecycle: 'ACTIVE' | 'ARCHIVED', visibility: 'MEMBER_VISIBLE' | 'PROJECT_PRIVATE', createdAt: string, progress?: PrimaryProgress }
export interface ProjectPage { items: ProjectSummary[], nextCursor: string | null }
export interface ProjectGovernance { projectId: string, managementVersion: string, ownerSetVersion: string, lifecycle: ProjectSummary['lifecycle'], archiveReason: 'SOLE_OWNER_DELETED' | 'SOLE_OWNER_DEMOTED' | null, visibility: ProjectSummary['visibility'], visitorAdmission: boolean, suspension: { imposed: boolean, until: string | null } }
// memberManage describes a current authority source independently of mutable; platformReview also permits roster reads, never routine writes.
export interface ProjectAuthority { projectId: string, managementVersion: string, ownerSetVersion: string, relationship: 'OWNER' | 'ADMINISTRATOR' | 'MEMBER' | 'PLATFORM_REVIEW' | 'READER', readable: boolean, mutable: boolean, memberManage: boolean, profileUpdate: boolean, owner: boolean, platformReview: boolean, classificationAvailable: boolean, businessStatusManage: boolean, dailyAudit: boolean }
export interface ProjectMember extends KnownPrincipal { membershipId: string, joinedAt: string }
export interface ProjectMembers { items: ProjectMember[], nextCursor: string | null }
export interface ProjectCreation { member: boolean, creationSuspended: boolean, restrictionUntil: string | null }
export const projectUuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function decodeSummary(value: unknown): ProjectSummary {
  if (!isRecord(value) || typeof value.projectId !== 'string' || !projectUuid.test(value.projectId) || typeof value.lifecycle !== 'string' || !['ACTIVE', 'ARCHIVED'].includes(value.lifecycle) || typeof value.visibility !== 'string' || !['MEMBER_VISIBLE', 'PROJECT_PRIVATE'].includes(value.visibility) || !pageInstant(value.createdAt)) throw new Error('Invalid project selection projection')
  if (typeof value.name !== 'string' || (value.summary !== null && typeof value.summary !== 'string')) throw new Error('Missing approved project profile projection')
  const canonical = projectProfileText(value.name, value.summary as string | null)
  if (canonical.name !== value.name || canonical.summary !== value.summary) throw new Error('Noncanonical project list text')
  const projectId = value.projectId.toLowerCase()
  const state = decodeProjectState(value)
  if (value.progress !== undefined && !state.projectType) throw new Error('Unexpected unclassified project progress')
  const progress = value.progress !== undefined && state.projectType
    ? decodePrimaryProgress(value.progress, projectId, state.projectType) : undefined
  return { projectId, ...canonical, ...state, lifecycle: value.lifecycle as ProjectSummary['lifecycle'], visibility: value.visibility as ProjectSummary['visibility'], createdAt: value.createdAt, ...(progress ? { progress } : {}) }
}
function decodeProjects(value: unknown): ProjectPage {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid project page')
  const items = value.items.map(decodeSummary)
  if (new Set(items.map(row => row.projectId.toLowerCase())).size !== items.length || items.some((row, index) => index > 0 && (pageTimeKey(row.createdAt) > pageTimeKey(items[index - 1]!.createdAt) || (pageTimeKey(row.createdAt) === pageTimeKey(items[index - 1]!.createdAt) && row.projectId.toLowerCase() >= items[index - 1]!.projectId.toLowerCase())))) throw new Error('Invalid project page order')
  return { items, nextCursor: protectedCursor(value.nextCursor) }
}
export function fetchProjects(relationship: ProjectRelationship = 'READABLE', cursor: string | null = null, filters?: ProjectFilters, signal?: AbortSignal) {
  if (!['READABLE', 'MANAGEABLE', 'MINE'].includes(relationship)) throw new Error('Invalid project relationship')
  const query = new URLSearchParams(protectedPageQuery(cursor, 20))
  if (filters?.projectType) query.set('projectType', filters.projectType)
  if (filters?.businessStatus) query.set('businessStatus', filters.businessStatus)
  if (filters?.lifecycle) query.set('lifecycle', filters.lifecycle)
  if (filters?.q) query.set('q', filters.q)
  return requestJson(`/api/v1/projects?relationship=${relationship}&${query}`, decodeEnvelope(value => {
    const page = decodeProjects(value)
    if (page.items.some(item =>
      (filters?.projectType && (item.projectType ?? 'UNCLASSIFIED') !== filters.projectType)
      || (filters?.businessStatus && (item.businessStatus ?? 'UNCLASSIFIED') !== filters.businessStatus)
      || (filters?.lifecycle && item.lifecycle !== filters.lifecycle),
    )) throw new Error('Project page does not match filters')
    return page
  }), { signal })
}
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
function projectPath(projectId: string) {
  if (!projectUuid.test(projectId)) throw new Error('Invalid project reference')
  return `/api/v1/projects/${projectId.toLowerCase()}`
}
export function fetchProjectGovernance(projectId: string) {
  projectId = projectId.toLowerCase()
  return requestJson(`${projectPath(projectId)}/governance`, decodeEnvelope((value, response): ProjectGovernance => {
    if (!isRecord(value) || typeof value.projectId !== 'string' || value.projectId.toLowerCase() !== projectId || !revision(value.managementVersion) || !revision(value.ownerSetVersion) || typeof value.lifecycle !== 'string' || !['ACTIVE', 'ARCHIVED'].includes(value.lifecycle) || typeof value.visibility !== 'string' || !['MEMBER_VISIBLE', 'PROJECT_PRIVATE'].includes(value.visibility) || typeof value.visitorAdmission !== 'boolean' || !isRecord(value.suspension) || typeof value.suspension.imposed !== 'boolean' || (value.suspension.until !== null && !pageInstant(value.suspension.until)) || response?.headers.get('ETag') !== `"v${value.managementVersion}"`) throw new Error('Invalid stable project governance')
    if (value.archiveReason !== null && (typeof value.archiveReason !== 'string' || !['SOLE_OWNER_DELETED', 'SOLE_OWNER_DEMOTED'].includes(value.archiveReason))) throw new Error('Invalid stored project archive cause')
    return { projectId, managementVersion: value.managementVersion, ownerSetVersion: value.ownerSetVersion, lifecycle: value.lifecycle as ProjectSummary['lifecycle'], archiveReason: value.archiveReason as ProjectGovernance['archiveReason'], visibility: value.visibility as ProjectSummary['visibility'], visitorAdmission: value.visitorAdmission, suspension: { imposed: value.suspension.imposed, until: value.suspension.until as string | null } }
  }))
}
export function fetchProjectAuthority(projectId: string) {
  projectId = projectId.toLowerCase()
  return requestJson(`${projectPath(projectId)}/authority`, decodeEnvelope((value, response): ProjectAuthority => {
    if (!isRecord(value) || typeof value.projectId !== 'string' || value.projectId.toLowerCase() !== projectId || !revision(value.managementVersion) || !revision(value.ownerSetVersion) || typeof value.relationship !== 'string' || !['OWNER', 'ADMINISTRATOR', 'MEMBER', 'PLATFORM_REVIEW', 'READER'].includes(value.relationship) || ['readable', 'mutable', 'memberManage', 'profileUpdate', 'owner', 'platformReview'].some(key => typeof value[key] !== 'boolean') || response?.headers.has('ETag')) throw new Error('Invalid dynamic project authority')
    if (['classificationAvailable', 'businessStatusManage', 'dailyAudit'].some(key => value[key] !== undefined && typeof value[key] !== 'boolean')) throw new Error('Invalid project state authority')
    return { projectId, managementVersion: value.managementVersion, ownerSetVersion: value.ownerSetVersion, relationship: value.relationship as ProjectAuthority['relationship'], readable: value.readable as boolean, mutable: value.mutable as boolean, memberManage: value.memberManage as boolean, profileUpdate: value.profileUpdate as boolean, owner: value.owner as boolean, platformReview: value.platformReview as boolean, classificationAvailable: value.classificationAvailable === true, businessStatusManage: value.businessStatusManage === true, dailyAudit: value.dailyAudit === true }
  }))
}
export function fetchProjectMembers(projectId: string, cursor: string | null = null) {
  return requestJson(`${projectPath(projectId)}/members${protectedPageQuery(cursor, 20)}`, decodeEnvelope((value): ProjectMembers => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid project members page')
    const items = value.items.map((row): ProjectMember => {
      if (!isRecord(row) || typeof row.membershipId !== 'string' || !projectUuid.test(row.membershipId) || !pageInstant(row.joinedAt)) throw new Error('Invalid project membership')
      return { ...decodeKnownPrincipal(row), membershipId: row.membershipId, joinedAt: row.joinedAt }
    })
    if (new Set(items.map(row => row.membershipId.toLowerCase())).size !== items.length || items.some((row, index) => index > 0 && row.principalId.toLowerCase() <= items[index - 1]!.principalId.toLowerCase())) throw new Error('Invalid project member order')
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }))
}
export function fetchProjectCreation() {
  return requestJson('/api/v1/me/project-creation', decodeEnvelope((value): ProjectCreation => {
    if (!isRecord(value) || typeof value.member !== 'boolean' || typeof value.creationSuspended !== 'boolean' || (value.restrictionUntil !== null && !pageInstant(value.restrictionUntil))) throw new Error('Invalid project creation eligibility')
    return { member: value.member, creationSuspended: value.creationSuspended, restrictionUntil: value.restrictionUntil as string | null }
  }))
}
