import { decodeEnvelope, isRecord, requestJson } from './api'
import type { CsrfProof } from './api'
import { securityInstant, securityTimeKey } from './browser-sessions'
import { decodeExecutionStatus, executionHeader } from './game-execution'
import type { ExecutionState, ExecutionStatus } from './game-execution'
import type { MinecraftIdentity } from './minecraft-identities'

const identities = '/api/v1/me/minecraft/premium-identities'
const operations = '/api/v1/me/minecraft/premium-unlink-operations'
const uuid = (value: unknown): value is string => typeof value === 'string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(value)
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n

export interface PremiumIdentity { linkRef: string, identityUuid: string, linkedAt: string, revision: string }
export interface PremiumReleased { operationRef: string, linkRef: string, identityUuid: string, revision: string, releasedAt: string }
export interface PremiumReleaseReceipt extends PremiumReleased { repeated: boolean, executionState: ExecutionState }
export interface PremiumReleaseStatus extends PremiumReleased { execution: ExecutionStatus, physical: { state: 'UNKNOWN' | 'PHYSICAL_CLOSED' | 'NOT_REQUIRED' } }
export interface PremiumReleaseCommand { checked: PremiumIdentity, key: string }

export function fetchPremiumIdentity(selected: MinecraftIdentity) {
  if (selected.mode !== 'PREMIUM' || !uuid(selected.identityUuid) || !uuid(selected.linkRef)) throw new Error('Invalid own Premium binding')
  return requestJson(`${identities}/${selected.identityUuid}`, decodeEnvelope((value): PremiumIdentity => {
    if (!isRecord(value) || value.mode !== 'PREMIUM' || value.state !== 'ACTIVE'
      || value.linkRef !== selected.linkRef || value.identityUuid !== selected.identityUuid
      || !revision(value.revision) || !securityInstant(value.linkedAt)
      || securityTimeKey(value.linkedAt) !== securityTimeKey(selected.linkedAt)) throw new Error('Wrong current own Premium binding')
    return { linkRef: selected.linkRef, identityUuid: selected.identityUuid, linkedAt: value.linkedAt, revision: value.revision }
  }))
}

function releasedFact(value: unknown): PremiumReleased {
  if (!isRecord(value) || value.mode !== 'PREMIUM' || value.state !== 'RELEASED' || !uuid(value.operationRef)
    || !uuid(value.linkRef) || !uuid(value.identityUuid) || !revision(value.revision) || !securityInstant(value.releasedAt)) throw new Error('Invalid Premium release fact')
  return { operationRef: value.operationRef, linkRef: value.linkRef, identityUuid: value.identityUuid, revision: value.revision, releasedAt: value.releasedAt }
}

function requireOriginal(fact: PremiumReleased, checked: PremiumIdentity) {
  if (fact.linkRef !== checked.linkRef || fact.identityUuid !== checked.identityUuid
    || BigInt(fact.revision) !== BigInt(checked.revision) + 1n
    || securityTimeKey(fact.releasedAt) < securityTimeKey(checked.linkedAt)) throw new Error('Wrong Premium release generation')
}

export function releasePremiumIdentity({ checked, key }: PremiumReleaseCommand, csrf: CsrfProof) {
  return requestJson(`${identities}/${checked.linkRef}/release`, decodeEnvelope((value, response): PremiumReleaseReceipt => {
    const result = releasedFact(value)
    requireOriginal(result, checked)
    const executionState = executionHeader(response)
    if (!isRecord(value) || typeof value.repeated !== 'boolean' || !executionState
      || (response?.status !== 200 && response?.status !== 202)) throw new Error('Invalid Premium release receipt')
    return { ...result, repeated: value.repeated, executionState }
  }), { method: 'POST', csrf, headers: { 'Idempotency-Key': key }, body: { confirmed: true, expectedRevision: checked.revision } })
}

function statusFact(value: unknown): PremiumReleaseStatus {
  const result = releasedFact(value)
  if (!isRecord(value) || !isRecord(value.physical)) throw new Error('Invalid Premium operation status')
  const state = value.physical.state
  const execution = decodeExecutionStatus(value.execution)
  if ((state !== 'UNKNOWN' && state !== 'PHYSICAL_CLOSED' && state !== 'NOT_REQUIRED')
    || (state === 'NOT_REQUIRED') !== (execution.state === 'NOT_REQUIRED')) throw new Error('Invalid Premium physical evidence')
  return { ...result, execution, physical: { state } }
}

export function fetchPremiumReleaseByKey({ checked, key }: PremiumReleaseCommand) {
  return requestJson(`${operations}/by-key`, decodeEnvelope((value) => {
    const result = statusFact(value)
    requireOriginal(result, checked)
    return result
  }), { headers: { 'Idempotency-Key': key } })
}

export function fetchPremiumReleaseStatus(checked: PremiumReleased) {
  return requestJson(`${operations}/${checked.operationRef}`, decodeEnvelope((value) => {
    const result = statusFact(value)
    if (result.operationRef !== checked.operationRef || result.linkRef !== checked.linkRef || result.identityUuid !== checked.identityUuid
      || result.revision !== checked.revision || securityTimeKey(result.releasedAt) !== securityTimeKey(checked.releasedAt)) throw new Error('Wrong original Premium operation')
    return result
  }))
}
