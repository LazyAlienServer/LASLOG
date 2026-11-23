import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { protectedCursor, pageInstant, protectedPageQuery, pageTimeKey } from './protected-page'
import { normalizeServerText } from './servers'
import type { ProjectGovernance } from './projects'
export interface ProjectOwner { principalId: string, establishedAt: string, source: string }
export interface OwnerProposal { proposalId: string, projectId: string, proposerId: string, candidatePrincipalId: string, ownerSetVersion: string, state: 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'STALE', revision: string, createdAt: string, endedAt: string | null }
export interface OwnerProposalDetail { proposal: OwnerProposal, responses: { principalId: string, response: 'APPROVE' | 'REJECT', respondedAt: string, ownerSetVersion: string }[] }
export type OwnerAction = 'OWNER_PROPOSE' | 'OWNER_APPROVE' | 'OWNER_REJECT' | 'OWNER_CANCEL' | 'OWNER_EXIT' | 'OWNER_REPLACEMENT' | 'OWNER_REMOVAL'
export interface OwnerReceipt { operationId: string, projectId: string, action: OwnerAction, targetId: string, outcome: 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'ENDED' | 'APPOINTED', acceptedAt: string, repeated: boolean, notificationStatus: 'INTENT_RECORDED' }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
function ref(value: string) { if (!uuid.test(value)) throw new Error('Invalid project owner reference'); return value.toLowerCase() }
function base(projectId: string) { return `/api/v1/projects/${ref(projectId)}` }
function guard(checked: ProjectGovernance) { if (!revision(checked.managementVersion) || !revision(checked.ownerSetVersion)) throw new Error('Invalid project governance guard'); return { managementVersion: checked.managementVersion, ownerSetVersion: checked.ownerSetVersion, confirmed: true } }
function proposal(value: unknown, projectId: string): OwnerProposal {
  if (!isRecord(value) || typeof value.proposalId !== 'string' || !uuid.test(value.proposalId) || value.projectId !== ref(projectId) || typeof value.proposerId !== 'string' || !uuid.test(value.proposerId) || typeof value.candidatePrincipalId !== 'string' || !uuid.test(value.candidatePrincipalId) || !revision(value.ownerSetVersion) || !revision(value.revision) || typeof value.state !== 'string' || !['PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'STALE'].includes(value.state) || !pageInstant(value.createdAt) || (value.endedAt !== null && (!pageInstant(value.endedAt) || pageTimeKey(value.endedAt) < pageTimeKey(value.createdAt))) || (value.state === 'PENDING' && value.endedAt !== null)) throw new Error('Invalid owner proposal')
  return { proposalId: value.proposalId, projectId: value.projectId, proposerId: value.proposerId, candidatePrincipalId: value.candidatePrincipalId, ownerSetVersion: value.ownerSetVersion, revision: value.revision, state: value.state as OwnerProposal['state'], createdAt: value.createdAt, endedAt: value.endedAt as string | null }
}
export function fetchProjectOwners(projectId: string, cursor: string | null = null) {
  return requestJson(`${base(projectId)}/owners${protectedPageQuery(cursor, 20)}`, decodeEnvelope(value => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid owner page')
    const items = value.items.map((row): ProjectOwner => { if (!isRecord(row) || typeof row.principalId !== 'string' || !uuid.test(row.principalId) || !pageInstant(row.establishedAt) || typeof row.source !== 'string' || !['INITIAL_OWNER', 'OWNER_CONSENSUS', 'PLATFORM_INTERVENTION_REPLACEMENT'].includes(row.source)) throw new Error('Invalid owner'); return { principalId: ref(row.principalId), establishedAt: row.establishedAt, source: row.source } })
    if (items.some((row, index) => index > 0 && row.principalId <= items[index - 1]!.principalId)) throw new Error('Invalid owner page order')
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }))
}
export function fetchOwnerProposals(projectId: string, cursor: string | null = null) {
  return requestJson(`${base(projectId)}/owner-proposals${protectedPageQuery(cursor, 20)}`, decodeEnvelope(value => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid proposal page')
    const items = value.items.map(row => proposal(row, projectId))
    if (new Set(items.map(row => row.proposalId)).size !== items.length || items.some((row, index) => index > 0 && (pageTimeKey(row.createdAt) > pageTimeKey(items[index - 1]!.createdAt) || (pageTimeKey(row.createdAt) === pageTimeKey(items[index - 1]!.createdAt) && row.proposalId >= items[index - 1]!.proposalId)))) throw new Error('Invalid proposal ordering')
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }))
}
export function fetchOwnerProposal(projectId: string, proposalId: string) {
  const id = ref(proposalId)
  return requestJson(`${base(projectId)}/owner-proposals/${id}`, decodeEnvelope((value, response): OwnerProposalDetail => {
    if (!isRecord(value) || !Array.isArray(value.responses)) throw new Error('Invalid owner proposal detail')
    const row = proposal(value.proposal, projectId)
    if (row.proposalId !== id || response?.headers.get('ETag') !== `"v${row.revision}"`) throw new Error('Invalid owner proposal proof')
    const responses = value.responses.map((answer): OwnerProposalDetail['responses'][number] => { if (!isRecord(answer) || typeof answer.principalId !== 'string' || !uuid.test(answer.principalId) || typeof answer.response !== 'string' || !['APPROVE', 'REJECT'].includes(answer.response) || !pageInstant(answer.respondedAt) || pageTimeKey(answer.respondedAt) < pageTimeKey(row.createdAt) || answer.ownerSetVersion !== row.ownerSetVersion) throw new Error('Invalid owner consent'); return { principalId: ref(answer.principalId), response: answer.response as 'APPROVE' | 'REJECT', respondedAt: answer.respondedAt, ownerSetVersion: row.ownerSetVersion } })
    if (new Set(responses.map(answer => answer.principalId)).size !== responses.length) throw new Error('Duplicate owner consent')
    return { proposal: row, responses }
  }))
}
const outcomes: Record<OwnerAction, string[]> = { OWNER_PROPOSE: ['PENDING'], OWNER_APPROVE: ['PENDING', 'APPROVED'], OWNER_REJECT: ['REJECTED'], OWNER_CANCEL: ['CANCELLED'], OWNER_EXIT: ['ENDED'], OWNER_REPLACEMENT: ['APPOINTED'], OWNER_REMOVAL: ['ENDED'] }
function receipt(value: unknown, projectId: string, action: OwnerAction, targetId?: string): OwnerReceipt {
  if (!isRecord(value) || typeof value.operationId !== 'string' || !uuid.test(value.operationId) || value.projectId !== ref(projectId) || value.action !== action || typeof value.targetId !== 'string' || !uuid.test(value.targetId) || (targetId !== undefined && value.targetId !== ref(targetId)) || typeof value.outcome !== 'string' || !outcomes[action].includes(value.outcome) || !pageInstant(value.acceptedAt) || typeof value.repeated !== 'boolean' || value.notificationStatus !== 'INTENT_RECORDED') throw new Error('Invalid original owner receipt')
  return { operationId: value.operationId, projectId: value.projectId, action, targetId: value.targetId, outcome: value.outcome as OwnerReceipt['outcome'], acceptedAt: value.acceptedAt, repeated: value.repeated, notificationStatus: 'INTENT_RECORDED' }
}
export async function proposeProjectOwner(checked: ProjectGovernance, candidatePrincipalId: string, key: string) {
  return requestJson(`${base(checked.projectId)}/owner-proposals`, decodeEnvelope(value => receipt(value, checked.projectId, 'OWNER_PROPOSE')), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${checked.managementVersion}"` }, body: { ...guard(checked), candidatePrincipalId: ref(candidatePrincipalId) } })
}
export async function respondProjectOwner(checked: ProjectGovernance, detail: OwnerProposalDetail, response: 'APPROVE' | 'REJECT' | 'CANCEL', key: string) {
  if (detail.proposal.projectId !== checked.projectId || detail.proposal.ownerSetVersion !== checked.ownerSetVersion || detail.proposal.state !== 'PENDING') throw new Error('Stale owner proposal')
  const cancel = response === 'CANCEL'; const action = cancel ? 'OWNER_CANCEL' : response === 'APPROVE' ? 'OWNER_APPROVE' : 'OWNER_REJECT'
  return requestJson(`${base(checked.projectId)}/owner-proposals/${ref(detail.proposal.proposalId)}${cancel ? '' : '/response'}`, decodeEnvelope(value => receipt(value, checked.projectId, action, detail.proposal.proposalId)), { method: cancel ? 'DELETE' : 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${detail.proposal.revision}"` }, body: { ...guard(checked), proposalVersion: detail.proposal.revision, ...(cancel ? {} : { response }) } })
}
export async function exitProjectOwner(checked: ProjectGovernance, principalId: string, key: string) {
  return requestJson(`${base(checked.projectId)}/owner-exit`, decodeEnvelope(value => receipt(value, checked.projectId, 'OWNER_EXIT', principalId)), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${checked.managementVersion}"` }, body: guard(checked) })
}
export type InterventionContext = 'VIOLATION' | 'SECURITY_EVENT' | 'OWNER_UNAVAILABLE' | 'DISPUTE' | 'OWNER_REQUEST'
export async function interveneProjectOwner(checked: ProjectGovernance, action: 'REPLACEMENT' | 'REMOVAL', targetPrincipalId: string, context: InterventionContext, reason: string, archiveReason: 'SOLE_OWNER_DELETED' | 'SOLE_OWNER_DEMOTED' | null, key: string) {
  const normalized = normalizeServerText(reason, 512, true, false)!
  if (!['VIOLATION', 'SECURITY_EVENT', 'OWNER_UNAVAILABLE', 'DISPUTE', 'OWNER_REQUEST'].includes(context) || (action === 'REPLACEMENT' && (checked.lifecycle !== 'ARCHIVED' || !archiveReason))) throw new Error('Invalid owner intervention')
  return requestJson(`/api/v1/platform/projects/${ref(checked.projectId)}/interventions/owner-${action === 'REPLACEMENT' ? 'replacement' : 'removal'}`, decodeEnvelope(value => receipt(value, checked.projectId, action === 'REPLACEMENT' ? 'OWNER_REPLACEMENT' : 'OWNER_REMOVAL', targetPrincipalId)), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${checked.managementVersion}"` }, body: { ...guard(checked), targetPrincipalId: ref(targetPrincipalId), context, reason: normalized, ...(action === 'REPLACEMENT' ? { expectedLifecycle: 'ARCHIVED', expectedArchiveReason: archiveReason } : {}) } })
}
export function fetchOwnerOperationByKey(key: string, projectId: string, action: OwnerAction, targetId?: string) {
  return requestJson('/api/v1/me/project-operations/by-key', decodeEnvelope(value => receipt(value, projectId, action, targetId)), { headers: { 'Idempotency-Key': key } })
}
