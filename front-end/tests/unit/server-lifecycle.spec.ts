import { afterEach, describe, expect, it, vi } from 'vitest'
import { changeServerLifecycle, decodeLifecycleHistory, decodeLifecycleResult, lifecycleReason } from '../../app/utils/server-lifecycle'
import { decodeApplicationDetail } from '../../app/utils/whitelist-applications'
import { serverFixture, serverId, principalId } from '../fixtures/servers'
import { applicationFixture } from '../fixtures/whitelist-applications'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
const result = { serverId, state: 'ARCHIVED', intake: 'PAUSED', revision: '1', changed: true, closedApplications: 2, emailStatus: 'CHANNEL_UNAVAILABLE' }
const history = { eventId: principalId, action: 'ARCHIVE', actorPrincipalId: principalId, reason: 'reason', revision: '1', closedApplications: 2, emailStatus: 'CHANNEL_UNAVAILABLE', occurredAt: '2026-10-20T00:00:00Z' }
afterEach(() => vi.unstubAllGlobals())
describe('server lifecycle contracts', () => {
  it('validates honest paused lifecycle outcomes without copying game acknowledgement claims', () => {
    expect(decodeLifecycleResult({ ...result, gameAck: true })).not.toHaveProperty('gameAck')
    for (const invalid of [{ ...result, intake: 'OPEN' }, { ...result, changed: false }, { ...result, state: 'ACTIVE' }, { ...result, closedApplications: 1001 }, { ...result, emailStatus: 'SENT' }]) expect(() => decodeLifecycleResult(invalid)).toThrow()
    expect(decodeLifecycleResult({ ...result, state: 'ACTIVE', intake: 'OPEN', changed: false, closedApplications: 0 }).changed).toBe(false)
  })
  it('requires immutable unique newest-first bounded evidence with canonical reasons', () => {
    expect(decodeLifecycleHistory([history])[0]!.reason).toBe('reason')
    for (const invalid of [[history, history], [{ ...history, action: 'RESTORE' }], [{ ...history, reason: ' reason ' }], [{ ...history, revision: 1 }], [{ ...history, occurredAt: 'now' }]]) expect(() => decodeLifecycleHistory(invalid)).toThrow()
  })
  it('sends explicit archive against checked server version with only reason and confirmation', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: result })); vi.stubGlobal('fetch', fetcher)
    await changeServerLifecycle(serverFixture(), 'ARCHIVE', '  reason  ')
    const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/archive`); expect(JSON.parse(init.body)).toEqual({ reason: 'reason', confirmed: true }); expect(init.headers.get('If-Match')).toBe('"v0"'); expect(init.headers.get('X-CSRF-TOKEN')).toBe(proof.token)
  })
  it('refuses stale or swapped response and does not retry password failure', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { ...result, revision: '2' } })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } }, { status: 403 })); vi.stubGlobal('fetch', fetcher)
    await expect(changeServerLifecycle(serverFixture(), 'ARCHIVE', 'reason')).rejects.toMatchObject({ kind: 'invalid-response' }); await expect(changeServerLifecycle(serverFixture(), 'ARCHIVE', 'reason')).rejects.toMatchObject({ code: 'RECENT_AUTHENTICATION_REQUIRED' }); expect(fetcher).toHaveBeenCalledTimes(4)
  })
  it('archive closes member or visitor initial history without a rejection or renewal requirement', () => {
    for (const source of ['MEMBER_SELF', 'VISITOR_SELF']) { const row = decodeApplicationDetail({ ...applicationFixture('CLOSED'), source, endReason: 'SERVER_ARCHIVED' }); expect(row.review).toBeNull(); expect(row.renewal).toBeNull() }
    for (const reason of ['', 'x'.repeat(513), 'bad\ntext']) expect(() => lifecycleReason(reason)).toThrow()
  })
})
