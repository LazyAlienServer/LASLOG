import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { securityInstant, securityTimeKey } from './browser-sessions'
import { withExecution } from './game-execution'
import type { ExecutionState } from './game-execution'
export interface OfflineIdentity { linkRef: string, mode: 'OFFLINE', identityUuid: string, state: 'ACTIVE', revision: string, linkedAt: string }
export interface OfflineReleased { operationRef: string, linkRef: string, mode: 'OFFLINE', identityUuid: string, state: 'RELEASED', revision: string, releasedAt: string, repeated: boolean, executionState?: ExecutionState }
export interface OfflineReleaseStatus { operationRef: string, linkRef: string, mode: 'OFFLINE', identityUuid: string, state: 'RELEASED', revision: string, releasedAt: string, execution: { state: ExecutionState, pendingCommands: string, appliedCommands: string }, physical: { state: 'UNKNOWN' | 'PHYSICAL_CLOSED' | 'NOT_REQUIRED' } }
const uuid = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(value)
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export function decodeOfflineIdentity(value: unknown, identityUuid: string): OfflineIdentity {
  if (!isRecord(value) || !uuid(value.linkRef) || value.identityUuid !== identityUuid || !uuid(value.identityUuid) || value.mode !== 'OFFLINE' || value.state !== 'ACTIVE' || !revision(value.revision) || !securityInstant(value.linkedAt)) throw new Error('Invalid current own offline link')
  return { linkRef: value.linkRef, mode: 'OFFLINE', identityUuid, state: 'ACTIVE', revision: value.revision, linkedAt: value.linkedAt }
}
function releasedFact(value: unknown) {
  if (!isRecord(value) || !uuid(value.operationRef) || !uuid(value.linkRef) || !uuid(value.identityUuid) || value.mode !== 'OFFLINE' || value.state !== 'RELEASED' || !revision(value.revision) || !securityInstant(value.releasedAt)) throw new Error('Invalid offline release fact')
  return { operationRef: value.operationRef, linkRef: value.linkRef, mode: 'OFFLINE' as const, identityUuid: value.identityUuid, state: 'RELEASED' as const, revision: value.revision, releasedAt: value.releasedAt }
}
export function fetchOfflineIdentity(identityUuid: string) { if (!uuid(identityUuid)) throw new Error('Invalid offline identity'); return requestJson(`/api/v1/me/minecraft/offline-identities/${identityUuid}`, decodeEnvelope(value => decodeOfflineIdentity(value, identityUuid))) }
export async function releaseOfflineIdentity(checked: OfflineIdentity, key: string): Promise<OfflineReleased> {
  if (!uuid(checked.linkRef) || !uuid(checked.identityUuid) || checked.mode !== 'OFFLINE' || checked.state !== 'ACTIVE' || !revision(checked.revision)) throw new Error('Invalid offline release inspection')
  return requestJson(`/api/v1/me/minecraft/offline-identities/${checked.linkRef}/release`, decodeEnvelope(withExecution((value): OfflineReleased => {
    const result = releasedFact(value)
    if (!isRecord(value) || typeof value.repeated !== 'boolean' || result.linkRef !== checked.linkRef || result.identityUuid !== checked.identityUuid || BigInt(result.revision) !== BigInt(checked.revision) + 1n || securityTimeKey(result.releasedAt) < securityTimeKey(checked.linkedAt)) throw new Error('Swapped offline release receipt')
    return { ...result, repeated: value.repeated }
  })), { method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key }, body: { confirmed: true, saveHandoverAcknowledged: true, expectedRevision: checked.revision } })
}
export function decodeOfflineReleaseStatus(value: unknown, operationRef: string): OfflineReleaseStatus {
  const result = releasedFact(value)
  if (!isRecord(value) || result.operationRef !== operationRef || !isRecord(value.execution) || !revision(value.execution.pendingCommands) || !revision(value.execution.appliedCommands) || !isRecord(value.physical) || !['UNKNOWN', 'PHYSICAL_CLOSED', 'NOT_REQUIRED'].includes(String(value.physical.state))) throw new Error('Invalid own release operation outcome')
  const expected = BigInt(value.execution.pendingCommands) > 0n ? 'ENFORCEMENT_PENDING' : BigInt(value.execution.appliedCommands) > 0n ? 'APPLIED' : 'NOT_REQUIRED'
  if (value.execution.state !== expected) throw new Error('Contradictory operation command counts')
  return { ...result, execution: { state: expected, pendingCommands: value.execution.pendingCommands, appliedCommands: value.execution.appliedCommands }, physical: { state: value.physical.state as OfflineReleaseStatus['physical']['state'] } }
}
export function fetchOfflineReleaseStatus(receipt: OfflineReleased) {
  if (!uuid(receipt.operationRef)) throw new Error('Invalid operation reference')
  return requestJson(`/api/v1/me/minecraft/offline-unlink-operations/${receipt.operationRef}`, decodeEnvelope(value => { const result = decodeOfflineReleaseStatus(value, receipt.operationRef); if (result.linkRef !== receipt.linkRef || result.identityUuid !== receipt.identityUuid || result.revision !== receipt.revision || result.releasedAt !== receipt.releasedAt) throw new Error('Swapped original operation fact'); return result }))
}
