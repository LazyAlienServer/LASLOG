import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { decodeExecutionStatus, executionHeader, executionRead } from './game-execution'
import { connectionPath } from './minecraft-connections'
import type { ConnectionScope, MinecraftConnection } from './minecraft-connections'
import { pageInstant, protectedCursor } from './protected-page'
import { normalizeServerText } from './servers'

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/

export interface ConnectionEndReceipt {
  operationRef: string
  progress: 'ENFORCEMENT_PENDING' | 'APPLIED' | 'PENDING' | 'CLAIMED' | 'NO_ACTION' | 'UNCERTAIN' | 'EXECUTED'
  physical: 'UNKNOWN' | 'PHYSICAL_CLOSED'
  endedAt?: string
  outcome?: string | null
}

export async function inspectScopedEnd(scope: ConnectionScope, checked: MinecraftConnection) {
  if (scope.kind !== 'server' || !uuid.test(checked.connectionId)) throw new Error('Invalid end inspection target')
  return requestJson(`${connectionPath(scope)}/${checked.connectionId}/end-inspection`, decodeEnvelope((value) => {
    if (!isRecord(value) || value.serverId !== scope.id || value.connectionId !== checked.connectionId || value.stateVersion !== checked.stateVersion) throw new Error('Wrong connection end inspection')
    const inspection = protectedCursor(value.inspectionRef)
    if (!inspection) throw new Error('Missing end inspection reference')
    return inspection
  }))
}

interface EndTarget { scope: ConnectionScope, checked: MinecraftConnection }

function decodeReceipt(value: unknown, target: EndTarget, operation?: string, response?: Response): ConnectionEndReceipt {
  const { scope, checked } = target
  if (!isRecord(value) || typeof value.operationRef !== 'string' || !uuid.test(value.operationRef)
    || (operation && value.operationRef !== operation) || value.connectionId !== checked.connectionId) throw new Error('Wrong connection receipt')
  const operationRef = value.operationRef
  if (scope.kind === 'server') {
    const { state, outcome, physicalState } = value
    if (value.serverId !== scope.id || !(state === 'PENDING' || state === 'CLAIMED' || state === 'NO_ACTION' || state === 'UNCERTAIN' || state === 'EXECUTED')
      || (state === 'EXECUTED' ? physicalState !== 'PHYSICAL_CLOSED' || outcome !== 'PHYSICAL_CLOSED' : physicalState !== 'UNKNOWN')
      || (state === 'NO_ACTION' ? !['OTHER', 'UNKNOWN', 'STALE', 'AUTHORITY_LOST'].includes(String(outcome))
        : state === 'UNCERTAIN' ? outcome !== 'UNCERTAIN' : (state === 'PENDING' || state === 'CLAIMED') && outcome !== null)) throw new Error('Invalid scoped end receipt')
    return { operationRef, progress: state, physical: state === 'EXECUTED' ? 'PHYSICAL_CLOSED' : 'UNKNOWN', outcome: outcome as string | null }
  }
  if ((scope.kind === 'gateway' ? value.gatewayId !== scope.id : Object.hasOwn(value, 'gatewayId'))
    || value.state !== 'ENDED' || value.revision !== (BigInt(checked.stateVersion) + 1n).toString()
    || !pageInstant(value.endedAt)) throw new Error('Invalid exact end receipt')
  if (response) {
    const progress = executionHeader(response)
    if ((progress !== 'ENFORCEMENT_PENDING' && progress !== 'APPLIED') || typeof value.repeated !== 'boolean') throw new Error('Missing exact end execution')
    return { operationRef, progress, physical: 'UNKNOWN', endedAt: value.endedAt }
  }
  const execution = decodeExecutionStatus(value.execution)
  if (Number(execution.pendingCommands) + Number(execution.appliedCommands) !== 1 || execution.state === 'NOT_REQUIRED'
    || !isRecord(value.physical) || (value.physical.state !== 'UNKNOWN' && value.physical.state !== 'PHYSICAL_CLOSED')) throw new Error('Invalid exact end status')
  return { operationRef, progress: execution.state, physical: value.physical.state, endedAt: value.endedAt }
}

export async function endMinecraftConnection(target: EndTarget, key: string, reason: string, inspection: string | null) {
  const { scope, checked } = target
  if (!uuid.test(checked.connectionId) || checked.state !== 'IDENTITY_CONFIRMED' || checked.physicalState !== 'UNKNOWN') throw new Error('Invalid connection end target')
  if (scope.kind === 'server' && !protectedCursor(inspection)) throw new Error('Missing scoped end inspection')
  return requestJson(`${connectionPath(scope)}/${checked.connectionId}/end`, decodeEnvelope((value, response) => decodeReceipt(value, target, undefined, response)), {
    method: 'POST', csrf: await fetchProof(), headers: { 'Idempotency-Key': key },
    body: {
      expectedRevision: checked.stateVersion, confirmed: true,
      ...(scope.kind !== 'own' ? { reason: normalizeServerText(reason, 512, true, false) } : {}),
      ...(scope.kind === 'server' ? { inspectionRef: inspection } : {}),
    },
  })
}

export function fetchConnectionEnd(target: EndTarget, lookup: { operation: string } | { key: string }, signal?: AbortSignal) {
  const { scope } = target
  const operation = 'operation' in lookup ? lookup.operation : undefined
  if (operation !== undefined && !uuid.test(operation)) throw new Error('Invalid operation reference')
  const path = scope.kind === 'server' ? `/api/v1/servers/${scope.id}/connection-end-operations`
    : `/api/v1/me/minecraft/${scope.kind === 'gateway' ? 'platform-' : ''}connection-end-operations`
  return executionRead(`${path}/${operation ?? 'by-key'}`, value => decodeReceipt(value, target, operation), signal, 'key' in lookup ? lookup.key : undefined)
}
