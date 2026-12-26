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
export async function changePlatformAccess(preview: AccessImpact, reason: string, signal: AbortSignal) {
  const csrf = await fetchProof()
  signal.throwIfAborted()
  return requestJson(`/api/v1/admin/platform-access/${preview.target.principalId}`, decodeEnvelope(withExecution(value => {
    const result = decodeAccessResult(value)
    if (result.principalId !== preview.target.principalId) throw new Error('Wrong access target')
    return result
  })), {
    method: 'POST', body: { action: preview.action, reason, confirmed: true, expectedRevision: preview.revision, expectedImpactDigest: preview.impactDigest }, csrf,
  })
}
export function impactLabel(effect: string) {
  const labels: Record<string, string> = {
    END_MEMBERSHIP: '结束平台成员关系，保留访客资料',
    REVOKE_PLATFORM_ADMINISTRATOR: '撤销平台管理员分配',
    BLOCK_PROTECTED_ACCESS: '阻止全部受保护的平台访问，保留现有关系',
    RESTORE_PROTECTED_ACCESS: '解除平台访问暂停，不新建或恢复已移除的关系',
    END_SERVER_ADMINISTRATION: '结束该服务器管理员任命',
    CLOSE_MEMBER_APPLICATION: '关闭该成员来源的白名单申请',
    END_MEMBER_ENTITLEMENT: '结束该成员来源的白名单权益',
    END_PROJECT_RELATIONSHIPS: '结束此人在该项目的现有关系',
    END_PROJECT_MEMBERSHIP: '结束该项目成员关系',
    END_PROJECT_ADMINISTRATION: '结束该项目管理员任命',
    END_PROJECT_ROLE: '结束该项目角色分配',
    END_PROJECT_OWNERSHIP: '解除该项目负责关系',
    ARCHIVE_OWNERLESS_PROJECT: '归档失去最后一位负责人的项目',
  }
  return labels[effect] ?? '处理所属领域的已确认责任变化'
}
