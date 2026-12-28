import { decodeEnvelope, isRecord, requestJson } from './api'
import { pageInstant, protectedCursor } from './protected-page'
import { decodeProjectState } from './project-state'
import type { ProjectState } from './project-state'
import type { ProjectInvitation } from './project-invitations'

export const projectRosterRoles = { OWNER: '负责人', ADMINISTRATOR: '项目管理员', MEMBER: '普通成员' } as const
export type ProjectRosterRole = keyof typeof projectRosterRoles

interface PersonLabel { displayName: string | null, handle: string }
export interface ProjectParticipant extends PersonLabel {
  principalId: string
  role: ProjectRosterRole
  joinedAt: string
  hasAvatar: boolean
  assignedTasks: number | null
  completedTasks: number | null
  creditedWorks: number
}
export interface ProjectRoster {
  projectId: string
  counts: { total: number, owners: number, administrators: number, members: number }
  items: ProjectParticipant[]
  nextCursor: string | null
}
export interface ProjectInviteeBrief extends ProjectState {
  coverThumbnail: string | null
  name: string
  summary: string | null
  memberCount: number
  owners: PersonLabel[]
  moreOwners: boolean
  inviter: PersonLabel | null
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function reference(value: unknown): string {
  if (typeof value !== 'string' || !uuid.test(value)) throw new Error('Invalid collaboration reference')
  return value.toLowerCase()
}
function count(value: unknown): number {
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) throw new Error('Invalid collaboration count')
  return value
}
function nullableText(value: unknown) {
  if (value !== null && typeof value !== 'string') throw new Error('Invalid collaboration text')
  return value
}
function label(value: unknown): PersonLabel {
  if (!isRecord(value) || typeof value.handle !== 'string' || !value.handle) throw new Error('Invalid safe person label')
  return { handle: value.handle, displayName: nullableText(value.displayName) }
}
function participant(value: unknown): ProjectParticipant {
  if (!isRecord(value) || !pageInstant(value.joinedAt) || typeof value.hasAvatar !== 'boolean' || typeof value.role !== 'string' || !Object.hasOwn(projectRosterRoles, value.role)) throw new Error('Invalid participant')
  if ((value.assignedTasks === null) !== (value.completedTasks === null)) throw new Error('Inconsistent task visibility')
  return {
    ...label(value), principalId: reference(value.principalId), role: value.role as ProjectRosterRole,
    joinedAt: value.joinedAt, hasAvatar: value.hasAvatar,
    assignedTasks: value.assignedTasks === null ? null : count(value.assignedTasks),
    completedTasks: value.completedTasks === null ? null : count(value.completedTasks), creditedWorks: count(value.creditedWorks),
  }
}

export function fetchProjectRoster(projectId: string, role: ProjectRosterRole | '', q: string, cursor: string | null) {
  const project = reference(projectId)
  const query = new URLSearchParams({ limit: '20' })
  if (q.trim()) query.set('q', q.trim())
  if (role) query.set('role', role)
  if (cursor) query.set('cursor', protectedCursor(cursor)!)
  return requestJson(`/api/v1/projects/${project}/collaboration-roster?${query}`, decodeEnvelope((value): ProjectRoster => {
    if (!isRecord(value) || value.projectId !== project || !isRecord(value.counts) || !Array.isArray(value.items) || value.items.length > 20) throw new Error('Invalid project roster')
    const counts = { total: count(value.counts.total), owners: count(value.counts.owners), administrators: count(value.counts.administrators), members: count(value.counts.members) }
    const items = value.items.map(participant)
    if (counts.total !== counts.owners + counts.administrators + counts.members || counts.total < items.length || new Set(items.map(row => row.principalId)).size !== items.length || (role && items.some(row => row.role !== role))) throw new Error('Inconsistent project roster')
    return { projectId: project, counts, items, nextCursor: protectedCursor(value.nextCursor) }
  }))
}

export function fetchInviteeBrief(checked: ProjectInvitation) {
  const invitation = reference(checked.invitationId)
  if (checked.state !== 'PENDING') throw new Error('The invitee brief is only for a checked pending invitation')
  return requestJson(`/api/v1/me/project-invitations/${invitation}/brief`, decodeEnvelope((value): ProjectInviteeBrief => {
    if (!isRecord(value) || value.invitationId !== invitation || value.projectId !== checked.projectId || value.invitationRevision !== checked.revision || value.issuedAt !== checked.issuedAt || value.expiresAt !== checked.expiresAt || typeof value.name !== 'string' || !Array.isArray(value.owners) || value.owners.length > 5 || typeof value.moreOwners !== 'boolean') throw new Error('Invalid pending invitee brief')
    const coverThumbnail = value.coverId == null ? null
      : `/api/v1/me/project-invitations/${invitation}/brief/cover/${checked.revision}/${reference(value.coverId)}/thumbnail`
    return { ...decodeProjectState(value), name: value.name, summary: nullableText(value.summary), memberCount: count(value.memberCount), owners: value.owners.map(label), moreOwners: value.moreOwners, inviter: value.inviter === null ? null : label(value.inviter), coverThumbnail }
  }))
}
