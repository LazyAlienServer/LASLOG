import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const count = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const timeKey = (value: string) => value.slice(0, 19) + (value.slice(19, -1).replace('.', '').padEnd(6, '0'))
export interface WhitelistReminder { serverId: string, effectiveUntil: string, stageDays: number }
export interface Notification { id: string, eventId: string, kind: string, createdAt: string, readAt: string | null, reminder: WhitelistReminder | null }
export interface DeliveryStatus { pending: string, delivered: string, oldestPendingAt: string | null }
export function decodeNotifications(value: unknown): Notification[] {
  if (!Array.isArray(value) || value.length > 100) throw new Error('Invalid notification inbox')
  return value.map((row) => {
    if (!isRecord(row) || typeof row.id !== 'string' || !uuid.test(row.id) || typeof row.eventId !== 'string' || !uuid.test(row.eventId)
      || typeof row.kind !== 'string' || !/^[A-Z][A-Z0-9_]{1,47}$/.test(row.kind) || !instant(row.createdAt)
      || (row.readAt !== null && !instant(row.readAt))) throw new Error('Invalid notification')
    let reminder: WhitelistReminder | null = null
    if (row.reminder !== undefined && row.reminder !== null) {
      const value = row.reminder
      if (!isRecord(value) || typeof value.serverId !== 'string' || !uuid.test(value.serverId) || !instant(value.effectiveUntil)
        || typeof value.stageDays !== 'number' || ![30, 7, 1].includes(value.stageDays) || row.kind !== `WHITELIST_SUPPORT_EXPIRING_${value.stageDays}D`
        || timeKey(row.createdAt) >= timeKey(value.effectiveUntil)) throw new Error('Invalid reminder snapshot')
      reminder = { serverId: value.serverId, effectiveUntil: value.effectiveUntil, stageDays: value.stageDays }
    }
    if (row.kind.startsWith('WHITELIST_SUPPORT_EXPIRING_') && !reminder) throw new Error('Missing reminder snapshot')
    return { id: row.id, eventId: row.eventId, kind: row.kind, createdAt: row.createdAt, readAt: row.readAt, reminder }
  })
}
export function decodeDeliveryStatus(value: unknown): DeliveryStatus {
  if (!isRecord(value) || !count(value.pending) || !count(value.delivered) || (value.oldestPendingAt !== null && !instant(value.oldestPendingAt))
    || (value.pending === '0' ? value.oldestPendingAt !== null : value.oldestPendingAt === null)) throw new Error('Invalid delivery status')
  return { pending: value.pending, delivered: value.delivered, oldestPendingAt: value.oldestPendingAt }
}
export function fetchNotifications(page: number, unread: boolean, category: string) {
  const params = new URLSearchParams({ page: String(page), limit: '20' })
  if (unread) params.set('unread', 'true')
  if (category) params.set('category', category)
  return requestJson(`/api/v1/me/notifications?${params}`, decodeEnvelope((value, response) => ({
    items: decodeNotifications(value),
    hasMore: response?.headers.get('X-Has-More') === 'true',
  })))
}
export function fetchUnreadCount(signal: AbortSignal) {
  return requestJson('/api/v1/me/notifications/unread-count', decodeEnvelope((value) => {
    if (!count(value)) throw new Error('Invalid unread count')
    return value
  }), {}, (input, init) => fetch(input, { ...init, signal: AbortSignal.any([signal, init.signal!]) }))
}
export async function readAllNotifications() {
  await requestJson('/api/v1/me/notifications/read-all', () => undefined, {
    method: 'POST', body: { confirmed: true }, csrf: await fetchProof(),
  })
}
export const deliverySources = { PLATFORM: '平台治理', SERVER: '服务器', PROJECT: '项目', WORK: '作品', ANNOUNCEMENT: '公告', POLL: '投票' } as const
export const failureLabels = { INVALID_KIND: '通知类型不合法', INBOX_CONFLICT: '已有信箱记录冲突', DATA_CONSTRAINT: '写入数据不符合约束', EVENT_TIME: '事件时间晚于投递时间' } as const
export const runLabels = { OK: '已完成', RETRY_PENDING: '部分或全部等待重试', UNAVAILABLE: '本轮投递不可用' } as const

function known<T extends object>(record: T, field: unknown): field is keyof T {
  return typeof field === 'string' && Object.hasOwn(record, field)
}
function finiteBatch(n: unknown): n is number {
  return typeof n === 'number' && Number.isInteger(n) && n >= 0 && n <= 100
}
function decodeRun(value: unknown) {
  if (value === null) return null
  if (!isRecord(value) || !instant(value.finishedAt) || !known(runLabels, value.outcome)
    || !finiteBatch(value.delivered) || !finiteBatch(value.failed) || value.delivered + value.failed > 100
    || (value.failed > 0) !== (value.outcome === 'RETRY_PENDING')
    || (value.outcome === 'UNAVAILABLE' && value.delivered !== 0)) throw new Error('Invalid delivery worker result')
  return { finishedAt: value.finishedAt, outcome: value.outcome, delivered: value.delivered, failed: value.failed }
}
export function decodeDeliveryDiagnostics(value: unknown) {
  if (!isRecord(value) || !instant(value.observedAt) || !Array.isArray(value.groups) || value.groups.length > 30) throw new Error('Invalid delivery snapshot')
  const observed = timeKey(value.observedAt)
  const seen = new Set<string>()
  const groups = value.groups.map((row: unknown) => {
    if (!isRecord(row) || !known(deliverySources, row.source) || (row.failureCode !== null && !known(failureLabels, row.failureCode))
      || !instant(row.oldestAt) || !count(row.pending) || row.pending === '0' || !count(row.delayed) || !count(row.attempts)
      || BigInt(row.delayed) > BigInt(row.pending) || (row.lastFailureAt !== null && !instant(row.lastFailureAt))
      || (row.nextRetryAt !== null && (!instant(row.nextRetryAt) || timeKey(row.nextRetryAt) <= observed))
      || (row.delayed === '0') !== (row.nextRetryAt === null) || (row.failureCode === null) !== (row.lastFailureAt === null)
      || (row.failureCode === null ? row.attempts !== '0' || row.delayed !== '0' : BigInt(row.attempts) < BigInt(row.pending) + BigInt(row.delayed))) throw new Error('Invalid delivery group')
    const key = row.source + ':' + row.failureCode
    if (seen.has(key)) throw new Error('Duplicate delivery group')
    seen.add(key)
    return { source: row.source, failureCode: row.failureCode, pending: row.pending, delayed: row.delayed, attempts: row.attempts, oldestAt: row.oldestAt, lastFailureAt: row.lastFailureAt, nextRetryAt: row.nextRetryAt }
  })
  return { observedAt: value.observedAt, lastRun: decodeRun(value.lastRun), groups }
}
export function fetchDeliveryDiagnostics() {
  return requestJson('/api/v1/admin/notifications/diagnostics', decodeEnvelope(decodeDeliveryDiagnostics))
}

export function fetchNotificationStatus() { return requestJson('/api/v1/admin/notifications/status', decodeEnvelope(decodeDeliveryStatus)) }
export async function readNotification(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid notice reference')
  await requestJson(`/api/v1/me/notifications/${id}/read`, () => undefined, { method: 'POST', body: { confirmed: true }, csrf: await fetchProof() })
}
export function notificationLabel(kind: string) {
  const labels: Record<string, string> = {
    INVITATION_REDEEMED: '邀请兑换已提交，请检查相关入站关系。',
    INVITATION_BUNDLE_CONSENT_STALE: '邀请附带权益尚未激活：部分服务器规则或版本已变化。请在入站页读取本人兑换回执并明确确认变化项。',
    INVITATION_BUNDLE_APPLIED: '邀请附带权益已激活。请读取兑换回执或当前权益；此通知不是游戏访问许可。',
    HOST_ADMIN_ESTABLISHED: '主机确认的管理员建立已提交。',
    RECOVERY_ACTIVATED: '平台受限恢复已激活。',
    RECOVERY_OPERATION: '平台恢复操作已提交。',
    RECOVERY_HOST_CLOSED: '主机操作员已关闭平台恢复。',
    PLATFORM_ADMINISTRATOR_CHANGED: '平台管理员分配发生变更，请重新检查当前权限。',
    PLATFORM_MEMBERSHIP_REMOVED: '平台成员关系已结束，请检查当前入站关系与可用权限。',
    PLATFORM_ACCESS_CHANGED: '平台访问限制发生变更，请检查当前访问状态。',
    VISITOR_ASSIGNMENT_CHANGED: '独立访客授权记录发生变更，请检查作用域、有效期和当前资源准入。',
    SERVER_CONFIGURATION_CHANGED: '受管服务器配置发生变更，请明确读取最新服务器资料与规则。',
    SERVER_ARCHIVED: '服务器已归档，待审申请关闭且不新增冷却；权益与封禁保留，到期照常。',
    SERVER_RESTORED: '服务器已恢复，申请入口仍暂停；旧申请和已结束权益不会复活，请重新检查。',
    SERVER_DELETION_REQUEST: '服务器永久删除等待期已开始，请检查当前删除状态；没有立即执行。',
    SERVER_DELETION_CANCEL: '服务器待执行删除已取消；仍须明确恢复服务器，旧请求不会复活。',
    SERVER_DELETION_HOLD: '服务器删除执行已暂缓，原截止时间不变。',
    SERVER_DELETION_UNHOLD: '服务器删除暂缓已解除；原截止已过时可能立即由系统执行。',
    SERVER_DELETED: '服务器删除抑制已记录并完成本地清理；旧服务器身份不可复用。',
    SERVER_ADMINISTRATOR_CHANGED: '服务器管理员作用域发生变更，请重新检查有效期与当前权限。',
    SERVER_RULES_ACCEPTED: '本人的服务器规则接受记录已提交；这不是白名单或游戏访问许可。',
    INVITATION_ISSUED: '项目定向成员邀请已签发，请明确检查本人邀请；尚未建立成员关系或角色。',
    INVITATION_REVOKED: '项目定向邀请已撤销，请检查当前邀请状态，不自动加入。',
    INVITATION_ACCEPTED: '项目邀请接受事实已提交，请检查当前成员关系；不自动取得角色或负责人身份。',
    INVITATION_DECLINED: '项目定向邀请已拒绝，请检查当前邀请状态。',
    MEMBERSHIP_LEFT: '项目成员退出已提交，依赖分配已结束；共享内容不因此删除。',
    MEMBER_REMOVED: '项目成员关系移除已提交，请重新检查当前项目权限与依赖分配。',
    PROJECT_MEMBER_INVITATION_ISSUED: '平台明确干预签发了项目定向成员邀请，请检查本人邀请；不自动建立成员关系或角色。',
    PROJECT_MEMBER_INVITATION_REVOKED: '平台明确干预撤销了项目定向邀请，请检查当前邀请状态。',
    PROJECT_MEMBER_REMOVED: '平台明确干预结束了项目成员关系，请重新检查当前作用域与依赖分配。',
    PROJECT_ROLE_CHANGED: '项目角色或分配已变更，请明确读取当前能力、范围与有效期；通知不是操作许可。',
    OWNER_PROPOSE: '新增项目负责人提案已建立，等待全体当前负责人明确共识。',
    OWNER_APPROVE: '项目负责人同意已记录，请检查原提案终态；等待共识不等已取得所有权。',
    OWNER_REJECT: '项目负责人提案已被拒绝，请检查当前负责人集合与提案状态。',
    OWNER_CANCEL: '项目负责人提案已撤回，请检查当前提案状态。',
    OWNER_EXIT: '项目负责人身份退出已提交；不自动结束成员关系或删除共享内容。',
    OWNER_REPLACEMENT: '平台明确的零负责人替补已提交；没有自动恢复归档或解除其他限制。',
    OWNER_REMOVAL: '平台明确的负责人移除已提交，请重新检查当前负责人集合。',
    PROJECT_VISIBILITY_CHANGED: '项目可见性已变更，请按当前受众与权限重新读取。',
    PROJECT_VISITOR_ADMISSION_CHANGED: '项目访客准入已变更；读取仍需独立有效授权，截止不会因此延长。',
    PROJECT_ARCHIVED: '项目已归档为只读，保留原可见性；没有自动开始删除倒计时。',
    PROJECT_RESTORED: '项目归档恢复已提交，独立暂停与当前权限仍须重新检查。',
    PROJECT_SUSPENSION_IMPOSED: '平台项目暂停已提交；底层生命周期与可见性保留。',
    PROJECT_SUSPENSION_LIFTED: '平台项目暂停解除已提交；不新增角色或复活已结束授权。',
    PROJECT_CREATION_RESTRICTED: '新建项目限制已提交；不会移除既有项目权限。',
    PROJECT_CREATION_RESTRICTION_LIFTED: '新建项目限制解除已提交；实际创建资格仍须当前检查。',
    PROJECT_DELETION_REQUEST: '项目永久删除等待请求已提交，原等待期30天；不是已执行删除。',
    PROJECT_DELETION_CANCEL: '项目待执行删除已取消，请明确检查当前生命周期。',
    PROJECT_DELETION_HOLD: '项目删除已暂缓，原截止不重置。',
    PROJECT_DELETION_UNHOLD: '项目删除暂缓已解除，原截止已过时可能立即进入不可逆执行。',
    PROJECT_DELETED: '项目删除抑制与本地清理事实已记录；旧项目及依赖内容不能恢复使用。',
    PROJECT_ACCOUNT_DELETED: '项目账号生命周期清理已提交，负责人或分配可能结束；不转移所有权或删除他人共享内容。',
    PROJECT_MEMBERSHIP_REMOVED: '平台成员变更已结束其项目关系与分配，请检查当前项目负责人和可用权限。',
    WHITELIST_APPLICATION_SUBMITTED: '白名单申请已提交，等待后续审核；提交不代表白名单或游戏许可。',
    WHITELIST_APPLICATION_ENDED: '白名单申请已结束，请明确读取本人的最新申请状态与冷却。',
    WHITELIST_APPLICATION_REVIEWED: '白名单申请已审核，请明确读取终态、审核意见与独立权益记录。',
    WHITELIST_ENTITLEMENT_CHANGED: '独立白名单权益记录发生变更，请检查有效期和当前资格；这不是游戏侧准入回执。',
    WHITELIST_COOLDOWN_ENDED: '已检查的申请冷却来源已提前结束，请重新检查本人申请条件；这不是白名单授予。',
    SERVER_BAN_CHANGED: '服务器封禁发生变更，请检查本人封禁与独立权益；邮件渠道不可用不是邮件已发。',
    SERVER_BAN_APPEAL_CHANGED: '服务器封禁申诉状态发生变更，请明确读取结果；接受申诉只解除封禁。',
    WHITELIST_SUPPORT_EXPIRING_30D: '白名单支持汇总曾进入 30 天内阶段，请检查当前资格与续期条件。',
    WHITELIST_SUPPORT_EXPIRING_7D: '白名单支持汇总曾进入 7 天内阶段，请检查当前资格与续期条件。',
    WHITELIST_SUPPORT_EXPIRING_1D: '白名单支持汇总曾进入 1 天内阶段，请检查当前资格与续期条件。',
  }
  return labels[kind] ?? '有一项平台状态通知，请检查相关状态。'
}
