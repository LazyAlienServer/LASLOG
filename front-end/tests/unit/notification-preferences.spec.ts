import { describe, expect, it } from 'vitest'
import { decodeNotificationPreference } from '../../app/utils/notification-preferences'
import { decodeNotifications } from '../../app/utils/notifications'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const initial = { whitelistRemindersEnabled: true, revision: '0', updatedAt: null }
describe('own ordinary reminder preference and historical union hints', () => {
  it('accepts only actual booleans and strips arbitrary targeting or security-mute fields', () => {
    expect(decodeNotificationPreference({ ...initial, principalId: id, muteSecurity: true })).toEqual(initial)
    for (const value of ['true', 1, null, undefined]) expect(() => decodeNotificationPreference({ ...initial, whitelistRemindersEnabled: value })).toThrow()
  })
  it('requires coherent default and canonical lossless revision matched to strong ETag', () => {
    expect(decodeNotificationPreference(initial, new Response(null, { headers: { ETag: '"v0"' } }))).toEqual(initial)
    expect(decodeNotificationPreference({ whitelistRemindersEnabled: false, revision: '9007199254740993', updatedAt: '2026-10-20T00:00:00Z' }).revision).toBe('9007199254740993')
    for (const value of [{ ...initial, whitelistRemindersEnabled: false }, { ...initial, revision: 0 }, { ...initial, revision: '1' }, { ...initial, revision: '9223372036854775808' }]) expect(() => decodeNotificationPreference(value)).toThrow()
    expect(() => decodeNotificationPreference(initial, new Response(null, { headers: { ETag: '"v1"' } }))).toThrow()
  })
  it('keeps only safe exact stage and original deadline metadata without current authority', () => {
    const row = { id, eventId: id, kind: 'WHITELIST_SUPPORT_EXPIRING_7D', createdAt: '2026-10-20T00:00:00Z', readAt: null, reminder: { serverId: id, effectiveUntil: '2026-10-22T00:00:00Z', stageDays: 7, rules: 'secret', allowed: true } }
    expect(decodeNotifications([row])[0]?.reminder).toEqual({ serverId: id, effectiveUntil: '2026-10-22T00:00:00Z', stageDays: 7 })
    expect(() => decodeNotifications([{ ...row, reminder: null }])).toThrow()
    expect(() => decodeNotifications([{ ...row, reminder: { ...row.reminder, stageDays: '7' } }])).toThrow()
    expect(() => decodeNotifications([{ ...row, reminder: { ...row.reminder, stageDays: 30 } }])).toThrow()
  })
  it('compares historical deadline at microsecond precision and refuses expired-at-creation hints', () => {
    const row = { id, eventId: id, kind: 'WHITELIST_SUPPORT_EXPIRING_1D', createdAt: '2026-10-20T00:00:00.123455Z', readAt: null, reminder: { serverId: id, effectiveUntil: '2026-10-20T00:00:00.123456Z', stageDays: 1 } }
    expect(decodeNotifications([row])).toHaveLength(1)
    expect(() => decodeNotifications([{ ...row, createdAt: row.reminder.effectiveUntil }])).toThrow()
    expect(() => decodeNotifications([{ ...row, reminder: { ...row.reminder, serverId: 'javascript:alert(1)' } }])).toThrow()
  })
})
