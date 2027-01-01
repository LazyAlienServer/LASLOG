import { afterEach, describe, expect, it, vi } from 'vitest'
import { createBan, decodeBan, decodeAppeal, fetchBanTarget, fetchOwnAppeals, liftBan, submitAppeal, reviewAppeal, withdrawAppeal } from '../../app/utils/bans'
import { decodeApplicationDetail } from '../../app/utils/whitelist-applications'
import { banFixture, appealFixture, banTargetFixture, ownAppealsFixture, banId, appealId } from '../fixtures/bans'
import { reviewedFixture } from '../fixtures/whitelist-review'
import { principalId, serverFixtureTime, serverId } from '../fixtures/servers'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})
describe('server ban and own appeal contract', () => {
  it('validates independent ban source, stable ETag and terminal actor/channel evidence without authority metadata', () => {
    expect(decodeBan({ ...banFixture(), allowed: true })).not.toHaveProperty('allowed'); expect(decodeBan(banFixture('EXPIRED')).endingActorId).toBeNull(); expect(() => decodeBan({ ...banFixture(), creatorId: principalId })).toThrow(); expect(() => decodeBan({ ...banFixture('LIFTED'), endingActorId: principalId })).toThrow(); expect(() => decodeBan({ ...banFixture(), emailStatus: 'DELIVERED' })).toThrow(); expect(() => decodeBan(banFixture(), new Response('', { headers: { ETag: '"v9"' } }))).toThrow()
  })
  it('requires immutable appeal lifecycle, nonself reviewer, canonical text and exact revision', () => {
    expect(decodeAppeal(appealFixture('MOOT')).reviewerId).toBeNull(); expect(() => decodeAppeal({ ...appealFixture('ACCEPTED'), reviewerId: principalId })).toThrow(); expect(() => decodeAppeal({ ...appealFixture('REJECTED'), note: null })).toThrow(); expect(() => decodeAppeal({ ...appealFixture(), statement: '😀'.repeat(2001) })).toThrow(); expect(() => decodeAppeal({ ...appealFixture(), revision: 0 })).toThrow()
  })
  it('ban creation binds inspected target/server If-Match/key/reason/default indefinite without password claims', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { id: banId, repeated: false } })); vi.stubGlobal('fetch', fetcher); await createBan(banTargetFixture(), ' reason ', '', 'ban-unit-key'); const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/bans`); expect(init.headers.get('If-Match')).toBe('"v3"'); expect(init.headers.get('Idempotency-Key')).toBe('ban-unit-key'); expect(JSON.parse(init.body)).toEqual({ principalId, reason: 'reason', expiresAt: null, confirmed: true })
  })
  it('self-target, invalid reasons and offset expiry are refused before command requests', async () => {
    vi.setSystemTime(serverFixtureTime)
    const fetcher = vi.fn(); vi.stubGlobal('fetch', fetcher); await expect(createBan({ ...banTargetFixture(), selfTarget: true }, 'reason', '', 'ban-unit-key')).rejects.toThrow(); await expect(createBan(banTargetFixture(), 'bad\nreason', '', 'ban-unit-key')).rejects.toThrow(); await expect(createBan(banTargetFixture(), 'reason', '2027-01-01T00:00:00+08:00', 'ban-unit-key')).rejects.toThrow(); expect(fetcher).not.toHaveBeenCalled()
  })
  it('lift and accept bind independent checked versions and never send a caller password evidence flag', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: banFixture('LIFTED') })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: appealFixture('ACCEPTED') })); vi.stubGlobal('fetch', fetcher); await liftBan(banFixture(), 'reason'); await reviewAppeal(appealFixture(), banFixture(), 'ACCEPT', ''); expect(fetcher.mock.calls[1]![1].headers.get('If-Match')).toBe('"v0"'); expect(JSON.parse(fetcher.mock.calls[1]![1].body)).toEqual({ reason: 'reason', confirmed: true }); expect(JSON.parse(fetcher.mock.calls[3]![1].body)).toEqual({ decision: 'ACCEPT', note: null, expectedBanRevision: '0', confirmed: true })
  })
  it('own submit and withdraw use ban versus appeal versions, and cooldown/pending prevent extra submission', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { id: appealId, repeated: false } })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: appealFixture('WITHDRAWN') })); vi.stubGlobal('fetch', fetcher); await expect(submitAppeal(ownAppealsFixture(true), 'reason', 'appeal-unit-key')).rejects.toThrow(); await expect(submitAppeal({ ...ownAppealsFixture(), cooldownUntil: '2027-01-01T00:00:00Z' }, 'reason', 'appeal-unit-key')).rejects.toThrow(); await submitAppeal(ownAppealsFixture(), ' statement ', 'appeal-unit-key'); await withdrawAppeal(appealFixture()); expect(fetcher.mock.calls[1]![0]).toBe(`/api/v1/servers/${serverId}/bans/${banId}/appeals`); expect(JSON.parse(fetcher.mock.calls[1]![1].body)).toEqual({ statement: 'statement', confirmed: true }); expect(fetcher.mock.calls[3]![0]).toBe(`/api/v1/servers/${serverId}/appeals/${appealId}/withdraw`)
  })
  it('wrong target/history and password refusal never become confirmed facts or automatic retries', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ data: { ...banTargetFixture(), principalId: banId } })).mockResolvedValueOnce(Response.json({ data: { ...ownAppealsFixture(), items: [{ ...appealFixture(), principalId: banId }] } })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } }, { status: 403 })); vi.stubGlobal('fetch', fetcher); await expect(fetchBanTarget(serverId, principalId)).rejects.toMatchObject({ kind: 'invalid-response' }); await expect(fetchOwnAppeals(serverId, banId)).rejects.toMatchObject({ kind: 'invalid-response' }); await expect(liftBan(banFixture(), 'reason')).rejects.toMatchObject({ code: 'RECENT_AUTHENTICATION_REQUIRED' }); expect(fetcher).toHaveBeenCalledTimes(4)
  })
  it('system ban rejection has exact causing ban and no fabricated human reviewer', () => {
    const app = reviewedFixture('REJECT', 'SERVER_BANNED'); const value = { ...app, review: { ...app.review, reviewerPrincipalId: null, actorKind: 'SYSTEM', banId } }; expect(decodeApplicationDetail(value).review!.reviewerPrincipalId).toBeNull(); expect(() => decodeApplicationDetail({ ...value, review: { ...value.review, reviewerPrincipalId: principalId } })).toThrow(); expect(() => decodeApplicationDetail({ ...value, review: { ...value.review, banId: null } })).toThrow()
  })
})
