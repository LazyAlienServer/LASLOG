import { describe, expect, it } from 'vitest'
import { decodeDeliveryDiagnostics, decodeDeliveryStatus, decodeNotifications, notificationLabel, notificationLocation } from '../../app/utils/notifications'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const time = '2026-12-23T03:00:00Z'
const pending = { source: 'WORK', failureCode: 'DATA_CONSTRAINT', attempts: '3', delayed: '1', pending: '2', oldestAt: time, lastFailureAt: time, nextRetryAt: '2026-12-23T03:00:30Z' }
const snapshot = { observedAt: time, groups: [pending], lastRun: null }

describe('notification delivery diagnostics', () => {
  it('keeps decimal counts exact and removes unrelated server fields', () => {
    const group = { ...pending, attempts: '9007199254740993' }
    const result = decodeDeliveryDiagnostics({ ...snapshot, groups: [{ ...group, recipient: id, reason: 'private' }], details: 'private' })
    expect(result).toEqual({ ...snapshot, groups: [group] })
  })
  it('rejects unknown classifications, impossible delays, stale retry times and duplicated totals', () => {
    for (const changes of [{ failureCode: 'SQL: private' }, { source: 'constructor' }, { attempts: '2' }, { delayed: '3' }, { nextRetryAt: time }, { nextRetryAt: null }]) {
      expect(() => decodeDeliveryDiagnostics({ ...snapshot, groups: [{ ...pending, ...changes }] })).toThrow()
    }
    expect(() => decodeDeliveryDiagnostics({ ...snapshot, groups: [pending, pending] })).toThrow()
    expect(() => decodeDeliveryDiagnostics({ ...snapshot, lastRun: { outcome: 'OK', finishedAt: time, delivered: 0, failed: 1 } })).toThrow()
  })
})

describe('notifications are safe own-inbox snapshots', () => {
  it('drops unexpected protected fields and never invents read state', () => {
    const notice = { id, eventId: id, kind: 'PLATFORM_ADMINISTRATOR_CHANGED', createdAt: '2026-10-12T00:00:00Z', readAt: null, reason: 'private', subject: id }
    expect(decodeNotifications([notice])[0]).not.toHaveProperty('reason')
    expect(() => decodeNotifications([{ ...notice, readAt: 'invalid' }])).toThrow()
    expect(() => decodeNotifications([{ ...notice, kind: '<script>' }])).toThrow()
  })
  it('validates decimal backlog counts and required oldest-pending state', () => {
    expect(decodeDeliveryStatus({ pending: '9007199254740993', delivered: '1', oldestPendingAt: '2026-10-12T00:00:00Z' }).pending).toBe('9007199254740993')
    expect(() => decodeDeliveryStatus({ pending: 1, delivered: '1', oldestPendingAt: null })).toThrow()
    expect(() => decodeDeliveryStatus({ pending: '1', delivered: '1', oldestPendingAt: null })).toThrow()
    expect(() => decodeDeliveryStatus({ pending: '0', delivered: '1', oldestPendingAt: '2026-10-12T00:00:00Z' })).toThrow()
  })
  it.each([
    ['PROJECT_TASK_DEADLINE_CHANGED', '截止时间已变更'],
    ['PROJECT_TASK_BLOCKED', '已标记受阻'],
    ['PROJECT_COMPLETED', '项目已标记完成'],
    ['PROJECT_PROGRESS_STAGE_MARKED', '阶段或里程碑已标记完成'],
    ['PROJECT_POST_PINNED', '动态已置顶'],
    ['PROJECT_WORK_FIRST_PUBLISHED', '作品首次发布'],
    ['WORK_MENTIONED', '作品提到了你'],
    ['ANNOUNCEMENT_MENTIONED', '公告提到了你'],
    ['POLL_MENTIONED', '投票提到了你'],
  ])('describes the inbox event %s without protected labels', (kind, text) => {
    expect(notificationLabel(kind)).toContain(text)
  })
  it('uses only current typed context for a task link', () => {
    const project = '99f7e869-cec9-4ded-b0f9-cf12561fdb29'
    const notice = { id, eventId: id, kind: 'PROJECT_TASK_BLOCKED', createdAt: time, readAt: null }
    const destination = { kind: 'PROJECT_TASK', id, parentId: project }
    const [available, revoked] = decodeNotifications([
      { ...notice, context: { state: 'AVAILABLE', destination } },
      { ...notice, context: { state: 'NOT_ACCESSIBLE', destination: null } },
    ])
    expect(notificationLocation(available!.context!.destination!)).toEqual({
      path: `/projects/${project}`, query: { tab: 'tasks', task: id },
    })
    expect(revoked!.context?.destination).toBeNull()
    expect(() => decodeNotifications([
      { ...notice, context: { state: 'AVAILABLE', destination: { ...destination, parentId: null } } },
    ])).toThrow()
  })
  it('unknown safe event kinds render generic text rather than an arbitrary body', () => {
    expect(notificationLabel('FUTURE_EVENT')).toBe('有一项平台状态通知，请检查相关状态。')
    expect(notificationLabel('PLATFORM_ADMINISTRATOR_CHANGED')).toContain('重新检查当前权限')
  })
})
