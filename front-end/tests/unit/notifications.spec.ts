import { describe, expect, it } from 'vitest'
import { decodeDeliveryStatus, decodeNotifications, notificationLabel } from '../../app/utils/notifications'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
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
  it('unknown safe event kinds render generic text rather than an arbitrary body', () => {
    expect(notificationLabel('FUTURE_EVENT')).toBe('有一项平台状态通知，请检查相关状态。')
    expect(notificationLabel('PLATFORM_ADMINISTRATOR_CHANGED')).toContain('重新检查当前权限')
  })
})
