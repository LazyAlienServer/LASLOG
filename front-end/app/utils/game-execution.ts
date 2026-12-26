import { decodeEnvelope, isRecord, requestJson } from './api'
import type { Decoder } from './api'
export type ExecutionState = 'ENFORCEMENT_PENDING' | 'APPLIED' | 'NOT_REQUIRED'
export interface ExecutionStatus { state: ExecutionState, pendingCommands: string, appliedCommands: string }
export type ExecutionKind = 'SERVER' | 'BAN' | 'BAN_OWN' | 'VISITOR' | 'VISITOR_OWN' | 'PRINCIPAL' | 'GATEWAY'
export interface ExecutionReference { kind: ExecutionKind, reference: string, scope?: string, initialState?: ExecutionState }
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const decimal = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export function executionHeader(response?: Response): ExecutionState | undefined {
  const state = response?.headers.get('X-Game-Execution')
  if (!state) { if (response?.status === 202) throw new Error('Missing execution status'); return undefined }
  if (!['ENFORCEMENT_PENDING', 'APPLIED', 'NOT_REQUIRED'].includes(state) || (response?.status === 202) !== (state === 'ENFORCEMENT_PENDING')) throw new Error('Contradictory execution header')
  return state as ExecutionState
}
export function withExecution<T extends object>(decode: Decoder<T>): Decoder<T & { executionState?: ExecutionState }> { return (value, response) => { const row = decode(value); const state = executionHeader(response); return state ? { ...row, executionState: state } : row } }
export function decodeExecutionStatus(value: unknown): ExecutionStatus {
  if (!isRecord(value) || !decimal(value.pendingCommands) || !decimal(value.appliedCommands) || value.state !== (BigInt(value.pendingCommands) > 0n ? 'ENFORCEMENT_PENDING' : BigInt(value.appliedCommands) > 0n ? 'APPLIED' : 'NOT_REQUIRED')) throw new Error('Invalid execution status')
  return { state: value.state as ExecutionState, pendingCommands: value.pendingCommands, appliedCommands: value.appliedCommands }
}
export function executionRead<T>(path: string, decoder: Decoder<T>, signal?: AbortSignal, key?: string) {
  return requestJson(path, decodeEnvelope(decoder), key ? { headers: { 'Idempotency-Key': key } } : {}, signal
    ? (input, init) => fetch(input, { ...init, signal: AbortSignal.any([signal, init.signal!]) })
    : undefined)
}
export function fetchGameExecution(checked: ExecutionReference, signal?: AbortSignal) {
  if (!uuid.test(checked.reference)) throw new Error('Invalid execution reference')
  const id = checked.reference; let path: string
  switch (checked.kind) {
    case 'SERVER': path = `/api/v1/servers/${id}/execution`; break
    case 'BAN': case 'BAN_OWN': if (!checked.scope || !uuid.test(checked.scope)) throw new Error('Invalid execution scope'); path = `/api/v1/servers/${checked.scope}/bans/${id}/execution${checked.kind === 'BAN_OWN' ? '/me' : ''}`; break
    case 'VISITOR': path = `/api/v1/admin/visitor-assignments/${id}/execution`; break
    case 'VISITOR_OWN': path = `/api/v1/me/visitor-assignments/${id}/execution`; break
    case 'PRINCIPAL': path = `/api/v1/admin/platform-access/${id}/execution`; break
    case 'GATEWAY': path = `/api/v1/admin/gateways/${id}/execution`; break
    default: throw new Error('Invalid execution kind')
  }
  return executionRead(path, decodeExecutionStatus, signal)
}
