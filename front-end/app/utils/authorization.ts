import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { visitorLabel, visitorScopes } from './visitor-assignments'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export const authorizationVersion = 'w09-a1'
const selfKeys = ['profile.self.read', 'profile.self.update', 'notification.self.read', 'notification.self.preferences.update', 'authorization.self.explain']
const adminKeys = ['platform.invitation.manage', 'platform.visitor_access.manage', 'platform.membership.manage', 'platform.access_suspension.manage', 'platform.administrator.manage', 'platform.authorization.explain', 'platform.audit.export', 'platform.gateway.manage']
const plannedKeys = ['platform.content.read', 'project.create']
const serverEditKeys = ['server.profile.update', 'server.rules.manage', 'server.resources.manage', 'server.application_intake.manage', 'server.whitelist_application.review', 'server.whitelist_entitlement.grant', 'server.whitelist_entitlement.remove', 'server.whitelist_entitlement.extend', 'server.ban.manage', 'server.ban_appeal.review']
const serverRiskKeys = ['server.create', 'server.administrator.manage', 'server.whitelist_cooldown.end', 'server.lifecycle.archive', 'server.lifecycle.restore', 'server.deletion.request', 'server.deletion.cancel', 'server.deletion.hold']
export const authorizationKeys = [...selfKeys, ...adminKeys, ...Object.keys(visitorScopes), ...plannedKeys, ...serverRiskKeys, ...serverEditKeys, 'server.rules.self.accept', 'server.whitelist.apply', 'server.whitelist.renew', 'server.relationship.self.read', 'server.whitelist.withdraw', 'server.whitelist.surrender', 'server.ban_appeal.submit']
export interface CapabilityDefinition { key: string, source: string, scopeType: string, visitorGrantable: boolean, delegable: boolean, path: 'SELF' | 'PLATFORM_ADMIN' | 'VISITOR' | 'MEMBERSHIP_PENDING' | 'SERVER_CREATE' | 'SERVER_PLATFORM_ADMIN' | 'SERVER_ADMIN' | 'SERVER_PARTICIPANT' | 'SERVER_APPLICATION' | 'SERVER_SELF', implemented: boolean, ownerAvailable: boolean, requiredCapabilities: string[], remainingChecks: string[] }
export interface AuthorizationCatalog { catalogVersion: string, capabilities: CapabilityDefinition[] }
export interface AuthorizationExplanation { catalogVersion: string, capability: string, evaluatedPath: CapabilityDefinition['path'], decision: 'CANDIDATE' | 'DENIED' | 'UNAVAILABLE', reason: string, sources: string[], scopeType: string | null, scopeId: string | null, dependencies: { kind: string, revision: string }[], recheckAt: string, remainingChecks: string[] }
const checks = ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'OPERATION_SPECIFIC_PASSWORD', 'CONFIRMATION_VERSION_AUDIT', 'RESOURCE_ELIGIBILITY', 'WHITELIST_CONNECTION_CHECKS', 'DOMAIN_IMPLEMENTATION', 'CURRENT_RULES_VERSION']
const reasons = ['AUTHORITY_PRESENT', 'MISSING_PLATFORM_ADMINISTRATOR', 'SUBJECT_RESTRICTED', 'IMPLEMENTATION_UNAVAILABLE', 'OWNER_MISMATCH', 'RESOURCE_DOMAIN_UNAVAILABLE', 'RESOURCE_ACCESS_NOT_ESTABLISHED']
function remaining(key: string): string[] {
  if (['server.rules.self.accept', 'server.whitelist.apply', 'server.whitelist.renew'].includes(key)) return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CURRENT_RULES_VERSION', 'CONFIRMATION_VERSION_AUDIT']
  if (['server.whitelist.withdraw', 'server.whitelist.surrender', 'server.ban_appeal.submit'].includes(key)) return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT']
  if (['server.whitelist_entitlement.remove', 'server.ban.manage', 'server.ban_appeal.review'].includes(key)) return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'OPERATION_SPECIFIC_PASSWORD', 'CONFIRMATION_VERSION_AUDIT']
  if (plannedKeys.includes(key)) return ['DOMAIN_IMPLEMENTATION', 'OPERATION_VALIDATION']
  if ((adminKeys.includes(key) && key !== 'platform.authorization.explain') || serverRiskKeys.includes(key)) return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'OPERATION_SPECIFIC_PASSWORD', 'CONFIRMATION_VERSION_AUDIT']
  if (serverEditKeys.includes(key)) return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT']
  if (key === 'server.access.qualify') return ['CURRENT_STATE_ON_EXECUTION', 'RESOURCE_ELIGIBILITY', 'WHITELIST_CONNECTION_CHECKS']
  if (Object.hasOwn(visitorScopes, key)) return ['CURRENT_STATE_ON_EXECUTION', 'RESOURCE_ELIGIBILITY', 'OPERATION_VALIDATION']
  return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION']
}
function kind(key: string) {
  if (selfKeys.includes(key)) return { source: 'BASELINE', scopeType: 'SELF', path: 'SELF' as const, implemented: true }
  if (adminKeys.includes(key)) return { source: 'SYSTEM_ROLE', scopeType: 'PLATFORM', path: 'PLATFORM_ADMIN' as const, implemented: true }
  if (Object.hasOwn(visitorScopes, key)) return { source: 'VISITOR_ASSIGNMENT', scopeType: visitorScopes[key]!, path: 'VISITOR' as const, implemented: true }
  if (plannedKeys.includes(key)) return { source: 'MEMBERSHIP', scopeType: 'PLATFORM', path: 'MEMBERSHIP_PENDING' as const, implemented: false }
  if (key === 'server.create') return { source: 'SYSTEM_ROLE', scopeType: 'PLATFORM', path: 'SERVER_CREATE' as const, implemented: true }
  if (['server.administrator.manage', 'server.whitelist_cooldown.end', 'server.lifecycle.archive', 'server.lifecycle.restore', 'server.deletion.request', 'server.deletion.cancel', 'server.deletion.hold'].includes(key)) return { source: 'SYSTEM_ROLE', scopeType: 'SERVER', path: 'SERVER_PLATFORM_ADMIN' as const, implemented: true }
  if (serverEditKeys.includes(key)) return { source: 'SCOPED_ASSIGNMENT', scopeType: 'SERVER', path: 'SERVER_ADMIN' as const, implemented: true }
  if (key === 'server.rules.self.accept') return { source: 'BASELINE', scopeType: 'SERVER', path: 'SERVER_PARTICIPANT' as const, implemented: true }
  if (['server.whitelist.apply', 'server.whitelist.renew'].includes(key)) return { source: 'MEMBERSHIP', scopeType: 'SERVER', path: 'SERVER_APPLICATION' as const, implemented: true }
  if (['server.relationship.self.read', 'server.whitelist.withdraw', 'server.whitelist.surrender', 'server.ban_appeal.submit'].includes(key)) return { source: 'BASELINE', scopeType: 'SERVER', path: 'SERVER_SELF' as const, implemented: true }
  throw new Error('Unknown capability')
}
function strings(value: unknown, allowed: string[], maximum = 8): string[] {
  if (!Array.isArray(value) || value.length > maximum || value.some(v => typeof v !== 'string' || !allowed.includes(v)) || new Set(value).size !== value.length) throw new Error('Invalid capability metadata')
  return [...value] as string[]
}
export function decodeAuthorizationCatalog(value: unknown): AuthorizationCatalog {
  if (!isRecord(value) || value.catalogVersion !== authorizationVersion || !Array.isArray(value.capabilities) || value.capabilities.length !== authorizationKeys.length) throw new Error('Invalid capability catalog')
  const capabilities = value.capabilities.map((row): CapabilityDefinition => {
    if (!isRecord(row) || typeof row.key !== 'string') throw new Error('Invalid capability')
    const expected = kind(row.key)
    if (row.source !== expected.source || row.scopeType !== expected.scopeType || row.path !== expected.path || row.implemented !== expected.implemented || row.visitorGrantable !== (expected.path === 'VISITOR') || row.delegable !== false || typeof row.ownerAvailable !== 'boolean' || (!expected.implemented && row.ownerAvailable) || (['SELF', 'PLATFORM_ADMIN'].includes(expected.path) && !row.ownerAvailable)) throw new Error('Unsafe capability declaration')
    const requiredCapabilities = strings(row.requiredCapabilities, authorizationKeys)
    if (requiredCapabilities.join(',') !== (row.key === 'poll.vote' ? 'poll.read' : '')) throw new Error('Invalid supporting capabilities')
    const remainingChecks = strings(row.remainingChecks, checks)
    if (remainingChecks.join(',') !== remaining(row.key).join(',')) throw new Error('Missing execution checks')
    return { key: row.key, ...expected, visitorGrantable: expected.path === 'VISITOR', delegable: false, ownerAvailable: row.ownerAvailable, requiredCapabilities, remainingChecks }
  })
  if (new Set(capabilities.map(row => row.key)).size !== authorizationKeys.length) throw new Error('Duplicate capabilities')
  return { catalogVersion: authorizationVersion, capabilities }
}
export function decodeAuthorizationExplanation(value: unknown): AuthorizationExplanation {
  if (!isRecord(value) || value.catalogVersion !== authorizationVersion || typeof value.capability !== 'string' || Object.hasOwn(value, 'allowed') || !['CANDIDATE', 'DENIED', 'UNAVAILABLE'].includes(String(value.decision)) || typeof value.reason !== 'string' || !reasons.includes(value.reason) || !instant(value.recheckAt)) throw new Error('Invalid authority explanation')
  const expected = kind(value.capability)
  if (value.evaluatedPath !== expected.path || !Array.isArray(value.dependencies) || value.dependencies.length < 2 || value.dependencies.length > 6) throw new Error('Invalid authority path')
  const sources = strings(value.sources, expected.path === 'SERVER_ADMIN' ? [expected.source, 'SYSTEM_ROLE'] : expected.path === 'SERVER_APPLICATION' ? [expected.source, 'VISITOR_ASSIGNMENT'] : [expected.source], 1)
  const candidate = value.decision === 'CANDIDATE'
  if (!candidate && value.reason === 'AUTHORITY_PRESENT') throw new Error('Contradictory authority explanation')
  if ((value.decision === 'UNAVAILABLE') !== ['IMPLEMENTATION_UNAVAILABLE', 'RESOURCE_DOMAIN_UNAVAILABLE'].includes(value.reason)) throw new Error('Contradictory availability')
  if (candidate ? !expected.implemented || value.reason !== 'AUTHORITY_PRESENT' || sources.length !== 1 || value.scopeType !== expected.scopeType || (expected.scopeType === 'PLATFORM' ? value.scopeId !== null : typeof value.scopeId !== 'string' || !uuid.test(value.scopeId)) : sources.length !== 0 || value.scopeType !== null || value.scopeId !== null) throw new Error('Invalid candidate scope or source')
  const dependencies = value.dependencies.map((row) => {
    if (!isRecord(row) || typeof row.kind !== 'string' || !['PLATFORM', 'PROFILE', 'RESOURCE', 'SCOPE', 'SUPPORT_RESOURCE', 'SUPPORT_SCOPE'].includes(row.kind) || !version(row.revision)) throw new Error('Invalid authority version')
    if (!candidate && !['PLATFORM', 'PROFILE'].includes(row.kind)) throw new Error('Private resource version on refusal')
    return { kind: row.kind, revision: row.revision }
  })
  if (new Set(dependencies.map(row => row.kind)).size !== dependencies.length || !dependencies.some(row => row.kind === 'PLATFORM') || !dependencies.some(row => row.kind === 'PROFILE') || (candidate && expected.path === 'VISITOR' && !['RESOURCE', 'SCOPE'].every(key => dependencies.some(row => row.kind === key)))) throw new Error('Missing authority dependencies')
  if (candidate && value.capability === 'poll.vote' && !['SUPPORT_RESOURCE', 'SUPPORT_SCOPE'].every(key => dependencies.some(row => row.kind === key))) throw new Error('Missing independent read dependency')
  if (candidate && ['SERVER_ADMIN', 'SERVER_PLATFORM_ADMIN', 'SERVER_PARTICIPANT', 'SERVER_APPLICATION', 'SERVER_SELF'].includes(expected.path) && !dependencies.some(row => row.kind === 'RESOURCE')) throw new Error('Missing server revision')
  const remainingChecks = strings(value.remainingChecks, checks)
  if (remainingChecks.join(',') !== remaining(value.capability).join(',')) throw new Error('Invalid execution requirements')
  return { catalogVersion: authorizationVersion, capability: value.capability, evaluatedPath: expected.path, decision: value.decision as AuthorizationExplanation['decision'], reason: value.reason, sources, scopeType: candidate ? expected.scopeType : null, scopeId: candidate ? value.scopeId as string | null : null, dependencies, recheckAt: value.recheckAt, remainingChecks }
}
export function capabilityLabel(key: string) {
  if (key === 'platform.gateway.manage') return '管理网关范围与服务密钥（平台管理员／近期密码）'
  if (key === 'notification.self.preferences.update') return '修改本人普通通知偏好'
  if (key === 'platform.audit.export') return '导出普通操作日志（近期密码）'
  if (key === 'server.deletion.request') return '申请服务器永久删除（近期密码／等待30天）'
  if (key === 'server.deletion.cancel') return '取消待执行服务器删除'
  if (key === 'server.deletion.hold') return '暂缓／解除暂缓服务器删除（解除需近期密码）'
  const labels: Record<string, string> = { 'profile.self.read': '读取本人资料', 'profile.self.update': '修改本人资料', 'notification.self.read': '查看本人通知', 'authorization.self.explain': '解释本人权限', 'platform.invitation.manage': '管理平台邀请', 'platform.visitor_access.manage': '管理访客分配', 'platform.membership.manage': '管理平台成员', 'platform.access_suspension.manage': '暂停或恢复平台访问', 'platform.administrator.manage': '管理平台管理员', 'platform.authorization.explain': '解释其他主体权限', 'platform.content.read': '读取成员受众内容（待接入）', 'project.create': '创建项目（待接入）' }
  const servers: Record<string, string> = { 'server.create': '创建受管服务器', 'server.administrator.manage': '管理服务器管理员', 'server.profile.update': '修改服务器资料', 'server.rules.manage': '发布服务器规则', 'server.resources.manage': '管理服务器资源链接', 'server.application_intake.manage': '切换申请入口', 'server.whitelist.apply': '本人提交初始白名单申请', 'server.relationship.self.read': '读取本人的服务器关系', 'server.whitelist.withdraw': '本人撤回待处理申请' }
  const governance: Record<string, string> = { 'server.whitelist_entitlement.grant': '直接授予成员白名单权益', 'server.whitelist_entitlement.remove': '行政移除白名单权益', 'server.whitelist.surrender': '本人主动放弃白名单权益', 'server.whitelist_entitlement.extend': '直接延长有效白名单权益', 'server.whitelist_cooldown.end': '提前结束精确申请冷却来源' }
  if (key === 'server.whitelist.renew') return '本人提交白名单续期申请'
  if (key === 'server.lifecycle.archive') return '归档服务器（平台管理员／近期密码）'
  if (key === 'server.lifecycle.restore') return '恢复服务器（保持入口暂停）'
  const banLabels: Record<string, string> = { 'server.ban.manage': '管理服务器封禁（解封需近期密码）', 'server.ban_appeal.review': '审核封禁申诉（接受需近期密码）', 'server.ban_appeal.submit': '本人提交封禁申诉' }
  if (banLabels[key]) return banLabels[key]
  return key === 'server.rules.self.accept' ? '本人接受当前服务器规则' : key === 'server.whitelist_application.review' ? '审核服务器白名单申请' : governance[key] ?? labels[key] ?? servers[key] ?? visitorLabel(key)
}
export function executionCheckLabel(value: string) {
  const labels: Record<string, string> = { CURRENT_STATE_ON_EXECUTION: '执行时重查当前账号、会话、权限与到期', OPERATION_VALIDATION: '所属操作的业务条件', OPERATION_SPECIFIC_PASSWORD: '敏感动作的近期密码证据', CONFIRMATION_VERSION_AUDIT: '适用的确认、目标版本和审计', RESOURCE_ELIGIBILITY: '所属资源的准入、生命周期与资格', WHITELIST_CONNECTION_CHECKS: '服务器规则、白名单、封禁及本次连接准入', DOMAIN_IMPLEMENTATION: '实际业务领域尚未接入' }
  return value === 'CURRENT_RULES_VERSION' ? '明确接受实际服务器当前的精确规则版本' : labels[value] ?? '条件尚未确认'
}
export function fetchAuthorizationCatalog() { return requestJson('/api/v1/authorization/capabilities', decodeEnvelope(decodeAuthorizationCatalog)) }
export async function explainAuthorization(capability: string, resourceType: string, resourceId: string | null, principalId: string | null) {
  kind(capability)
  if (!['SELF', 'PLATFORM', ...new Set(Object.values(visitorScopes))].includes(resourceType) || (resourceId !== null && !uuid.test(resourceId)) || (principalId !== null && !uuid.test(principalId))) throw new Error('Invalid explanation reference')
  return requestJson(principalId === null ? '/api/v1/me/authorization/explain' : '/api/v1/admin/authorization/explain', decodeEnvelope(decodeAuthorizationExplanation), { method: 'POST', body: { capability, resourceType, resourceId, ...(principalId === null ? {} : { principalId }) }, csrf: await fetchProof() })
}
