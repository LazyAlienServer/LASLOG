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
export function fetchNotifications() { return requestJson('/api/v1/me/notifications', decodeEnvelope(decodeNotifications)) }
export function fetchNotificationStatus() { return requestJson('/api/v1/admin/notifications/status', decodeEnvelope(decodeDeliveryStatus)) }
export async function readNotification(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid notice reference')
  await requestJson(`/api/v1/me/notifications/${id}/read`, () => undefined, { method: 'POST', body: { confirmed: true }, csrf: await fetchProof() })
}
export function notificationLabel(kind: string) {
  const labels: Record<string, string> = {
    INVITATION_REDEEMED: '邀请兑换已提交，请检查相关入站关系。',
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
