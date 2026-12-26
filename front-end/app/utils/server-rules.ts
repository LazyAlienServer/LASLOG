import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { profileEtag } from './profile'
import { decodeServerDetail, normalizeServerText } from './servers'
import type { ServerDetail } from './servers'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface AvailableServers { qualificationOwnerAvailable: boolean, items: { serverId: string, name: string, revision: string }[] }
export interface RuleAcceptance { serverId: string, rulesId: string | null, rulesVersion: string, acceptedAt: string | null }
export interface CheckedServerRules { preview: ServerDetail, acceptance: RuleAcceptance }
export function decodeAvailableServers(value: unknown): AvailableServers {
  if (!isRecord(value) || typeof value.qualificationOwnerAvailable !== 'boolean' || !Array.isArray(value.items) || value.items.length > 100) throw new Error('Invalid participant list')
  const items = value.items.map((row) => {
    if (!isRecord(row) || typeof row.serverId !== 'string' || !uuid.test(row.serverId) || typeof row.name !== 'string' || normalizeServerText(row.name, 64, true, false) !== row.name || !revision(row.revision)) throw new Error('Invalid participant server')
    return { serverId: row.serverId, name: row.name, revision: row.revision }
  })
  if (new Set(items.map(row => row.serverId)).size !== items.length) throw new Error('Duplicate participant server')
  return { qualificationOwnerAvailable: value.qualificationOwnerAvailable, items }
}
const accessStates = ['BANNED', 'EXPIRING', 'RENEWING', 'PENDING', 'ACTIVE', 'COOLDOWN', 'OPEN', 'PAUSED'] as const
type AccessState = typeof accessStates[number]
const accessState = (value: unknown): value is AccessState => accessStates.some(state => state === value)
const optionalTime = (value: unknown): value is string | null => value === null || instant(value)

export function decodeServerAccess(value: unknown) {
  const directory = decodeAvailableServers(value)
  if (!isRecord(value) || !Array.isArray(value.items) || !instant(value.observedAt)) throw new Error('Invalid server access time')
  const rows: unknown[] = value.items
  const items = directory.items.map((server, index) => {
    const row = rows[index]
    if (!isRecord(row) || !accessState(row.status) || (row.intake !== 'OPEN' && row.intake !== 'PAUSED')
      || typeof row.rulesPublished !== 'boolean' || typeof row.rulesAccepted !== 'boolean' || (row.rulesAccepted && !row.rulesPublished)
      || typeof row.sourceCount !== 'number' || !Number.isInteger(row.sourceCount) || row.sourceCount < 0 || row.sourceCount > 100
      || !optionalTime(row.supportedUntil) || !optionalTime(row.cooldownUntil) || !optionalTime(row.banUntil)
      || !(row.pendingApplicationId === null || (typeof row.pendingApplicationId === 'string' && uuid.test(row.pendingApplicationId)))
      || typeof row.renewal !== 'boolean' || (row.renewal && row.pendingApplicationId === null)
      || (!row.sourceCount && row.supportedUntil !== null)
      || (row.status === 'ACTIVE' && !row.sourceCount) || (row.status === 'EXPIRING' && !row.supportedUntil)
      || (row.status === 'COOLDOWN' && !row.cooldownUntil) || (row.status === 'RENEWING' && !row.renewal)
      || (row.status === 'PENDING' && !row.pendingApplicationId)) throw new Error('Invalid server access facts')
    const deadline = row.status === 'BANNED' ? row.banUntil : row.status === 'COOLDOWN' ? row.cooldownUntil : row.supportedUntil
    return { ...server, status: row.status, deadline, sourceCount: row.sourceCount, rulesPublished: row.rulesPublished,
      rulesAccepted: row.rulesAccepted, intake: row.intake, supportedUntil: row.supportedUntil }
  })
  return { qualificationOwnerAvailable: directory.qualificationOwnerAvailable, observedAt: value.observedAt, items }
}

export function fetchServerAccess() {
  return requestJson('/api/v1/me/server-access', decodeEnvelope(decodeServerAccess))
}

export function serverAccessLabel(status: string | null, deadline: string | null, observed: number) {
  const remaining = deadline ? Date.parse(deadline) - observed : null
  if (remaining !== null && remaining <= 0) return { text: '请刷新状态', tone: 'muted' }
  switch (status) {
    case 'ACTIVE': return { text: '正常', tone: 'positive' }
    case 'EXPIRING': {
      if (remaining === null || !Number.isFinite(remaining)) break
      const days = Math.ceil(remaining / 86400000)
      return days === 1 ? { text: '即将到期', tone: 'danger' } : { text: '剩余 ' + days + ' 天', tone: days <= 7 ? 'warning' : 'info' }
    }
    case 'RENEWING': return { text: '续期中', tone: 'pending' }
    case 'PENDING': return { text: '审核中', tone: 'pending' }
    case 'BANNED': return { text: '封禁中', tone: 'danger' }
    case 'COOLDOWN': return { text: '冷却中', tone: 'warning' }
    case 'OPEN': return { text: '申请白名单', tone: 'info' }
    case 'PAUSED': return { text: '暂停申请', tone: 'muted' }
  }
  return { text: '查看规则与申请', tone: 'muted' }
}

export function decodeRuleAcceptance(value: unknown): RuleAcceptance {
  if (!isRecord(value) || typeof value.serverId !== 'string' || !uuid.test(value.serverId) || !revision(value.rulesVersion) || !(value.rulesId === null || (typeof value.rulesId === 'string' && uuid.test(value.rulesId))) || ((value.rulesVersion === '0') !== (value.rulesId === null)) || (value.acceptedAt !== null && !instant(value.acceptedAt)) || (value.rulesId === null && value.acceptedAt !== null)) throw new Error('Invalid rule acknowledgement')
  return { serverId: value.serverId, rulesId: value.rulesId as string | null, rulesVersion: value.rulesVersion, acceptedAt: value.acceptedAt as string | null }
}
function path(id: string) { if (!uuid.test(id)) throw new Error('Invalid server reference'); return `/api/v1/servers/${id}` }
export function fetchAvailableServers(signal?: AbortSignal) { return requestJson('/api/v1/servers/available', decodeEnvelope(decodeAvailableServers), { signal }) }
export async function inspectServerRules(id: string): Promise<CheckedServerRules> {
  const base = path(id)
  const preview = await requestJson(`${base}/preview`, decodeServerDetail)
  const acceptance = await requestJson(`${base}/rule-acceptance`, decodeEnvelope(decodeRuleAcceptance))
  if (preview.serverId !== id || preview.state !== 'ACTIVE' || acceptance.serverId !== id || preview.rulesVersion !== acceptance.rulesVersion) throw new Error('Server rules changed during inspection')
  return { preview, acceptance }
}
export async function acceptServerRules(checked: CheckedServerRules) {
  const { preview, acceptance } = checked
  if (preview.serverId !== acceptance.serverId || preview.rulesVersion !== acceptance.rulesVersion || acceptance.rulesId === null || preview.rules === null || preview.state !== 'ACTIVE') throw new Error('Unconfirmed current rules')
  return requestJson(`${path(preview.serverId)}/rule-acceptance`, decodeEnvelope((value) => {
    const result = decodeRuleAcceptance(value)
    if (result.serverId !== preview.serverId || result.rulesId !== acceptance.rulesId || result.rulesVersion !== preview.rulesVersion || result.acceptedAt === null) throw new Error('Wrong acknowledged rules')
    return result
  }), { method: 'POST', body: { rulesId: acceptance.rulesId, rulesVersion: acceptance.rulesVersion, confirmed: true }, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(preview.revision) } })
}
