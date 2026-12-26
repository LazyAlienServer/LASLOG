import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { protectedCursor, pageInstant, protectedPageQuery, pageTimeKey } from './protected-page'
import { normalizeServerText } from './servers'
import { decodeKnownPrincipal, decodeKnownPrincipals, peopleSearchQuery } from './known-principals'
import type { KnownPrincipal } from './known-principals'
import type { ProjectGovernance } from './projects'
import type { InterventionContext } from './project-owners'

export interface RoleIntervention { context: InterventionContext, reason: string }
export interface ProjectAssignment { assignmentId: string, projectId: string, principalId: string, createdAt: string, expiresAt: string | null, endedAt: string | null, revision: string }
export type ProjectAssignmentSummary = ProjectAssignment & KnownPrincipal
export type RoleAction = 'PROJECT_ADMINISTRATOR_APPOINTED' | 'PROJECT_ADMINISTRATOR_EXTENDED' | 'PROJECT_ADMINISTRATOR_REVOKED'
export interface RoleReceipt { operationId: string, projectId: string, action: RoleAction, targetId: string, outcome: 'SUCCEEDED', acceptedAt: string, repeated: boolean, notificationStatus: 'INTENT_RECORDED' }

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
function ref(value: string) { if (!uuid.test(value)) throw new Error('Invalid administrator appointment reference'); return value.toLowerCase() }
function base(projectId: string) { return `/api/v1/projects/${ref(projectId)}` }
function assignment(value: unknown, projectId: string): ProjectAssignment {
  if (!isRecord(value) || value.projectId !== ref(projectId) || typeof value.assignmentId !== 'string' || typeof value.principalId !== 'string' || !pageInstant(value.createdAt) || (value.expiresAt !== null && (!pageInstant(value.expiresAt) || pageTimeKey(value.expiresAt) <= pageTimeKey(value.createdAt))) || (value.endedAt !== null && (!pageInstant(value.endedAt) || pageTimeKey(value.endedAt) < pageTimeKey(value.createdAt))) || !revision(value.revision)) throw new Error('Invalid administrator appointment')
  return { assignmentId: ref(value.assignmentId), projectId: value.projectId, principalId: ref(value.principalId), createdAt: value.createdAt, expiresAt: value.expiresAt, endedAt: value.endedAt, revision: value.revision }
}
export function fetchProjectAssignments(projectId: string, cursor: string | null = null) {
  return requestJson(`${base(projectId)}/administrator-assignments${protectedPageQuery(cursor, 20)}`, decodeEnvelope(value => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid appointment page')
    const items = value.items.map((row): ProjectAssignmentSummary => ({ ...decodeKnownPrincipal(row), ...assignment(row, projectId) }))
    if (new Set(items.map(row => row.assignmentId)).size !== items.length || items.some((row, index) => index > 0 && (pageTimeKey(row.createdAt) > pageTimeKey(items[index - 1]!.createdAt) || (pageTimeKey(row.createdAt) === pageTimeKey(items[index - 1]!.createdAt) && row.assignmentId >= items[index - 1]!.assignmentId)))) throw new Error('Invalid appointment order')
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }))
}
export function fetchProjectAssignment(projectId: string, assignmentId: string) {
  const id = ref(assignmentId)
  return requestJson(`${base(projectId)}/administrator-assignments/${id}`, decodeEnvelope((value, response) => {
    const result = assignment(value, projectId)
    if (result.assignmentId !== id || response?.headers.get('ETag') !== `"v${result.revision}"`) throw new Error('Invalid appointment proof')
    return result
  }))
}
function guard(checked: ProjectGovernance) {
  if (!revision(checked.managementVersion) || !revision(checked.ownerSetVersion)) throw new Error('Invalid governance guard')
  return { managementVersion: checked.managementVersion, ownerSetVersion: checked.ownerSetVersion, confirmed: true }
}
function receipt(value: unknown, projectId: string, action: RoleAction, target?: string): RoleReceipt {
  if (!isRecord(value) || typeof value.operationId !== 'string' || value.projectId !== ref(projectId) || value.action !== action || typeof value.targetId !== 'string' || (target !== undefined && value.targetId !== ref(target)) || value.outcome !== 'SUCCEEDED' || !pageInstant(value.acceptedAt) || typeof value.repeated !== 'boolean' || value.notificationStatus !== 'INTENT_RECORDED') throw new Error('Invalid appointment receipt')
  return { operationId: ref(value.operationId), projectId: value.projectId, action, targetId: ref(value.targetId), outcome: 'SUCCEEDED', acceptedAt: value.acceptedAt, repeated: value.repeated, notificationStatus: 'INTENT_RECORDED' }
}
export async function changeProjectAssignment(checked: ProjectGovernance, action: RoleAction, original: ProjectAssignment | null, principalId: string, expiresAt: string | null, key: string, intervention?: RoleIntervention) {
  const principal = ref(principalId)
  if (original && original.principalId !== principal) throw new Error('Cannot change appointment principal')
  if (expiresAt !== null && !pageInstant(expiresAt)) throw new Error('Invalid expiry')
  const revoke = action === 'PROJECT_ADMINISTRATOR_REVOKED'
  if (!!original === (action === 'PROJECT_ADMINISTRATOR_APPOINTED')) throw new Error('Invalid appointment operation scope')
  const root = intervention ? `/api/v1/platform/projects/${ref(checked.projectId)}/interventions` : base(checked.projectId)
  const context = intervention ? { context: intervention.context, reason: normalizeServerText(intervention.reason, 512, true, false) } : {}
  return requestJson(`${root}/administrator-assignments${original ? `/${ref(original.assignmentId)}` : ''}`, decodeEnvelope(value => receipt(value, checked.projectId, action, original?.assignmentId)), {
    method: revoke ? 'DELETE' : original ? 'PUT' : 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${original?.revision ?? checked.managementVersion}"` },
    body: { ...guard(checked), ...context, ...(revoke ? {} : { principalId: principal, expiresAt }) },
  })
}
export function fetchRoleOperationByKey(key: string, projectId: string, action: RoleAction, target?: string) {
  return requestJson('/api/v1/me/project-operations/by-key', decodeEnvelope(value => receipt(value, projectId, action, target)), { headers: { 'Idempotency-Key': key } })
}
export function fetchProjectAdministratorTargets(projectId: string, cursor: string | null = null, q = '') {
  return requestJson(`${base(projectId)}/administrator-assignment-targets${peopleSearchQuery(cursor, q)}`, decodeEnvelope(decodeKnownPrincipals))
}
