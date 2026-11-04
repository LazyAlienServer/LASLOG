import { describe, expect, it } from 'vitest'
import { decodeDeletionHistory, decodeServerDeletion, deletionActions } from '../../app/utils/server-deletion'
const serverId = 'd3254809-8807-48df-b3be-8b849d233bc1'
const none = { serverId, serverRevision: '2', serverState: 'ARCHIVED', requestId: null, state: 'NONE', revision: '0', requestedAt: null, dueAt: null, irreversibleAt: null, emailStatus: 'CHANNEL_UNAVAILABLE' }
const waiting = { ...none, requestId: serverId, state: 'WAITING', requestedAt: '2026-10-20T00:00:00Z', dueAt: '2026-11-19T00:00:00Z' }
describe('server deletion is checked governance rather than an execute permit', () => {
  it('bounds governance history and strips unrelated credentials or former content', () => {
    const row = { eventId: serverId, serverId, requestId: serverId, actorId: serverId, action: 'CANCEL', reason: '<script>plain reason</script>', occurredAt: '2026-10-20T00:00:00Z', retainUntil: '2028-10-20T00:00:00Z', token: 'private' }
    expect(decodeDeletionHistory([row])[0]).not.toHaveProperty('token'); expect(() => decodeDeletionHistory([{ ...row, action: 'EXECUTE_NOW' }])).toThrow(); expect(() => decodeDeletionHistory(Array(101).fill(row))).toThrow()
  })
  it('accepts canonical identities/lossless versions and rejects shortened waiting or mailbox success claims', () => {
    expect(deletionActions(decodeServerDeletion(none))).toEqual(['REQUEST'])
    expect(deletionActions(decodeServerDeletion(waiting))).toEqual(['CANCEL', 'HOLD'])
    expect(() => decodeServerDeletion({ ...waiting, dueAt: '2026-10-21T00:00:00Z' })).toThrow()
    expect(() => decodeServerDeletion({ ...waiting, revision: 0 })).toThrow()
    expect(() => decodeServerDeletion({ ...waiting, emailStatus: 'DELIVERED' })).toThrow()
    expect(decodeServerDeletion({ ...waiting, revision: '9007199254740993' }).revision).toBe('9007199254740993')
  })
  it('held original deadline offers only protective cancel or explicit unhold, never immediate execution', () => {
    expect(deletionActions(decodeServerDeletion({ ...waiting, state: 'HELD' }))).toEqual(['CANCEL', 'UNHOLD'])
    expect(deletionActions(decodeServerDeletion({ ...waiting, state: 'EXECUTING', irreversibleAt: '2026-11-20T00:00:00Z' }))).toEqual([])
    expect(() => decodeServerDeletion({ ...waiting, state: 'DELETED', irreversibleAt: null })).toThrow()
    const deleted = decodeServerDeletion({ ...none, state: 'DELETED', serverRevision: null, serverState: null, irreversibleAt: '2026-11-20T00:00:00Z' }); expect(deletionActions(deleted)).toEqual([]); expect(deleted.requestId).toBeNull()
  })
  it('drops former-content and permission fields and does not offer deletion of an active server', () => {
    const snapshot = decodeServerDeletion({ ...none, serverState: 'ACTIVE', name: 'private', allowed: true })
    expect(snapshot).not.toHaveProperty('name'); expect(snapshot).not.toHaveProperty('allowed'); expect(deletionActions(snapshot)).toEqual([])
    expect(() => decodeServerDeletion({ ...none, state: 'EXECUTE_NOW' })).toThrow()
  })
})
