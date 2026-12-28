import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
import { visitorLabel, visitorScopes } from './visitor-assignments'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const version = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const protocolVersion = 1
const revisionHash = /^[0-9a-f]{64}$/
const capabilityKey = /^[a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)+$/
const wireName = /^[A-Z][A-Z0-9_]*$/
export const visitorResourceTypes = ['SERVER', 'PROJECT', 'WORK', 'ANNOUNCEMENT', 'POLL']
export const scopedResourceTypes = ['SERVER', 'PROJECT', 'WORK']
const projectDaily = ['project.member.manage', 'project.profile.update', 'project.business_status.manage', 'project.announcement.manage', 'project.poll.manage']
const projectAudit = ['project.audit.read', 'project.daily_audit.read']
const projectWork = ['project.work.create', 'project.work.edit', 'project.work.publish', 'project.work.archive', 'project.work.attribution.manage', 'project.work.draft.delete']
const selfKeys = ['profile.self.read', 'profile.self.update', 'notification.self.read', 'notification.self.preferences.update', 'authorization.self.explain', 'session.self.manage', 'minecraft.identity_link.self.manage']
const adminKeys = ['platform.invitation.manage', 'platform.visitor_access.manage', 'platform.membership.manage', 'platform.access_suspension.manage', 'platform.administrator.manage', 'platform.authorization.explain', 'platform.audit.export', 'platform.gateway.manage', 'platform.announcement.manage', 'platform.poll.manage', 'minecraft.authentication_route.change']
const optionalAdminKeys = ['minecraft.authentication_route.change', 'platform.minecraft_connection.manage', 'platform.minecraft_source.investigate', 'platform.storage.read', 'platform.operations.read', 'platform.audit.read']
const serverEditKeys = ['server.profile.update', 'server.rules.manage', 'server.resources.manage', 'server.application_intake.manage', 'server.whitelist_application.review', 'server.whitelist_entitlement.grant', 'server.whitelist_entitlement.remove', 'server.whitelist_entitlement.extend', 'server.ban.manage', 'server.ban_appeal.review', 'server.announcement.manage', 'server.poll.manage']
const serverRiskKeys = ['server.create', 'server.administrator.manage', 'server.whitelist_cooldown.end', 'server.lifecycle.archive', 'server.lifecycle.restore', 'server.deletion.request', 'server.deletion.cancel', 'server.deletion.hold']
type SupportedPath = 'SELF' | 'PLATFORM_ADMIN' | 'VISITOR' | 'MEMBERSHIP_PENDING' | 'SERVER_CREATE' | 'SERVER_PLATFORM_ADMIN' | 'SERVER_ADMIN' | 'SERVER_PARTICIPANT' | 'SERVER_APPLICATION' | 'SERVER_SELF' | 'PROJECT_CREATE' | 'PROJECT_ADMIN' | 'PROJECT_READ' | 'PROJECT_WORK' | 'WORK_CREATE'
interface CatalogStamp { protocolVersion: 1, catalogRevision: string }
interface CapabilityRow { key: string, source: string, scopeType: string, visitorGrantable: boolean, delegable: boolean, path: string, implemented: boolean, ownerAvailable: boolean, requiredCapabilities: string[], remainingChecks: string[] }
export interface CapabilityDefinition extends CapabilityRow { path: SupportedPath }
export interface AuthorizationCatalog extends CatalogStamp { capabilities: CapabilityDefinition[] }
export interface AuthorizationExplanation extends CatalogStamp { capability: string, evaluatedPath: SupportedPath, decision: 'CANDIDATE' | 'DENIED' | 'UNAVAILABLE', reason: string, sources: string[], scopeType: string | null, scopeId: string | null, dependencies: { kind: string, revision: string }[], recheckAt: string, remainingChecks: string[] }
interface ExplanationQuery { capability: string, resourceType: string, resourceId: string | null, principalId: string }
const regular = ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION']
const mutation = [...regular, 'CONFIRMATION_VERSION_AUDIT']
const password = [...regular, 'OPERATION_SPECIFIC_PASSWORD', 'CONFIRMATION_VERSION_AUDIT']
const sourceInvestigation = ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_SPECIFIC_PASSWORD', 'SPECIFIC_REASON', 'EXPLICIT_CONFIRMATION', 'REQUIRED_SUCCESS_AND_DENIAL_AUDIT', 'EXACT_RETAINED_EVIDENCE']
const reasons = ['AUTHORITY_PRESENT', 'MISSING_PLATFORM_ADMINISTRATOR', 'SUBJECT_RESTRICTED', 'IMPLEMENTATION_UNAVAILABLE', 'OWNER_MISMATCH', 'RESOURCE_DOMAIN_UNAVAILABLE', 'RESOURCE_ACCESS_NOT_ESTABLISHED']
function remaining(key: string) {
  if (['server.rules.self.accept', 'server.whitelist.apply', 'server.whitelist.renew'].includes(key)) return [...regular, 'CURRENT_RULES_VERSION', 'CONFIRMATION_VERSION_AUDIT']
  if (projectDaily.includes(key) || projectWork.includes(key) || ['server.whitelist.withdraw', 'server.whitelist.surrender', 'server.ban_appeal.submit', 'project.create', 'work.create'].includes(key)) return mutation
  if (['server.whitelist_entitlement.remove', 'server.ban.manage', 'server.ban_appeal.review'].includes(key) || (adminKeys.includes(key) && key !== 'platform.authorization.explain') || serverRiskKeys.includes(key)) return password
  if (key === 'platform.minecraft_connection.manage') return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_SPECIFIC_PASSWORD', 'SPECIFIC_REASON', 'CONFIRMATION_VERSION_AUDIT', 'EXACT_CONNECTION_OWNER']
  if (key === 'server.session.end') return ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_SPECIFIC_PASSWORD', 'SPECIFIC_REASON', 'CONFIRMATION_VERSION_AUDIT', 'EXACT_NATIVE_ARRIVAL_CLAIM']
  if (['platform.minecraft_source.investigate', 'platform.security_investigation.read'].includes(key)) return sourceInvestigation
  if (key === 'platform.content.read') return ['DOMAIN_IMPLEMENTATION', 'OPERATION_VALIDATION']
  if (serverEditKeys.includes(key)) return mutation
  if (key === 'server.access.qualify') return ['CURRENT_STATE_ON_EXECUTION', 'RESOURCE_ELIGIBILITY', 'WHITELIST_CONNECTION_CHECKS']
  if (Object.hasOwn(visitorScopes, key)) return ['CURRENT_STATE_ON_EXECUTION', 'RESOURCE_ELIGIBILITY', 'OPERATION_VALIDATION']
  return regular
}
function supported(key: string): Pick<CapabilityDefinition, 'source' | 'scopeType' | 'path' | 'implemented' | 'delegable'> | undefined {
  if (selfKeys.includes(key)) return { source: 'BASELINE', scopeType: 'SELF', path: 'SELF', implemented: true, delegable: false }
  if (adminKeys.includes(key) || optionalAdminKeys.includes(key) || key === 'platform.security_investigation.read') return { source: 'SYSTEM_ROLE', scopeType: 'PLATFORM', path: 'PLATFORM_ADMIN', implemented: true, delegable: false }
  if (Object.hasOwn(visitorScopes, key)) return { source: 'VISITOR_ASSIGNMENT', scopeType: visitorScopes[key]!, path: 'VISITOR', implemented: true, delegable: false }
  if (key === 'platform.content.read') return { source: 'MEMBERSHIP', scopeType: 'PLATFORM', path: 'MEMBERSHIP_PENDING', implemented: false, delegable: false }
  if (key === 'project.create' || key === 'work.create') return { source: 'MEMBERSHIP', scopeType: 'PLATFORM', path: key === 'project.create' ? 'PROJECT_CREATE' : 'WORK_CREATE', implemented: true, delegable: false }
  if (projectDaily.includes(key) || projectAudit.includes(key) || projectWork.includes(key)) {
    const work = projectWork.includes(key)
    return { source: 'SCOPED_ASSIGNMENT', scopeType: work && key !== 'project.work.create' ? 'WORK' : 'PROJECT', path: work ? 'PROJECT_WORK' : projectAudit.includes(key) ? 'PROJECT_READ' : 'PROJECT_ADMIN', implemented: true, delegable: false }
  }
  if (key === 'server.create') return { source: 'SYSTEM_ROLE', scopeType: 'PLATFORM', path: 'SERVER_CREATE', implemented: true, delegable: false }
  if (serverRiskKeys.includes(key)) return { source: 'SYSTEM_ROLE', scopeType: 'SERVER', path: 'SERVER_PLATFORM_ADMIN', implemented: true, delegable: false }
  if (serverEditKeys.includes(key) || ['server.session.read', 'server.session.end'].includes(key)) return { source: 'SCOPED_ASSIGNMENT', scopeType: 'SERVER', path: 'SERVER_ADMIN', implemented: true, delegable: false }
  if (key === 'server.rules.self.accept') return { source: 'BASELINE', scopeType: 'SERVER', path: 'SERVER_PARTICIPANT', implemented: true, delegable: false }
  if (['server.whitelist.apply', 'server.whitelist.renew'].includes(key)) return { source: 'MEMBERSHIP', scopeType: 'SERVER', path: 'SERVER_APPLICATION', implemented: true, delegable: false }
  if (['server.relationship.self.read', 'server.whitelist.withdraw', 'server.whitelist.surrender', 'server.ban_appeal.submit'].includes(key)) return { source: 'BASELINE', scopeType: 'SERVER', path: 'SERVER_SELF', implemented: true, delegable: false }
}
function stringSet(value: unknown, pattern: RegExp): string[] {
  if (!Array.isArray(value) || value.some(item => typeof item !== 'string' || !pattern.test(item)) || new Set(value).size !== value.length) throw new Error('Invalid capability metadata')
  return [...value]
}
function stampOf(row: Record<string, unknown>): CatalogStamp {
  if (row.protocolVersion !== protocolVersion || typeof row.catalogRevision !== 'string' || !revisionHash.test(row.catalogRevision) || Object.hasOwn(row, 'catalogVersion')) throw new Error('Invalid authorization stamp')
  return { protocolVersion, catalogRevision: row.catalogRevision }
}

export function decodeAuthorizationCatalog(value: unknown): AuthorizationCatalog {
  if (!isRecord(value) || !Array.isArray(value.capabilities) || !value.capabilities.length) throw new Error('Invalid capability catalog')
  const stamp = stampOf(value)
  const rows = new Map<string, CapabilityRow>()
  const capabilities: CapabilityDefinition[] = []
  for (const row of value.capabilities) {
    if (!isRecord(row) || typeof row.key !== 'string' || !capabilityKey.test(row.key) || rows.has(row.key) || typeof row.source !== 'string' || !wireName.test(row.source) || typeof row.scopeType !== 'string' || !wireName.test(row.scopeType) || typeof row.path !== 'string' || !wireName.test(row.path)) throw new Error('Invalid or duplicate capability')
    if (typeof row.implemented !== 'boolean' || typeof row.ownerAvailable !== 'boolean' || typeof row.visitorGrantable !== 'boolean' || typeof row.delegable !== 'boolean' || (!row.implemented && row.ownerAvailable)) throw new Error('Invalid capability availability')
    const requiredCapabilities = stringSet(row.requiredCapabilities, capabilityKey)
    const remainingChecks = stringSet(row.remainingChecks, wireName)
    if (!remainingChecks.length) throw new Error('Missing execution checks')
    const parsed = { key: row.key, source: row.source, scopeType: row.scopeType, path: row.path, implemented: row.implemented, ownerAvailable: row.ownerAvailable, visitorGrantable: row.visitorGrantable, delegable: row.delegable, requiredCapabilities, remainingChecks }
    rows.set(row.key, parsed)
    const expected = supported(row.key)
    if (!expected) continue
    const checkedConditions = remaining(row.key)
    if (row.source !== expected.source || row.scopeType !== expected.scopeType || row.path !== expected.path || row.implemented !== expected.implemented || row.delegable !== expected.delegable || row.visitorGrantable !== (expected.path === 'VISITOR') || ((expected.path === 'SELF' || (expected.path === 'PLATFORM_ADMIN' && !optionalAdminKeys.includes(row.key))) && !row.ownerAvailable) || (row.key === 'poll.vote' ? requiredCapabilities.length !== 1 || requiredCapabilities[0] !== 'poll.read' : requiredCapabilities.length !== 0) || remainingChecks.length !== checkedConditions.length || checkedConditions.some(check => !remainingChecks.includes(check))) throw new Error('Unsafe capability definition')
    capabilities.push({ ...parsed, path: expected.path })
  }
  for (const row of rows.values()) if (row.requiredCapabilities.some(key => key === row.key || !rows.has(key))) throw new Error('Invalid capability dependency')
  return { ...stamp, capabilities }
}

export function decodeAuthorizationExplanation(value: unknown, catalog: AuthorizationCatalog, query: ExplanationQuery): AuthorizationExplanation {
  if (!isRecord(value) || Object.hasOwn(value, 'allowed') || (value.decision !== 'CANDIDATE' && value.decision !== 'DENIED' && value.decision !== 'UNAVAILABLE') || typeof value.reason !== 'string' || !reasons.includes(value.reason) || !instant(value.recheckAt)) throw new Error('Invalid authority explanation')
  const stamp = stampOf(value)
  const def = catalog.capabilities.find(row => row.key === query.capability)
  if (stamp.protocolVersion !== catalog.protocolVersion || stamp.catalogRevision !== catalog.catalogRevision || !def || value.capability !== def.key || value.evaluatedPath !== def.path) throw new Error('Explanation does not match checked catalog')
  const sources = stringSet(value.sources, wireName)
  const candidate = value.decision === 'CANDIDATE'
  const exactScope = def.scopeType === 'SELF' ? query.principalId : def.path !== 'VISITOR' || def.scopeType === query.resourceType ? query.resourceId : null
  const scopeId = value.scopeId
  if (candidate) {
    const source = sources[0]
    const inherited = source === 'SYSTEM_ROLE' && (['SERVER_ADMIN', 'PROJECT_ADMIN', 'PROJECT_READ', 'PROJECT_WORK'].includes(def.path) && def.key !== 'project.business_status.manage')
    const visitor = source === 'VISITOR_ASSIGNMENT' && def.path === 'SERVER_APPLICATION'
    if (!def.implemented || !def.ownerAvailable || value.reason !== 'AUTHORITY_PRESENT' || sources.length !== 1 || (source !== def.source && !inherited && !visitor) || value.scopeType !== def.scopeType) throw new Error('Invalid candidate provenance')
    if (def.scopeType === 'PLATFORM' ? scopeId !== null : typeof scopeId !== 'string' || !uuid.test(scopeId) || (exactScope !== null && scopeId.toLowerCase() !== exactScope.toLowerCase())) throw new Error('Invalid candidate scope')
  } else {
    if (sources.length || value.scopeType !== null || scopeId !== null) throw new Error('Private evidence on refusal')
    if (value.decision === 'UNAVAILABLE' ? value.reason !== (def.implemented ? 'RESOURCE_DOMAIN_UNAVAILABLE' : 'IMPLEMENTATION_UNAVAILABLE') : value.reason === 'AUTHORITY_PRESENT' || value.reason.endsWith('_UNAVAILABLE')) throw new Error('Contradictory refusal')
  }
  if (!Array.isArray(value.dependencies)) throw new Error('Invalid authority dependencies')
  const dependencies = value.dependencies.map((row) => {
    if (!isRecord(row) || typeof row.kind !== 'string' || !version(row.revision)) throw new Error('Invalid authority version')
    return { kind: row.kind, revision: row.revision }
  })
  const kinds = ['PLATFORM', 'PROFILE']
  if (candidate && (def.path === 'VISITOR' || scopedResourceTypes.includes(def.scopeType))) kinds.push('RESOURCE')
  if (candidate && (def.path === 'VISITOR' || def.scopeType === 'PROJECT')) kinds.push('SCOPE')
  if (candidate && def.key === 'poll.vote') kinds.push('SUPPORT_RESOURCE', 'SUPPORT_SCOPE')
  const actual = dependencies.map(row => row.kind)
  if (new Set(actual).size !== actual.length || (actual.length !== kinds.length || kinds.some(kind => !actual.includes(kind)))) throw new Error('Wrong authority dependencies')
  const remainingChecks = stringSet(value.remainingChecks, wireName)
  if (remainingChecks.length !== def.remainingChecks.length || def.remainingChecks.some(check => !remainingChecks.includes(check))) throw new Error('Wrong operation checks')
  return { ...stamp, capability: def.key, evaluatedPath: def.path, decision: value.decision, reason: value.reason, sources, scopeType: candidate ? def.scopeType : null, scopeId: typeof scopeId === 'string' ? scopeId : null, dependencies, recheckAt: value.recheckAt, remainingChecks }
}
const projectLabels: Record<string, string> = {
  'project.member.manage': '管理项目成员',
  'project.business_status.manage': '变更已分类项目业务状态',
  'project.announcement.manage': '管理项目公告',
  'project.poll.manage': '管理项目投票',
  'project.audit.read': '读取项目治理审计',
  'project.daily_audit.read': '读取项目日常业务审计',
  'project.work.create': '创建项目作品',
  'project.work.edit': '编辑精确项目作品',
  'project.work.publish': '发布精确项目作品',
  'project.work.archive': '归档或恢复精确项目作品',
  'project.work.attribution.manage': '管理精确作品署名',
  'project.work.draft.delete': '删除精确作品的未发布草稿',
}
export function capabilityLabel(key: string) {
  if (projectLabels[key]) return projectLabels[key]
  if (key === 'platform.gateway.manage') return '管理网关范围与服务密钥（平台管理员／近期密码）'
  if (key === 'notification.self.preferences.update') return '修改本人普通通知偏好'
  if (key === 'platform.audit.export') return '导出普通操作日志（近期密码）'
  if (key === 'platform.storage.read') return '查看文件与存储（只读）'
  if (key === 'platform.operations.read') return '查看当前运行状态（只读）'
  if (key === 'platform.audit.read') return '查看普通审计摘要（只读）'
  if (key === 'server.deletion.request') return '申请服务器永久删除（近期密码／等待30天）'
  if (key === 'server.deletion.cancel') return '取消待执行服务器删除'
  if (key === 'server.deletion.hold') return '暂缓／解除暂缓服务器删除（解除需近期密码）'
  const labels: Record<string, string> = { 'profile.self.read': '读取本人资料', 'profile.self.update': '修改本人资料', 'notification.self.read': '查看本人通知', 'authorization.self.explain': '解释本人权限', 'platform.invitation.manage': '管理平台邀请', 'platform.visitor_access.manage': '管理访客分配', 'platform.membership.manage': '管理平台成员', 'platform.access_suspension.manage': '暂停或恢复平台访问', 'platform.administrator.manage': '管理平台管理员', 'platform.authorization.explain': '解释其他主体权限', 'platform.content.read': '读取成员受众内容（待接入）', 'project.create': '创建项目' }
  const added: Record<string, string> = { 'session.self.manage': '管理本人浏览器登录', 'minecraft.identity_link.self.manage': '管理本人 Minecraft 身份', 'minecraft.authentication_route.change': '治理旧版名称认证路径', 'platform.minecraft_connection.manage': '平台查看及结束 Minecraft 连接', 'platform.minecraft_source.investigate': '调查确切网络来源', 'platform.security_investigation.read': '读取获准的受限调查证据', 'server.session.read': '查看本服相关 Minecraft 连接', 'server.session.end': '在玩家仍位于本服时结束连接', 'project.profile.update': '修改项目资料', 'work.create': '创建个人作品', 'platform.announcement.manage': '管理平台公告', 'platform.poll.manage': '管理平台投票', 'server.announcement.manage': '管理本服公告', 'server.poll.manage': '管理本服投票' }
  const servers: Record<string, string> = { 'server.create': '创建受管服务器', 'server.administrator.manage': '管理服务器管理员', 'server.profile.update': '修改服务器资料', 'server.rules.manage': '发布服务器规则', 'server.resources.manage': '管理服务器资源链接', 'server.application_intake.manage': '切换申请入口', 'server.whitelist.apply': '本人提交初始白名单申请', 'server.relationship.self.read': '读取本人的服务器关系', 'server.whitelist.withdraw': '本人撤回待处理申请' }
  const governance: Record<string, string> = { 'server.whitelist_entitlement.grant': '直接授予成员白名单权益', 'server.whitelist_entitlement.remove': '行政移除白名单权益', 'server.whitelist.surrender': '本人主动放弃白名单权益', 'server.whitelist_entitlement.extend': '直接延长有效白名单权益', 'server.whitelist_cooldown.end': '提前结束精确申请冷却来源' }
  if (key === 'server.whitelist.renew') return '本人提交白名单续期申请'
  if (key === 'server.lifecycle.archive') return '归档服务器（平台管理员／近期密码）'
  if (key === 'server.lifecycle.restore') return '恢复服务器（保持入口暂停）'
  const banLabels: Record<string, string> = { 'server.ban.manage': '管理服务器封禁（解封需近期密码）', 'server.ban_appeal.review': '审核封禁申诉（接受需近期密码）', 'server.ban_appeal.submit': '本人提交封禁申诉' }
  if (banLabels[key]) return banLabels[key]
  return key === 'server.rules.self.accept' ? '本人接受当前服务器规则' : key === 'server.whitelist_application.review' ? '审核服务器白名单申请' : added[key] ?? governance[key] ?? labels[key] ?? servers[key] ?? visitorLabel(key)
}
export function executionCheckLabel(value: string) {
  const labels: Record<string, string> = { CURRENT_STATE_ON_EXECUTION: '执行时重查当前账号、会话、权限与到期', OPERATION_VALIDATION: '所属操作的业务条件', OPERATION_SPECIFIC_PASSWORD: '敏感动作的近期密码证据', CONFIRMATION_VERSION_AUDIT: '适用的确认、目标版本和审计', RESOURCE_ELIGIBILITY: '所属资源的准入、生命周期与资格', WHITELIST_CONNECTION_CHECKS: '服务器规则、白名单、封禁及本次连接准入', DOMAIN_IMPLEMENTATION: '实际业务领域尚未接入', SPECIFIC_REASON: '填写针对本次操作的具体理由', EXPLICIT_CONFIRMATION: '明确确认本次操作', REQUIRED_SUCCESS_AND_DENIAL_AUDIT: '成功和拒绝均须留下必要审计', EXACT_RETAINED_EVIDENCE: '核对确切的保留证据', EXACT_CONNECTION_OWNER: '核对确切连接及其所有者', EXACT_NATIVE_ARRIVAL_CLAIM: '原生所有者按当前到达代次领取执行，只处理仍在本服的连接' }
  return value === 'CURRENT_RULES_VERSION' ? '明确接受实际服务器当前的精确规则版本' : labels[value] ?? '条件尚未确认'
}
export function fetchAuthorizationCatalog() { return requestJson('/api/v1/authorization/capabilities', decodeEnvelope(decodeAuthorizationCatalog)) }
export async function explainAuthorization(catalog: AuthorizationCatalog, capability: string, resourceType: string, resourceId: string | null, principalId: string | null, ownPrincipalId: string) {
  const def = catalog.capabilities.find(row => row.key === capability)
  if (!def || !uuid.test(ownPrincipalId) || (principalId !== null && !uuid.test(principalId)) || (resourceId !== null && !uuid.test(resourceId))) throw new Error('Invalid explanation reference')
  if (def.path === 'VISITOR' ? resourceId === null || !visitorResourceTypes.includes(resourceType) : resourceType !== def.scopeType || (scopedResourceTypes.includes(def.scopeType) !== (resourceId !== null))) throw new Error('Wrong explanation resource')
  return requestJson(principalId === null ? '/api/v1/me/authorization/explain' : '/api/v1/admin/authorization/explain', decodeEnvelope(value => decodeAuthorizationExplanation(value, catalog, { capability, resourceType, resourceId, principalId: principalId ?? ownPrincipalId })), { method: 'POST', body: { capability, resourceType, resourceId, ...(principalId === null ? {} : { principalId }) }, csrf: await fetchProof() })
}
