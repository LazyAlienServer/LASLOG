import { ApiFailure, decodeEnvelope, isRecord, requestJson } from '~/utils/api'

export const auditModules = ['PLATFORM', 'SERVER', 'PROJECT', 'WORK', 'ANNOUNCEMENT', 'POLL', 'GATEWAY', 'DELIVERY', 'OTHER'] as const
export const auditTargets = ['MEMBER', 'SERVER', 'PROJECT', 'WORK', 'ANNOUNCEMENT', 'POLL'] as const
export const auditOutcomes = ['SUCCEEDED', 'DENIED', 'UNAVAILABLE'] as const
export const auditActors = ['HUMAN', 'SYSTEM'] as const
const evidenceStates = ['CURRENT', 'DEGRADED', 'UNKNOWN', 'DISABLED'] as const
const uuidPattern = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i
const actionPattern = /^[A-Z][A-Z0-9_]{1,47}$/
const instantPattern = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?Z$/

const unconfirmedQualification = {
  AUTHENTICATION_STATE_UNAVAILABLE: true,
  AUTHORIZATION_STATE_UNAVAILABLE: true,
  SSO_STATE_UNAVAILABLE: true,
}
export function isQualificationFailure(cause: unknown): boolean {
  return cause instanceof ApiFailure && (cause.status === 401 || cause.status === 403
    || cause.code !== null && Object.hasOwn(unconfirmedQualification, cause.code))
}

export function isAuditId(value: unknown): value is string {
  return typeof value === 'string' && uuidPattern.test(value)
}
export function isAuditAction(value: string): boolean {
  return actionPattern.test(value)
}
export function isChoice<T extends string>(options: readonly T[], value: unknown): value is T {
  return typeof value === 'string' && options.some(option => option === value)
}
function choice<T extends string>(options: readonly T[], value: unknown): T {
  if (!isChoice(options, value)) throw new Error('Unknown value')
  return value
}
function obj(value: unknown) {
  if (!isRecord(value)) throw new Error('Invalid object')
  return value
}
function text(value: unknown, format: RegExp) {
  if (typeof value !== 'string' || !format.test(value)) throw new Error('Invalid text')
  return value
}
function timestamp(value: unknown) {
  const at = text(value, instantPattern)
  if (Number.isNaN(Date.parse(at))) throw new Error('Invalid date')
  return at
}
function count(value: unknown) {
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) throw new Error('Invalid count')
  return value
}
function decimal(value: unknown) {
  return text(value, /^(0|[1-9]\d{0,18})$/)
}
function flag(value: unknown) {
  if (typeof value !== 'boolean') throw new Error('Invalid flag')
  return value
}
function optional<T>(value: unknown, decode: (raw: unknown) => T) {
  return value == null ? null : decode(value)
}
function evidence(raw: unknown) {
  const value = obj(raw)
  return { state: choice(evidenceStates, value.state), observedAt: optional(value.observedAt, timestamp), evidence: text(value.evidence, actionPattern) }
}
function decodeStatus(raw: unknown) {
  const value = obj(raw)
  const transfer = obj(value.transfer), gateway = obj(value.gateway), delivery = obj(value.delivery), execution = obj(value.execution)
  return {
    asOf: timestamp(value.asOf), application: evidence(value.application), database: evidence(value.database), storage: evidence(value.storage),
    transfer: {
      check: evidence(transfer.check), uploads: count(transfer.uploads), uploadLimit: count(transfer.uploadLimit),
      downloads: count(transfer.downloads), downloadLimit: count(transfer.downloadLimit), ordinary: count(transfer.ordinary),
      ordinaryLimit: count(transfer.ordinaryLimit), derivatives: count(transfer.derivatives),
      uploadRejected: decimal(transfer.uploadRejected), downloadRejected: decimal(transfer.downloadRejected),
    },
    gateway: { check: evidence(gateway.check), expected: optional(gateway.expected, decimal), fresh: optional(gateway.fresh, decimal) },
    delivery: { check: evidence(delivery.check), delivered: optional(delivery.delivered, count), failed: optional(delivery.failed, count) },
    reconciliation: evidence(value.reconciliation),
    process: optional(value.process, rawProcess => {
      const process = obj(rawProcess)
      return {
        startedAt: timestamp(process.startedAt), uptimeMillis: decimal(process.uptimeMillis),
        buildVersion: optional(process.buildVersion, v => text(v, /^[A-Za-z0-9][A-Za-z0-9._+-]{0,63}$/)),
      }
    }),
    databasePool: optional(value.databasePool, rawPool => {
      const pool = obj(rawPool)
      return { active: count(pool.active), idle: count(pool.idle), waiting: count(pool.waiting), limit: count(pool.limit) }
    }),
    storageVolume: optional(value.storageVolume, rawVolume => {
      const volume = obj(rawVolume)
      return { observedAt: timestamp(volume.observedAt), files: decimal(volume.files), bytes: decimal(volume.bytes), freeBytes: decimal(volume.freeBytes), totalBytes: decimal(volume.totalBytes) }
    }),
    execution: { check: evidence(execution.check), pending: optional(execution.pending, count), lowerBound: optional(execution.lowerBound, flag) },
  }
}
function decodeEvent(raw: unknown) {
  const value = obj(raw)
  return {
    id: text(value.id, uuidPattern), occurredAt: timestamp(value.occurredAt), actorKind: choice(auditActors, value.actorKind),
    actorId: optional(value.actorId, v => text(v, uuidPattern)), module: choice(auditModules, value.module),
    action: text(value.action, actionPattern), outcome: choice(auditOutcomes, value.outcome),
    target: optional(value.target, (v) => {
      const target = obj(v)
      return { kind: choice(auditTargets, target.kind), id: text(target.id, uuidPattern) }
    }),
  }
}
function decodePage(raw: unknown) {
  const value = obj(raw)
  if (!Array.isArray(value.items) || value.items.length > 50) throw new Error('Invalid page')
  return { items: value.items.map(decodeEvent), nextCursor: optional(value.nextCursor, v => text(v, /^[A-Za-z0-9_-]{24,8192}$/)) }
}
function decodeDetail(raw: unknown) {
  const value = obj(raw)
  return { event: decodeEvent(value.event), requestId: optional(value.requestId, v => text(v, uuidPattern)) }
}
function read<T>(path: string, decode: (raw: unknown) => T, signal: AbortSignal) {
  return requestJson(path, decodeEnvelope(decode), {}, (url, options) => fetch(url, {
    ...options, signal: AbortSignal.any(options.signal ? [signal, options.signal] : [signal]),
  }))
}
const auditBase = '/api/v1/admin/audit/events'
export const readOperations = (signal: AbortSignal) => read('/api/v1/admin/operations/status', decodeStatus, signal)
export const readAuditPage = (parameters: URLSearchParams, signal: AbortSignal) => read(`${auditBase}?${parameters}`, decodePage, signal)
export const readAuditDetail = (id: string, signal: AbortSignal) => {
  if (!isAuditId(id)) throw new Error('Invalid event ID')
  return read(`${auditBase}/${id}`, decodeDetail, signal)
}
export type AuditEvent = ReturnType<typeof decodeEvent>
export type AuditPage = ReturnType<typeof decodePage>
export type AuditDetail = ReturnType<typeof decodeDetail>
export const auditModuleNames = { PLATFORM: '平台治理', SERVER: '服务器', PROJECT: '项目', WORK: '工件', ANNOUNCEMENT: '公告', POLL: '投票治理', GATEWAY: '网关', DELIVERY: '投递', OTHER: '其他' }
export const auditTargetNames = { MEMBER: '成员', SERVER: '服务器', PROJECT: '项目', WORK: '工件', ANNOUNCEMENT: '公告', POLL: '投票' }
export const auditOutcomeNames = { SUCCEEDED: '成功', DENIED: '拒绝', UNAVAILABLE: '不可用' }
export const auditActorNames = { HUMAN: '人员', SYSTEM: '系统' }
