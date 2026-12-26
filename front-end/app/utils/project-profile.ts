import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import type { CsrfProof } from './api'
import { fetchProof } from './csrf'
import { projectCompletionFetcher, projectCompletionLookup, projectCompletionSummaryLimit, projectCompletionWrite } from './project-completion'
import type { ProjectCompletionInspection } from './project-completion'
import { pageInstant } from './protected-page'
import { decodeResourceProjection } from './resource-references'
import { resourceKey } from './resource-picker'
import { normalizeServerText } from './servers'
import type { ProjectGovernance } from './projects'
import type { InterventionContext } from './project-owners'
import { decodeProjectState } from './project-state'
import type { ProjectBusinessStatus, ProjectInitialStatus, ProjectState, ProjectType } from './project-state'
export interface ProjectProfile extends ProjectState { projectId: string, name: string, summary: string | null, revision: string }
export interface ProjectProfileReceipt { operationId: string, projectId: string, action: 'PROJECT_CREATED' | 'PROJECT_PROFILE_CHANGED' | 'PROJECT_CLASSIFIED' | 'PROJECT_BUSINESS_STATUS_CHANGED', targetId: string, outcome: 'SUCCEEDED', acceptedAt: string, repeated: boolean, notificationStatus: 'INTENT_RECORDED' | 'NOT_REQUIRED' }
export interface ProjectCreateCommand { name: string, summary: string | null, key: string, projectType: ProjectType, businessStatus: ProjectInitialStatus }
export interface ClassificationPreview {
  projectId: string
  managementVersion: string
  ownerSetVersion: string
  impact: string
  affectedTerms: { startsAt: string, expiresAt: string | null, locallyEligible: boolean }[]
}
export type ProjectStateCommand = {
  projectId: string
  managementVersion: string
  ownerSetVersion: string
  businessStatus: ProjectBusinessStatus
  key: string
} & ({ action: 'PROJECT_CLASSIFIED', projectType: ProjectType, impact: string, acknowledged: boolean } | { action: 'PROJECT_BUSINESS_STATUS_CHANGED', note: string | null })
export interface ProfileIntervention { context: InterventionContext, reason: string }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
function ref(value: string) { if (!uuid.test(value)) throw new Error('Invalid project profile reference'); return value.toLowerCase() }
export function projectProfileText(name: string, summary: string | null) {
  if (/[\u2028\u2029]/u.test(name)) throw new Error('Project names must be single line')
  const normalized = normalizeServerText(name, 64, true, false)!
  if (/^[\p{White_Space}\p{Zs}]+$/u.test(normalized)) throw new Error('Project name cannot be Unicode whitespace only')
  return { name: normalized, summary: normalizeServerText(summary, 500, false, true) }
}
export function fetchProjectProfile(projectId: string, signal?: AbortSignal) {
  const id = ref(projectId)
  return requestJson(`/api/v1/projects/${id}`, decodeEnvelope((value, response): ProjectProfile => {
    if (!isRecord(value) || value.projectId !== id || typeof value.name !== 'string' || (value.summary !== null && typeof value.summary !== 'string') || !revision(value.revision) || response?.headers.get('ETag') !== `"v${value.revision}"`) throw new Error('Invalid stable project profile')
    const canonical = projectProfileText(value.name, value.summary as string | null)
    if (canonical.name !== value.name || canonical.summary !== value.summary) throw new Error('Noncanonical project profile')
    return { projectId: id, ...canonical, ...decodeProjectState(value), revision: value.revision }
  }), { signal })
}
function receipt(value: unknown, action: ProjectProfileReceipt['action'], projectId?: string): ProjectProfileReceipt {
  if (!isRecord(value) || typeof value.operationId !== 'string' || !uuid.test(value.operationId) || typeof value.projectId !== 'string' || !uuid.test(value.projectId) || (projectId !== undefined && value.projectId !== ref(projectId)) || value.action !== action || value.targetId !== value.projectId || value.outcome !== 'SUCCEEDED' || !pageInstant(value.acceptedAt) || typeof value.repeated !== 'boolean' || (value.notificationStatus !== 'INTENT_RECORDED' && (action !== 'PROJECT_BUSINESS_STATUS_CHANGED' || value.notificationStatus !== 'NOT_REQUIRED'))) throw new Error('Invalid original project profile receipt')
  return { operationId: ref(value.operationId), projectId: ref(value.projectId), action, targetId: ref(value.projectId), outcome: 'SUCCEEDED', acceptedAt: value.acceptedAt, repeated: value.repeated, notificationStatus: value.notificationStatus }
}
export function createProject({ name, summary, key, projectType, businessStatus }: ProjectCreateCommand, csrf: CsrfProof) {
  const body = { ...projectProfileText(name, summary), projectType, businessStatus, confirmed: true }
  return requestJson('/api/v1/projects', decodeEnvelope(value => receipt(value, 'PROJECT_CREATED')), { method: 'POST', csrf, headers: { 'Idempotency-Key': key }, body })
}
export async function updateProjectProfile(checked: ProjectProfile, governance: ProjectGovernance, name: string, summary: string | null, key: string, intervention?: ProfileIntervention) {
  if (checked.projectId !== governance.projectId || checked.revision !== governance.managementVersion || !revision(checked.revision) || !revision(governance.ownerSetVersion)) throw new Error('Mismatched current project profile inspection')
  const body = { ...projectProfileText(name, summary), managementVersion: governance.managementVersion, ownerSetVersion: governance.ownerSetVersion, confirmed: true, ...(intervention ? { context: intervention.context, reason: normalizeServerText(intervention.reason, 512, true, false) } : {}) }
  return requestJson(intervention ? `/api/v1/platform/projects/${ref(checked.projectId)}/interventions/profile` : `/api/v1/projects/${ref(checked.projectId)}/profile`, decodeEnvelope(value => receipt(value, 'PROJECT_PROFILE_CHANGED', checked.projectId)), { method: 'PUT', csrf: await fetchProof(), headers: { 'Idempotency-Key': key, 'If-Match': `"v${checked.revision}"` }, body })
}
export function fetchProjectProfileOperation(key: string, action: ProjectProfileReceipt['action'], projectId?: string) { return requestJson('/api/v1/me/project-operations/by-key', decodeEnvelope(value => receipt(value, action, projectId)), { headers: { 'Idempotency-Key': key } }) }

export function fetchProjectClassification(projectId: string) {
  const id = ref(projectId)
  return requestJson(`/api/v1/projects/${id}/classification`, decodeEnvelope((value): ClassificationPreview => {
    if (!isRecord(value) || value.projectId !== id || !revision(value.managementVersion) || !revision(value.ownerSetVersion) || typeof value.impact !== 'string' || !/^[0-9a-f]{64}$/.test(value.impact) || !Array.isArray(value.affectedTerms)) throw new Error('Invalid classification preview')
    const affectedTerms = value.affectedTerms.map((term: unknown) => {
      if (!isRecord(term) || !pageInstant(term.startsAt) || (term.expiresAt !== null && !pageInstant(term.expiresAt)) || typeof term.locallyEligible !== 'boolean') throw new Error('Invalid administrator term impact')
      return { startsAt: term.startsAt, expiresAt: term.expiresAt, locallyEligible: term.locallyEligible }
    })
    return { projectId: id, managementVersion: value.managementVersion, ownerSetVersion: value.ownerSetVersion, impact: value.impact, affectedTerms }
  }))
}

export interface ProjectCompletionItem {
  completionId: string
  completedAt: string
  reopenedAt: string | null
}

export interface ProjectCompletionSubmission {
  inspection: ProjectCompletionInspection
  key: string
  businessStatus: 'COMPLETED'
  completion: { summaryMarkdown: string | null, attemptId?: string }
}

function completionItem(value: unknown): ProjectCompletionItem {
  if (!isRecord(value) || typeof value.completionId !== 'string' || !pageInstant(value.completedAt)
    || (value.reopenedAt !== null && !pageInstant(value.reopenedAt))) throw new Error('Invalid project completion item')
  return { completionId: ref(value.completionId), completedAt: value.completedAt, reopenedAt: value.reopenedAt }
}

export function fetchProjectCompletionHistory(projectId: string, page: number, limit: number, signal?: AbortSignal) {
  if (!Number.isInteger(page) || page < 1 || page > 2147483647 || !Number.isInteger(limit) || limit < 1 || limit > 100) {
    throw new Error('Invalid completion history page')
  }
  return requestJson(`/api/v1/projects/${ref(projectId)}/completions?page=${page}&limit=${limit}`, decodeEnvelope((value, response) => {
    if (response?.headers.has('ETag') || !isRecord(value) || !Array.isArray(value.items) || typeof value.total !== 'number' || !Number.isSafeInteger(value.total)
      || value.total < value.items.length || value.items.length > limit) throw new Error('Invalid project completion history')
    return { items: value.items.map(completionItem), total: value.total }
  }), {}, projectCompletionFetcher(signal))
}

export function fetchProjectCompletion(projectId: string, completionId: string, signal: AbortSignal) {
  const project = ref(projectId), completion = ref(completionId)
  return requestJson(`/api/v1/projects/${project}/completions/${completion}`, decodeEnvelope((value, response) => {
    const item = completionItem(value)
    if (response?.headers.has('ETag') || !isRecord(value) || value.projectId !== project || item.completionId !== completion
      || !(value.summaryMarkdown === null || typeof value.summaryMarkdown === 'string')
      || !Array.isArray(value.resources) || value.resources.length > 100) throw new Error('Invalid completion document')
    const resources = value.resources.map(decodeResourceProjection)
    if (new Set(resources.map(resourceKey)).size !== resources.length) throw new Error('Duplicate completion resource')
    return { ...item, projectId: project, summaryMarkdown: value.summaryMarkdown, resources }
  }), {}, projectCompletionFetcher(signal))
}

function completionReceipt(value: unknown, projectId: string) {
  const action = 'PROJECT_BUSINESS_STATUS_CHANGED' as const
  return { ...receipt(value, action, projectId), action }
}

export function submitProjectCompletion(original: ProjectCompletionSubmission, signal: AbortSignal) {
  const { inspection, key, businessStatus, completion } = original
  if (businessStatus !== 'COMPLETED' || !revision(inspection.managementVersion) || !revision(inspection.ownerSetVersion)) {
    throw new Error('Invalid completion inspection')
  }
  const project = ref(inspection.projectId)
  const body = {
    businessStatus,
    managementVersion: inspection.managementVersion,
    ownerSetVersion: inspection.ownerSetVersion,
    confirmed: true,
    completion: {
      summaryMarkdown: normalizeServerText(completion.summaryMarkdown, projectCompletionSummaryLimit, false, true),
      ...(completion.attemptId !== undefined ? { attemptId: ref(completion.attemptId) } : {}),
    },
  }
  return projectCompletionWrite(inspection.sessionRef, signal, (csrf, fetcher) => requestJson(
    `/api/v1/projects/${project}/business-status`, decodeEnvelope(value => completionReceipt(value, project)),
    { method: 'POST', csrf, headers: { 'Idempotency-Key': key, 'If-Match': `"v${inspection.managementVersion}"` }, body }, fetcher,
  ))
}

export function findProjectCompletionSubmission(original: ProjectCompletionSubmission, signal: AbortSignal) {
  const { inspection, key } = original
  const project = ref(inspection.projectId)
  return projectCompletionLookup(inspection.sessionRef, signal, async (fetcher) => {
    try {
      return await requestJson('/api/v1/me/project-operations/by-key', decodeEnvelope(value => completionReceipt(value, project)),
        { headers: { 'Idempotency-Key': key } }, fetcher)
    }
    catch (failure) {
      if (failure instanceof ApiFailure && failure.status === 404 && failure.code === 'RESOURCE_NOT_FOUND') return null
      throw failure
    }
  })
}

export function changeProjectState(command: ProjectStateCommand, csrf: CsrfProof) {
  const { projectId, key, action, managementVersion, ownerSetVersion, businessStatus } = command
  const classification = action === 'PROJECT_CLASSIFIED'
  const body = { managementVersion, ownerSetVersion, businessStatus, confirmed: true, ...(classification
    ? { projectType: command.projectType, impact: command.impact, acknowledged: command.acknowledged }
    : { note: command.note }) }
  return requestJson(`/api/v1/projects/${ref(projectId)}/${classification ? 'classification' : 'business-status'}`, decodeEnvelope(value => receipt(value, action, projectId)), {
    method: 'POST', csrf, headers: { 'Idempotency-Key': key, 'If-Match': `"v${managementVersion}"` }, body,
  })
}
