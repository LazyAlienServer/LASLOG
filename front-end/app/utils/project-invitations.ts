import { decodeEnvelope, isRecord, requestJson } from './api'
import { protectedCursor, pageInstant, protectedPageQuery, pageTimeKey } from './protected-page'
import { fetchProof } from './csrf'
import type { ProjectGovernance } from './projects'
import { normalizeServerText } from './servers'
import { decodeKnownPrincipals, peopleSearchQuery } from './known-principals'
import type { InterventionContext } from './project-owners'
export interface MembershipIntervention { checked: ProjectGovernance, context: InterventionContext, reason: string }
export type ProjectMembershipAction = 'INVITATION_ISSUED' | 'INVITATION_REVOKED' | 'INVITATION_ACCEPTED' | 'INVITATION_DECLINED' | 'MEMBERSHIP_LEFT' | 'MEMBER_REMOVED' | 'PROJECT_MEMBER_INVITATION_ISSUED' | 'PROJECT_MEMBER_INVITATION_REVOKED' | 'PROJECT_MEMBER_REMOVED'
export interface ProjectReceipt { operationId: string, projectId: string, action: ProjectMembershipAction, targetId: string, outcome: 'SUCCEEDED', acceptedAt: string, repeated: boolean, notificationStatus: 'INTENT_RECORDED' }
export interface ProjectInvitation { invitationId: string, projectId: string, principalId: string, issuerId: string, issuedAt: string, expiresAt: string, state: 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'REVOKED' | 'EXPIRED', revision: string, endedAt: string | null }
export interface ProjectInvitations { items: ProjectInvitation[], nextCursor: string | null }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
function reference(value: string) { if (!uuid.test(value)) throw new Error('Invalid project invitation reference'); return value.toLowerCase() }
function decodeInvitation(value: unknown): ProjectInvitation {
  if (!isRecord(value) || ['invitationId', 'projectId', 'principalId', 'issuerId'].some(key => typeof value[key] !== 'string' || !uuid.test(value[key] as string)) || !pageInstant(value.issuedAt) || !pageInstant(value.expiresAt) || pageTimeKey(value.expiresAt) <= pageTimeKey(value.issuedAt) || typeof value.state !== 'string' || !['PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED', 'EXPIRED'].includes(value.state) || !revision(value.revision)) throw new Error('Invalid project invitation')
  if (value.state === 'PENDING' ? value.endedAt !== null : value.state === 'EXPIRED' ? value.endedAt !== value.expiresAt : !pageInstant(value.endedAt) || pageTimeKey(value.endedAt) < pageTimeKey(value.issuedAt)) throw new Error('Invalid invitation terminal facts')
  return { invitationId: reference(value.invitationId as string), projectId: reference(value.projectId as string), principalId: reference(value.principalId as string), issuerId: reference(value.issuerId as string), issuedAt: value.issuedAt, expiresAt: value.expiresAt, state: value.state as ProjectInvitation['state'], revision: value.revision, endedAt: value.endedAt as string | null }
}
function invitationBase(projectId?: string) { return projectId === undefined ? '/api/v1/me/project-invitations' : `/api/v1/projects/${reference(projectId)}/member-invitations` }
export function fetchProjectInvitation(invitationId: string, projectId?: string) {
  const id = reference(invitationId); const project = projectId === undefined ? undefined : reference(projectId)
  return requestJson(`${invitationBase(project)}/${id}`, decodeEnvelope((value, response) => {
    const row = decodeInvitation(value)
    if (row.invitationId !== id || (project !== undefined && row.projectId !== project) || response?.headers.has('ETag')) throw new Error('Wrong or falsely stable invitation inspection')
    return row
  }))
}
export function fetchProjectInvitations(projectId?: string, cursor: string | null = null) {
  const project = projectId === undefined ? undefined : reference(projectId)
  return requestJson(`${invitationBase(project)}${protectedPageQuery(cursor, 20)}`, decodeEnvelope((value): ProjectInvitations => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid invitation page')
    const items = value.items.map(decodeInvitation)
    if (new Set(items.map(row => row.invitationId)).size !== items.length || items.some((row, index) => (project !== undefined && row.projectId !== project) || (index > 0 && (pageTimeKey(row.issuedAt) > pageTimeKey(items[index - 1]!.issuedAt) || (pageTimeKey(row.issuedAt) === pageTimeKey(items[index - 1]!.issuedAt) && row.invitationId >= items[index - 1]!.invitationId))))) throw new Error('Wrong invitation page scope or order')
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }))
}
interface Guard { projectId: string, managementVersion: string, ownerSetVersion: string }
function guardBody(checked: Guard) {
  reference(checked.projectId)
  if (!revision(checked.managementVersion) || !revision(checked.ownerSetVersion)) throw new Error('Invalid inspected project guard')
  return { expectedManagementVersion: checked.managementVersion, expectedOwnerSetVersion: checked.ownerSetVersion, confirmed: true }
}
function decodeReceipt(value: unknown): ProjectReceipt {
  if (!isRecord(value) || typeof value.operationId !== 'string' || !uuid.test(value.operationId) || typeof value.projectId !== 'string' || !uuid.test(value.projectId) || typeof value.targetId !== 'string' || !uuid.test(value.targetId) || typeof value.action !== 'string' || !['INVITATION_ISSUED', 'INVITATION_REVOKED', 'INVITATION_ACCEPTED', 'INVITATION_DECLINED', 'MEMBERSHIP_LEFT', 'MEMBER_REMOVED', 'PROJECT_MEMBER_INVITATION_ISSUED', 'PROJECT_MEMBER_INVITATION_REVOKED', 'PROJECT_MEMBER_REMOVED'].includes(value.action) || value.outcome !== 'SUCCEEDED' || !pageInstant(value.acceptedAt) || typeof value.repeated !== 'boolean' || value.notificationStatus !== 'INTENT_RECORDED') throw new Error('Invalid minimal project receipt')
  return { operationId: reference(value.operationId), projectId: reference(value.projectId), action: value.action as ProjectMembershipAction, targetId: reference(value.targetId), outcome: 'SUCCEEDED', acceptedAt: value.acceptedAt, repeated: value.repeated, notificationStatus: 'INTENT_RECORDED' }
}
function commandReceipt(value: unknown, projectId: string, action: ProjectMembershipAction, targetId?: string) {
  const receipt = decodeReceipt(value)
  if (receipt.projectId !== reference(projectId) || receipt.action !== action || (targetId !== undefined && receipt.targetId !== reference(targetId))) throw new Error('Swapped original project receipt')
  return receipt
}
export async function respondProjectInvitation(checked: ProjectInvitation, response: 'ACCEPT' | 'DECLINE', key: string) {
  if (!['ACCEPT', 'DECLINE'].includes(response) || checked.state !== 'PENDING' || !revision(checked.revision)) throw new Error('Invalid invitation response')
  return requestJson(`${invitationBase()}/${reference(checked.invitationId)}/response`, decodeEnvelope(value => commandReceipt(value, checked.projectId, response === 'ACCEPT' ? 'INVITATION_ACCEPTED' : 'INVITATION_DECLINED', checked.invitationId)), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key }, body: { response, expectedInvitationVersion: checked.revision, confirmed: true } })
}
export async function revokeProjectInvitation(checked: ProjectInvitation, key: string, intervention?: MembershipIntervention) {
  if (checked.state !== 'PENDING' || !revision(checked.revision)) throw new Error('Invalid invitation revocation')
  const path = intervention ? `/api/v1/platform/projects/${reference(checked.projectId)}/interventions/member-invitations/${reference(checked.invitationId)}` : `${invitationBase(checked.projectId)}/${reference(checked.invitationId)}`
  return requestJson(path, decodeEnvelope(value => commandReceipt(value, checked.projectId, intervention ? 'PROJECT_MEMBER_INVITATION_REVOKED' : 'INVITATION_REVOKED', checked.invitationId)), { method: 'DELETE', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, ...(intervention ? { 'If-Match': `"v${intervention.checked.managementVersion}"` } : {}) }, body: { expectedInvitationVersion: checked.revision, ...(intervention ? { ...guardBody(intervention.checked), context: intervention.context, reason: normalizeServerText(intervention.reason, 512, true, false) } : { confirmed: true }) } })
}
export async function issueProjectInvitation(checked: ProjectGovernance, principalId: string, key: string, intervention?: MembershipIntervention) {
  const target = reference(principalId); const body = { principalId: target, ...guardBody(checked), ...(intervention ? { context: intervention.context, reason: normalizeServerText(intervention.reason, 512, true, false) } : {}) }
  return requestJson(intervention ? `/api/v1/platform/projects/${reference(checked.projectId)}/interventions/member-invitations` : invitationBase(checked.projectId), decodeEnvelope(value => commandReceipt(value, checked.projectId, intervention ? 'PROJECT_MEMBER_INVITATION_ISSUED' : 'INVITATION_ISSUED')), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${checked.managementVersion}"` }, body })
}
export interface ProjectRemovalImpact extends Guard { principalId: string, membershipId: string, administrator: boolean, owner: boolean, removable: boolean, requiresAdministratorRevocation: boolean }
export function fetchProjectRemovalImpact(projectId: string, principalId: string) {
  const project = reference(projectId); const target = reference(principalId)
  return requestJson(`/api/v1/projects/${project}/members/${target}/removal-impact`, decodeEnvelope((value, response): ProjectRemovalImpact => {
    if (!isRecord(value) || value.projectId !== project || value.principalId !== target || typeof value.membershipId !== 'string' || !uuid.test(value.membershipId) || !revision(value.managementVersion) || !revision(value.ownerSetVersion) || ['administrator', 'owner', 'removable', 'requiresAdministratorRevocation'].some(key => typeof value[key] !== 'boolean') || response?.headers.has('ETag')) throw new Error('Invalid member removal impact')
    return { projectId: project, principalId: target, membershipId: value.membershipId, managementVersion: value.managementVersion, ownerSetVersion: value.ownerSetVersion, administrator: value.administrator as boolean, owner: value.owner as boolean, removable: value.removable as boolean, requiresAdministratorRevocation: value.requiresAdministratorRevocation as boolean }
  }))
}
export interface ProjectExitImpact extends Guard { membershipId: string, owner: boolean, lastOwner: boolean }
export function fetchProjectExitImpact(projectId: string) {
  const project = reference(projectId)
  return requestJson(`/api/v1/projects/${project}/membership-exit-impact`, decodeEnvelope((value, response): ProjectExitImpact => {
    if (!isRecord(value) || value.projectId !== project || typeof value.membershipId !== 'string' || !uuid.test(value.membershipId) || !revision(value.managementVersion) || !revision(value.ownerSetVersion) || typeof value.owner !== 'boolean' || typeof value.lastOwner !== 'boolean' || (value.lastOwner && !value.owner) || response?.headers.has('ETag')) throw new Error('Invalid own project exit impact')
    return { projectId: project, membershipId: value.membershipId, managementVersion: value.managementVersion, ownerSetVersion: value.ownerSetVersion, owner: value.owner, lastOwner: value.lastOwner }
  }))
}
export async function leaveProjectMembership(checked: ProjectExitImpact, key: string) {
  if (checked.owner) throw new Error('Owners require separate owner exit')
  const body = guardBody(checked)
  return requestJson(`/api/v1/projects/${reference(checked.projectId)}/membership-exit`, decodeEnvelope(value => commandReceipt(value, checked.projectId, 'MEMBERSHIP_LEFT', checked.membershipId)), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key }, body })
}
export async function removeProjectMember(checked: ProjectRemovalImpact, revokeAdministrator: boolean, reason: string | null, key: string, intervention?: MembershipIntervention) {
  if (!checked.removable || checked.owner || (checked.requiresAdministratorRevocation && !revokeAdministrator)) throw new Error('Invalid member removal confirmation')
  const normalized = normalizeServerText(intervention?.reason ?? reason, 512, !!intervention, false)
  return requestJson(intervention ? `/api/v1/platform/projects/${reference(checked.projectId)}/interventions/members/${reference(checked.principalId)}` : `/api/v1/projects/${reference(checked.projectId)}/members/${reference(checked.principalId)}`, decodeEnvelope(value => commandReceipt(value, checked.projectId, intervention ? 'PROJECT_MEMBER_REMOVED' : 'MEMBER_REMOVED', checked.membershipId)), { method: 'DELETE', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${checked.managementVersion}"` }, body: { ...guardBody(checked), revokeAdministrator, reason: normalized, ...(intervention ? { context: intervention.context } : {}) } })
}
export function fetchProjectOperation(operationId: string) {
  const id = reference(operationId)
  return requestJson(`/api/v1/me/project-operations/${id}`, decodeEnvelope(value => { const result = decodeReceipt(value); if (result.operationId !== id) throw new Error('Foreign operation receipt'); return result }))
}
export function fetchProjectOperationByKey(key: string) {
  return requestJson('/api/v1/me/project-operations/by-key', decodeEnvelope(decodeReceipt), { headers: { 'Idempotency-Key': key } })
}
function invitationTargetFetcher(signal: AbortSignal | undefined): typeof globalThis.fetch {
  if (!signal) return globalThis.fetch
  return (path, init) => globalThis.fetch(path, {
    ...init, signal: init?.signal ? AbortSignal.any([init.signal, signal]) : signal,
  })
}
export function fetchProjectInvitationTargets(projectId: string, cursor: string | null = null, q = '', signal?: AbortSignal) {
  return requestJson(`/api/v1/projects/${reference(projectId)}/member-targets${peopleSearchQuery(cursor, q)}`, decodeEnvelope(decodeKnownPrincipals), {}, invitationTargetFetcher(signal))
}
export function qualifyProjectInvitationTargets(projectId: string, principals: readonly string[], signal: AbortSignal) {
  const selected = new Set(principals.map(reference))
  if (!selected.size || selected.size > 20 || selected.size !== principals.length) throw new Error('Invalid invitation selection')
  return requestJson(`/api/v1/projects/${reference(projectId)}/member-targets?principals=${encodeURIComponent([...selected].join(','))}`, decodeEnvelope(value => {
    const page = decodeKnownPrincipals(value)
    if (page.nextCursor !== null || page.items.some(item => !selected.has(item.principalId))) throw new Error('Wrong exact invitation target qualification')
    return page.items
  }), {}, invitationTargetFetcher(signal))
}
