import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { decodeAdministrator } from './administrators'
import type { Administrator } from './administrators'
import { withExecution } from './game-execution'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const decimal = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export type AccessAction = 'SUSPEND' | 'RESTORE_ACCESS' | 'DEMOTE'
export interface ResponsibilityImpact { domain: string, resourceId: string, effect: string, version: string }
export interface AccessImpact { revision: string, action: AccessAction, target: Administrator, impacts: ResponsibilityImpact[], impactDigest: string, remainingUsableAdministrators: string }
export function decodeAccessImpact(value: unknown): AccessImpact {
  if (!isRecord(value) || !decimal(value.revision) || !['SUSPEND', 'RESTORE_ACCESS', 'DEMOTE'].includes(String(value.action))
    || typeof value.impactDigest !== 'string' || !/^[0-9a-f]{64}$/.test(value.impactDigest) || !decimal(value.remainingUsableAdministrators)
    || !Array.isArray(value.impacts) || value.impacts.length > 1002) throw new Error('Invalid platform access impact')
  const impacts = value.impacts.map((row) => {
    if (!isRecord(row) || typeof row.domain !== 'string' || !/^[a-z][a-z0-9_-]{0,47}$/.test(row.domain)
      || typeof row.resourceId !== 'string' || !uuid.test(row.resourceId) || typeof row.effect !== 'string' || !/^[A-Z][A-Z0-9_]{0,47}$/.test(row.effect)
      || !decimal(row.version)) throw new Error('Invalid responsibility impact')
    return { domain: row.domain, resourceId: row.resourceId, effect: row.effect, version: row.version }
  })
  return { revision: value.revision, action: value.action as AccessAction, target: decodeAdministrator(value.target), impacts, impactDigest: value.impactDigest, remainingUsableAdministrators: value.remainingUsableAdministrators }
}
export function decodeAccessResult(value: unknown) {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || !decimal(value.revision)
    || typeof value.member !== 'boolean' || typeof value.suspended !== 'boolean' || typeof value.changed !== 'boolean') throw new Error('Invalid platform access result')
  return { principalId: value.principalId, member: value.member, suspended: value.suspended, revision: value.revision, changed: value.changed }
}
export function fetchAccessImpact(id: string, action: AccessAction) {
  if (!uuid.test(id)) throw new Error('Invalid profile reference')
  return requestJson(`/api/v1/admin/platform-access/${id}/impact?action=${action}`, decodeEnvelope(decodeAccessImpact))
}
export async function changePlatformAccess(preview: AccessImpact, reason: string) {
  return requestJson(`/api/v1/admin/platform-access/${preview.target.principalId}`, decodeEnvelope(withExecution(decodeAccessResult)), {
    method: 'POST', body: { action: preview.action, reason, confirmed: true, expectedRevision: preview.revision, expectedImpactDigest: preview.impactDigest }, csrf: await fetchProof(),
  })
}
export function impactLabel(effect: string) {
  const labels: Record<string, string> = { END_MEMBERSHIP: '结束平台成员关系，保留访客资料', REVOKE_PLATFORM_ADMINISTRATOR: '撤销平台管理员分配', BLOCK_PROTECTED_ACCESS: '阻止全部受保护的平台访问，保留现有关系', RESTORE_PROTECTED_ACCESS: '解除平台访问暂停，不新建或恢复已移除的关系' }
  return labels[effect] ?? '处理所属领域的已确认责任变化'
}
