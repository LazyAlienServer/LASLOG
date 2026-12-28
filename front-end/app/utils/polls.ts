import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { decodeMentionCandidates, decodeReferenceBody } from './resource-references'

export const pollScopes = ['PLATFORM', 'SERVER', 'PROJECT'] as const
export type PollScope = typeof pollScopes[number]
export const pollUuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i
const tagPattern = /^"[0-9a-f]{64}"$/
function invalid(): never { throw new Error('Invalid poll response') }
function record(value: unknown) { return isRecord(value) ? value : invalid() }
function text(value: unknown) { return typeof value === 'string' ? value : invalid() }
function id(value: unknown) { const s = text(value); return pollUuid.test(s) ? s : invalid() }
function boolean(value: unknown) { return typeof value === 'boolean' ? value : invalid() }
function uint(value: unknown) { return typeof value === 'number' && Number.isSafeInteger(value) && value >= 0 ? value : invalid() }
function instant(value: unknown) { const s = text(value); return /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/.test(s) && Number.isFinite(Date.parse(s)) ? s : invalid() }
function nullable<T>(value: unknown, decode: (v: unknown) => T) { return value === null ? null : decode(value) }
function choice<const T extends string>(value: unknown, choices: readonly T[]): T { return choices.includes(value as T) ? value as T : invalid() }
function array<T>(value: unknown, decode: (v: unknown) => T) { return Array.isArray(value) ? value.map(decode) : invalid() }
function labelOption(value: unknown) { const r = record(value); return { id: id(r.optionId), label: text(r.label), position: uint(r.position) } }
export interface Poll {
  id: string; kind: PollScope; scopeId: string | null; title: string; description: string; referenceContent?: true
  state: 'DRAFT' | 'OPEN' | 'CLOSED' | 'CANCELLED'; archived: boolean; version: string
  privacy: 'PROTECTED' | 'NAMED'; selectionMode: 'SINGLE_CHOICE' | 'MULTIPLE_CHOICE'; maxSelections: number
  abstention: boolean; resultVisibility: 'AFTER_CLOSE' | 'AFTER_VOTE' | 'LIVE'; outcomeType: 'DECISION' | 'SURVEY'
  quorum: number | null; ratioNumerator: number | null; ratioDenominator: number | null
  visitorAdmission: boolean; visitorVoting: boolean; deadline: string | null; notifyEligible: boolean
  cancellationReason: string | null; cancelledAt: string | null; cancelledBy: string | null; options: { id: string; label: string; position: number }[]
}
function detail(value: unknown): Poll {
  const a = record(value), r = record(a.poll)
  if (a.referenceContent !== undefined && a.referenceContent !== true) invalid()
  const kind = choice(r.scopeKind, pollScopes), project = nullable(r.projectId, id), server = nullable(r.serverId, id)
  if ((kind === 'PROJECT') !== !!project || (kind === 'SERVER') !== !!server) invalid()
  const options = array(a.options, labelOption).sort((a, b) => a.position - b.position)
  const maxSelections = uint(r.maxSelections)
  if (!options.length || new Set(options.map(o => o.id)).size !== options.length || !maxSelections || maxSelections > options.length) invalid()
  const state = choice(a.effectiveState, ['DRAFT', 'OPEN', 'CLOSED', 'CANCELLED'])
  const storedState = choice(r.state, ['DRAFT', 'OPEN', 'CLOSED', 'CANCELLED'])
  const selectionMode = choice(r.selectionMode, ['SINGLE_CHOICE', 'MULTIPLE_CHOICE'])
  const outcomeType = choice(r.outcomeType, ['DECISION', 'SURVEY'])
  if ((state !== storedState && !(storedState === 'OPEN' && state === 'CLOSED')) || (selectionMode === 'SINGLE_CHOICE' && maxSelections !== 1)
    || (outcomeType === 'DECISION' && (selectionMode !== 'SINGLE_CHOICE' || options.map(o => o.label).join(',') !== 'APPROVE,REJECT'))) invalid()
  return { id: id(r.pollId), kind, scopeId: project ?? server, title: text(r.title), description: text(r.description),
    state, archived: boolean(r.archived), version: String(uint(r.version)), ...(a.referenceContent === true ? { referenceContent: true as const } : {}),
    privacy: choice(r.privacy, ['PROTECTED', 'NAMED']), selectionMode, maxSelections,
    abstention: boolean(r.abstention), resultVisibility: choice(r.resultVisibility, ['AFTER_CLOSE', 'AFTER_VOTE', 'LIVE']), outcomeType,
    quorum: nullable(r.quorum, uint), ratioNumerator: nullable(r.ratioNumerator, uint), ratioDenominator: nullable(r.ratioDenominator, uint),
    visitorAdmission: boolean(r.visitorAdmission), visitorVoting: boolean(r.visitorVoting), deadline: nullable(r.deadline, instant), notifyEligible: boolean(r.notifyEligible),
    cancellationReason: nullable(r.cancellationReason, text), cancelledAt: nullable(r.cancelledAt, instant), cancelledBy: nullable(r.cancelledBy, id), options }
}
export type CheckedPoll = Poll & { tag: string, updatedAt: string }
const base = '/api/v1/polls'
export const pollPath = (pollId: string) => `${base}/${id(pollId)}`
function read<T>(path: string, decoder: (v: unknown) => T, signal?: AbortSignal) { return requestJson(path, decodeEnvelope(decoder), { signal }) }
function page<T>(decode: (v: unknown) => T) { return (v: unknown) => { const r = record(v); return { items: array(r.items, decode), cursor: nullable(r.nextCursor, text) } } }
function pagination(cursor: string | null) { const q = new URLSearchParams({ limit: '25' }); if (cursor !== null) q.set('cursor', cursor); return q }
export function listPolls(kind: PollScope, scope: string, archived: boolean, cursor: string | null, overview = false, signal?: AbortSignal) {
  const q = overview ? new URLSearchParams({ view: 'SERVER_OVERVIEW' }) : pagination(cursor)
  q.set('scopeKind', kind)
  if (!overview) q.set('archived', String(archived))
  if (kind !== 'PLATFORM') q.set('scopeId', id(scope))
  return read(`${base}?${q}`, (value) => {
    const result = page(row => {
      const d = detail(row)
      if (d.kind !== kind || d.scopeId !== q.get('scopeId') || d.archived !== archived || (overview && d.state !== 'OPEN')) invalid()
      return d
    })(value)
    if (overview && (result.items.length > 3 || result.cursor !== null)) invalid()
    return result
  }, signal)
}
export function pendingPolls(cursor: string | null, signal?: AbortSignal) {
  return read(`/api/v1/me/pending-decisions?${pagination(cursor)}`, page(value => { const d = detail(value); return d.state === 'OPEN' && d.outcomeType === 'DECISION' ? d : invalid() }), signal)
}
export function inspectPoll(pollId: string, signal?: AbortSignal) {
  return requestJson(pollPath(pollId), decodeEnvelope((value, response): CheckedPoll => {
    const d = detail(value), tag = response?.headers.get('ETag')
    if (d.id !== pollId || !tag || !tagPattern.test(tag)) return invalid()
    return { ...d, tag, updatedAt: instant(record(record(value).poll).updatedAt) }
  }), { signal })
}
export function readPollBody(poll: CheckedPoll, signal?: AbortSignal) {
  return requestJson(`${pollPath(poll.id)}/content`, decodeEnvelope((value, response) =>
    decodeReferenceBody(value, response, { version: poll.version })), { signal })
}
export function readPollPublicationMentions(poll: CheckedPoll, signal?: AbortSignal) {
  return read(`${pollPath(poll.id)}/publication-mentions?${new URLSearchParams({ version: poll.version })}`, decodeMentionCandidates, signal)
}
export interface PollAuthority { canManage: boolean; canIntervene: boolean }
export interface PollBallot { abstention: boolean; optionIds: string[] }
export interface PollOwnBallot extends PollBallot { id: string; acceptedAt: string }
export interface PollResult { participation: number; options: { id: string; total: number }[]; conclusion: 'PASSED' | 'FAILED' | 'NO_QUORUM' | null }
export interface PollFile { id: string; name: string; size: number }
export function pollAuthority(pollId: string) { return read<PollAuthority>(`${pollPath(pollId)}/authority`, v => { const r = record(v); return { canManage: boolean(r.canManage), canIntervene: boolean(r.canIntervene) } }) }
function ballot(v: unknown): PollBallot { const r = record(v); return { abstention: boolean(r.abstention), optionIds: array(r.optionIds, id) } }
export function ownBallot(pollId: string) { return read<PollOwnBallot>(`${pollPath(pollId)}/ballots/self`, v => { const r = record(v); return { ...ballot(r), id: id(r.ballotId), acceptedAt: instant(r.acceptedAt) } }) }
export function pollResults(poll: Pick<Poll, 'id' | 'options' | 'outcomeType'>, signal?: AbortSignal) {
  return read<PollResult>(`${pollPath(poll.id)}/results`, value => {
    const result = record(value)
    const participation = uint(result.participation)
    const conclusion = nullable(result.conclusion, c => choice(c, ['PASSED', 'FAILED', 'NO_QUORUM'] as const))
    if (!Array.isArray(result.options) || result.options.length !== poll.options.length
      || (poll.outcomeType === 'SURVEY' && conclusion !== null)) return invalid()
    const expected = new Set(poll.options.map(option => option.id))
    const options = result.options.map(item => {
      const row = record(item), optionId = id(row.optionId), total = uint(row.total)
      if (!expected.delete(optionId) || total > participation) return invalid()
      return { id: optionId, total }
    })
    return { participation, options, conclusion }
  }, signal)
}
export function pollFiles(pollId: string) { return read<PollFile[]>(`${pollPath(pollId)}/files`, v => array(v, item => {
  const r = record(item); if (id(r.pollId) !== pollId) invalid()
  return { id: id(r.fileId), name: text(r.displayName), size: uint(r.size) }
})) }
const actions = ['POLL_CREATED', 'POLL_DRAFT_SAVED', 'POLL_DRAFT_DELETED', 'POLL_OPEN', 'POLL_CLOSE', 'POLL_EXTEND', 'POLL_CANCEL', 'POLL_ARCHIVE', 'POLL_BALLOT_SUBMITTED', 'POLL_BALLOT_WITHDRAWN', 'POLL_FILE_UPLOADED', 'POLL_FILE_DELETED'] as const
export type PollAction = typeof actions[number]
export interface PollReceipt { operationId: string; pollId: string | null; action: PollAction; version: string; acceptedAt: string }
export type PollDraftOutcome = (receipt: PollReceipt | null) => Promise<void>
function receipt(v: unknown): PollReceipt {
  const r = record(v), version = text(r.version)
  if (r.outcome !== 'SUCCEEDED' || !/^(0|[1-9]\d{0,18})$/.test(version) || BigInt(version) > 9223372036854775807n) invalid()
  return { operationId: id(r.operationId), pollId: nullable(r.pollId, id), action: choice(r.action, actions), version, acceptedAt: instant(r.acceptedAt) }
}
export interface PollWrite {
  path: string
  method: 'POST' | 'PUT' | 'DELETE'
  action: PollAction
  pollId: string | null
  tag?: string
  payload: { body: Record<string, unknown> } | { octetStream: File }
}
export interface PollAttempt { key: string, action: PollAction, pollId: string | null, operationId?: string }
function bindReceipt(r: PollReceipt, attempt: PollAttempt) {
  if (r.action !== attempt.action || (attempt.operationId && r.operationId !== attempt.operationId)
    || (r.pollId === null ? !attempt.action.startsWith('POLL_BALLOT_') : attempt.pollId && r.pollId !== attempt.pollId)) invalid()
  return r
}
export async function submitPoll(write: PollWrite, attempt: PollAttempt) {
  const tag = write.tag
  if (tag !== undefined && !tagPattern.test(tag)) invalid()
  return requestJson(write.path, decodeEnvelope(v => bindReceipt(receipt(v), attempt)), {
    method: write.method, csrf: await fetchProof(), headers: { 'Idempotency-Key': attempt.key, ...(tag ? { 'If-Match': tag } : {}) }, ...write.payload,
  })
}
export function readPollReceipt(attempt: PollAttempt) {
  const ops = '/api/v1/me/poll-operations'
  const path = attempt.operationId ? `${ops}/${id(attempt.operationId)}` : `${ops}/by-key`
  return requestJson(path, decodeEnvelope(v => bindReceipt(receipt(v), attempt)), { headers: attempt.operationId ? {} : { 'Idempotency-Key': attempt.key } })
}
export function pollError(e: unknown) {
  if (!(e instanceof ApiFailure)) return '未能完成操作，请检查输入后重新读取。'
  if (e.kind === 'network' || e.kind === 'invalid-response') return '服务暂不可用或响应无法确认。'
  if (e.status === 412 || e.status === 428) return '检查的版本已不适用，请重新读取后再次确认。'
  if (e.status === 404) return '记录不存在或当前账号不可读取。'
  if (e.code === 'SERVER_BANNED') return '该服务器当前生效的封禁阻止了操作。'
  if (e.status === 403) return '当前账号没有权限执行操作，或内容尚未披露。'
  if (e.status === 409) return '当前状态不允许该操作，请重新读取。'
  return e.code ? `服务拒绝操作：${e.code}` : '服务拒绝操作，请重新检查会话和权限。'
}
export function futurePollDate(value: string) {
  if (!value) return null
  const time = new Date(value)
  if (!Number.isFinite(time.valueOf()) || time.valueOf() <= Date.now()) throw new Error('请选择将来的截止时间。')
  return time.toISOString()
}
