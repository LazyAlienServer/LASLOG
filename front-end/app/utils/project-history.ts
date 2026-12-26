import { decodeEnvelope, isRecord, requestJson } from './api'
import { protectedCursor, pageInstant, protectedPageQuery, pageTimeKey } from './protected-page'
export type ProjectHistoryResource = 'PROFILE' | 'MEMBER_INVITATION' | 'MEMBERSHIP' | 'ROLE' | 'ROLE_ASSIGNMENT' | 'ADMINISTRATOR_ASSIGNMENT' | 'OWNER_PROPOSAL'
export interface ProjectEvent { eventId: string, projectId: string, actor: { principalId: string | null, kind: 'USER' | 'DELETED_USER' | 'SYSTEM' }, action: string, targetId: string | null, outcome: 'SUCCEEDED' | 'DENIED' | 'UNAVAILABLE', reason: string | null, reasonExpired: boolean, occurredAt: string, previousVisibility: 'MEMBER_VISIBLE' | 'PROJECT_PRIVATE' | null, resultingVisibility: 'MEMBER_VISIBLE' | 'PROJECT_PRIVATE' | null, consent: { proposerId: string, candidateId: string, response: 'APPROVE' | 'REJECT', respondedAt: string, ownerSetVersion: string } | null }
export interface ProjectHistory { items: ProjectEvent[], nextCursor: string | null }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export function fetchProjectHistory(projectId: string, resource: { type: ProjectHistoryResource, id: string } | null = null, cursor: string | null = null) {
  if (!uuid.test(projectId) || (resource && (!uuid.test(resource.id) || !['PROFILE', 'MEMBER_INVITATION', 'MEMBERSHIP', 'ROLE', 'ROLE_ASSIGNMENT', 'ADMINISTRATOR_ASSIGNMENT', 'OWNER_PROPOSAL'].includes(resource.type)))) throw new Error('Invalid bounded project history scope')
  const query = protectedPageQuery(cursor, 20)
  return requestJson(`/api/v1/projects/${projectId.toLowerCase()}/${resource ? 'history' : 'audit'}${query}${resource ? `&resourceType=${resource.type}&resourceId=${resource.id.toLowerCase()}` : ''}`, decodeEnvelope((value): ProjectHistory => {
    if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid project history page')
    const items = value.items.map((row): ProjectEvent => {
      if (!isRecord(row) || typeof row.eventId !== 'string' || !uuid.test(row.eventId) || row.projectId !== projectId.toLowerCase() || !isRecord(row.actor) || typeof row.actor.kind !== 'string' || !['USER', 'DELETED_USER', 'SYSTEM'].includes(row.actor.kind) || (row.actor.kind === 'SYSTEM' ? row.actor.principalId !== null : typeof row.actor.principalId !== 'string' || !uuid.test(row.actor.principalId)) || typeof row.action !== 'string' || !/^[A-Z][A-Z0-9_]{0,79}$/.test(row.action) || (row.targetId !== null && (typeof row.targetId !== 'string' || !uuid.test(row.targetId))) || typeof row.outcome !== 'string' || !['SUCCEEDED', 'DENIED', 'UNAVAILABLE'].includes(row.outcome) || typeof row.reasonExpired !== 'boolean' || (row.reason !== null && typeof row.reason !== 'string') || (row.reasonExpired && row.reason !== null) || !pageInstant(row.occurredAt) || [row.previousVisibility, row.resultingVisibility].some(item => item !== null && (typeof item !== 'string' || !['MEMBER_VISIBLE', 'PROJECT_PRIVATE'].includes(item)))) throw new Error('Invalid safe project business event')
      let consent: ProjectEvent['consent'] = null
      if (row.consent !== null) {
        const proof = row.consent
        if (!isRecord(proof) || typeof proof.proposerId !== 'string' || !uuid.test(proof.proposerId) || typeof proof.candidateId !== 'string' || !uuid.test(proof.candidateId) || typeof proof.response !== 'string' || !['APPROVE', 'REJECT'].includes(proof.response) || !pageInstant(proof.respondedAt) || typeof proof.ownerSetVersion !== 'string' || !/^(0|[1-9][0-9]{0,18})$/.test(proof.ownerSetVersion) || BigInt(proof.ownerSetVersion) > 9223372036854775807n || row.action !== `OWNER_${proof.response}`) throw new Error('Invalid required owner governance consent evidence')
        consent = { proposerId: proof.proposerId, candidateId: proof.candidateId, response: proof.response as 'APPROVE' | 'REJECT', respondedAt: proof.respondedAt, ownerSetVersion: proof.ownerSetVersion }
      }
      return { eventId: row.eventId, projectId: row.projectId, actor: { principalId: row.actor.principalId as string | null, kind: row.actor.kind as ProjectEvent['actor']['kind'] }, action: row.action, targetId: row.targetId as string | null, outcome: row.outcome as ProjectEvent['outcome'], reason: row.reason as string | null, reasonExpired: row.reasonExpired, occurredAt: row.occurredAt, previousVisibility: row.previousVisibility as ProjectEvent['previousVisibility'], resultingVisibility: row.resultingVisibility as ProjectEvent['resultingVisibility'], consent }
    })
    if (new Set(items.map(row => row.eventId)).size !== items.length || items.some((row, index) => index > 0 && (pageTimeKey(row.occurredAt) > pageTimeKey(items[index - 1]!.occurredAt) || (pageTimeKey(row.occurredAt) === pageTimeKey(items[index - 1]!.occurredAt) && row.eventId >= items[index - 1]!.eventId)))) throw new Error('Invalid project history ordering')
    return { items, nextCursor: protectedCursor(value.nextCursor) }
  }))
}
