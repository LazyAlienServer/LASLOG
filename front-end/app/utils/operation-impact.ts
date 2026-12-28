import { decodeEnvelope, isRecord, requestJson } from './api'

const labels = {
  SERVER_ARCHIVE: '服务器转为归档，暂停后续进服与申请',
  CLOSE_APPLICATIONS: '关闭本服务器待审的初始与续期申请（不新增冷却）',
  SERVER_ARCHIVE_RETAINS_RECORDS: '规则、独立权益、封禁、申诉与历史保留；各自截止照常',
  SERVER_DELETE_OWNED_RECORDS_AT_EXECUTION: '系统进入不可逆执行后清理该服务器持有的内容与记录',
  SERVER_DELETE_REVOKES_LINKED_INVITES: '执行时撤销仍有效、附带本服权益或访客授权的邀请；不是撤回先前建立的独立权益',
  SERVER_DELETE_RETAINS_INDEPENDENT_RIGHTS: '其他服务器、平台身份与独立业务关系不随本服删除',
  START_30_DAY_WAIT: '建立独立的 30 天删除请求，不立即执行；暂缓保留原截止',
  PROJECT_ARCHIVE: '项目转为只读，不启动删除；当前可见性与内容准入仍按原规则',
  PROJECT_ARCHIVE_RETAINS_RELATIONSHIPS: '保留成员、负责人、独立授权与历史；已有可读内容不因归档被删除',
  PROJECT_AUDIENCE_TOTALS: '没有经过授权核实的读者或子内容总数',
  PROJECT_DELETE_OWNED_RECORDS_AT_EXECUTION: '系统进入不可逆执行后清理该项目持有的内容与记录',
  PROJECT_DELETE_RETAINS_INDEPENDENT_RECORDS: '不删除个人资料、其他项目或独立个人作品',
  DELETION_CHILD_TOTALS: '未核实未来执行时的子项范围与数量',
  BLOCK_SERVER_ADMISSION: '阻止此人后续进入此服务器；其他服务器不受影响',
  REJECT_TARGET_APPLICATION: '本服待审申请被拒绝（实际拒绝才产生 7 天申请冷却）',
  BAN_RETAINS_ENTITLEMENTS: '此封禁不撤销已有独立白名单权益；各自截止照常',
  ADMITTED_CONNECTIONS: '当前可见、已获此服准入且仍有身份确认记录的连接（不代表仍在线或已断开）',
  GAME_EXECUTION: '尚未确认游戏端执行或物理连接状态',
  REMOVE_EXACT_ENTITLEMENT: '仅结束所选权益，记录本服 7 天重新申请冷却；保留原来源与历史',
  OTHER_ENTITLEMENT_SUPPORT: '本服其他当前有效的白名单权益来源（不等于进服许可）',
  REVOKE_EXACT_VISITOR_ASSIGNMENT: '仅撤销所选访客授权，保留授权历史',
  OTHER_VISITOR_SUPPORT: '同能力、同资源仍有效的其他访客授权',
  VISITOR_RETAINS_INDEPENDENT_RIGHTS: '独立成员、角色、投票记录与其他资源的授权不随此撤销',
  LAST_SERVER_VISITOR_SOURCE: '结束本服最后的访客资格来源；依赖它的访客申请与权益不再支持，也不会由后来授权自动恢复',
  LAST_PROJECT_VISITOR_SOURCE: '结束本项目最后的此类访客内容读取来源；独立读取资格不变',
  LAST_VISITOR_SOURCE: '结束此资源最后的同能力访客来源；独立权限不变',
  VISITOR_DEPENDENT_SERVER_TOTALS: '未核实依赖申请、权益及游戏执行的总数',
  VISITOR_DEPENDENT_PROJECT_TOTALS: '未核实受影响的项目子内容数量',
} as const

type EffectCode = keyof typeof labels
export type ImpactKind = 'CHANGE' | 'PRESERVED' | 'UNKNOWN'
export interface ImpactItem { key: string, kind: ImpactKind, label: string, count: number | null }
export interface ImpactSource {
  action: 'SERVER_BAN' | 'SERVER_ENTITLEMENT_REMOVE' | 'VISITOR_REVOKE' | 'PROJECT_ARCHIVE'
    | 'PROJECT_ARCHIVE_INTERVENTION' | 'PROJECT_DELETE' | 'PROJECT_DELETE_INTERVENTION' | 'SERVER_ARCHIVE' | 'SERVER_DELETE'
  scopeId: string
  targetId: string
  versions: readonly string[]
  intent: string
}
export interface ImpactReading {
  versions: string[]
  items: ImpactItem[]
  recheckAt: number
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const revision = /^(0|[1-9][0-9]{0,18})$/
const instant = /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/
export function fetchOperationImpact(source: ImpactSource) {
  const { action, scopeId, targetId } = source
  if (!uuid.test(scopeId) || !uuid.test(targetId)) throw new Error('Invalid impact scope')
  const server = `/api/v1/servers/${scopeId}`
  const project = `/api/v1/projects/${scopeId}`
  const intervention = `/api/v1/platform/projects/${scopeId}/interventions`
  const paths: Record<ImpactSource['action'], string> = {
    SERVER_BAN: `${server}/bans/targets/${targetId}/impact`,
    SERVER_ENTITLEMENT_REMOVE: `${server}/entitlements/${targetId}/removal-impact`,
    VISITOR_REVOKE: `/api/v1/admin/visitor-assignments/${targetId}/revoke-impact`,
    PROJECT_ARCHIVE: `${project}/archive-impact`,
    PROJECT_ARCHIVE_INTERVENTION: `${intervention}/archive-impact`,
    PROJECT_DELETE: `${project}/deletion-impact`,
    PROJECT_DELETE_INTERVENTION: `${intervention}/deletion-impact`,
    SERVER_ARCHIVE: `${server}/archive-impact`,
    SERVER_DELETE: `${server}/deletion-impact`,
  }
  return requestJson(paths[action], decodeEnvelope((value): ImpactReading => {
    if (!isRecord(value) || value.action !== action || value.scopeId !== scopeId || value.targetId !== targetId
      || !Array.isArray(value.versions) || value.versions.length < source.versions.length || value.versions.length > 3
      || value.versions.some((v: unknown, index: number) => typeof v !== 'string'
        || (action === 'SERVER_DELETE' && index === 2 ? v !== '' && !uuid.test(v) : !revision.test(v)))
      || typeof value.recheckAt !== 'string' || !instant.test(value.recheckAt)
      || !Array.isArray(value.effects) || !value.effects.length || value.effects.length > 8) throw new Error('Invalid operation impact')
    const recheckAt = Date.parse(value.recheckAt)
    if (!Number.isFinite(recheckAt)) throw new Error('Invalid impact deadline')
    const items = value.effects.map((row: unknown): ImpactItem => {
      if (!isRecord(row) || typeof row.code !== 'string' || !Object.hasOwn(labels, row.code)
        || (row.kind !== 'CHANGE' && row.kind !== 'PRESERVED' && row.kind !== 'UNKNOWN')
        || (row.count != null && (typeof row.count !== 'number' || !Number.isInteger(row.count)
          || row.count < 0 || row.count > 1000 || row.kind === 'UNKNOWN'))) throw new Error('Invalid impact effect')
      return { key: row.code, kind: row.kind, label: labels[row.code as EffectCode], count: typeof row.count === 'number' ? row.count : null }
    })
    if (new Set(items.map(item => item.key)).size !== items.length) throw new Error('Duplicate impact effect')
    return { versions: value.versions as string[], items, recheckAt }
  }))
}
