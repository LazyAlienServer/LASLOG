import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeApplicationDetail, decodeOwnApplications } from '../../app/utils/whitelist-applications'
import { decodeOwnEntitlements, decodeReviewPreview, decodeReviewQueue, reviewApplication } from '../../app/utils/whitelist-review'
import { entitlementFixture, reviewedFixture, reviewPreviewFixture, reviewQueueFixture } from '../fixtures/whitelist-review'
import { applicationId, applicationsFixture } from '../fixtures/whitelist-applications'
import { serverFixtureTime, serverId } from '../fixtures/servers'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})
describe('review result and independent entitlement contract', () => {
  it('requires immutable review consistency without conflating approval and current entitlement state', () => {
    const value = reviewedFixture(); expect(decodeApplicationDetail(value).review!.entitlementId).toBe(value.review.entitlementId)
    expect(() => decodeApplicationDetail({ ...value, review: null })).toThrow()
    expect(() => decodeApplicationDetail({ ...value, review: { ...value.review, decision: 'REJECT' } })).toThrow()
    expect(() => decodeApplicationDetail(reviewedFixture('REJECT'))).toThrow()
    expect(() => decodeApplicationDetail(reviewedFixture('APPROVE', null, true))).toThrow()
  })
  it('bounds scoped queue and validates the checked preview ETag', () => {
    expect(decodeReviewQueue(reviewQueueFixture())).toHaveLength(1)
    expect(() => decodeReviewQueue([...reviewQueueFixture(), ...reviewQueueFixture()])).toThrow()
    expect(() => decodeReviewPreview(reviewPreviewFixture(), new Response('', { headers: { ETag: '"v1"' } }))).toThrow()
    expect(decodeReviewPreview(reviewPreviewFixture(), new Response('', { headers: { ETag: '"v0"' } })).application.revision).toBe('0')
  })
  it('independent expiry and membership removal never change approved application history or grant allow metadata', () => {
    expect(decodeOwnEntitlements([{ ...entitlementFixture('EXPIRED'), allowed: true }])[0]).not.toHaveProperty('allowed')
    expect(decodeOwnEntitlements([entitlementFixture('MEMBERSHIP_REMOVAL')])[0]!.state).toBe('MEMBERSHIP_REMOVAL')
    expect(decodeApplicationDetail(reviewedFixture()).state).toBe('APPROVED')
    expect(() => decodeOwnEntitlements([{ ...entitlementFixture(), endedAt: '2026-10-14T02:00:00Z' }])).toThrow()
    expect(() => decodeOwnEntitlements([{ ...entitlementFixture('EXPIRED'), expiresAt: null }])).toThrow()
  })
  it('approval submits exact target/application version with optional deadline and no caller authority claims', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { application: reviewedFixture(), alreadyProcessed: false } })); vi.stubGlobal('fetch', fetcher)
    await reviewApplication(decodeReviewPreview(reviewPreviewFixture()), 'APPROVE', '', '')
    const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/applications/${applicationId}/review`); expect(init.headers.get('If-Match')).toBe('"v0"'); expect(JSON.parse(init.body)).toEqual({ decision: 'APPROVE', note: null, expiresAt: null, confirmed: true }); expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('reject requires a reason and rejects offset, stale expiry and control text before requests', async () => {
    vi.setSystemTime(serverFixtureTime)
    const fetcher = vi.fn(); vi.stubGlobal('fetch', fetcher); const checked = decodeReviewPreview(reviewPreviewFixture())
    await expect(reviewApplication(checked, 'REJECT', '', '')).rejects.toThrow()
    await expect(reviewApplication(checked, 'REJECT', 'reason', '2027-01-01T00:00:00Z')).rejects.toThrow()
    await expect(reviewApplication(checked, 'APPROVE', '', '2027-01-01T00:00:00+08:00')).rejects.toThrow()
    await expect(reviewApplication(checked, 'APPROVE', '', serverFixtureTime)).rejects.toThrow()
    await expect(reviewApplication(checked, 'APPROVE', 'bad\ntext', '')).rejects.toThrow(); expect(fetcher).not.toHaveBeenCalled()
  })
  it('already processed historical outcome returns unchanged and conflict never automatically retries', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { application: reviewedFixture('REJECT', 'prior reason'), alreadyProcessed: true } })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'VERSION_CONFLICT' } }, { status: 412 })); vi.stubGlobal('fetch', fetcher); const checked = decodeReviewPreview(reviewPreviewFixture())
    expect((await reviewApplication(checked, 'APPROVE', '', '')).alreadyProcessed).toBe(true)
    await expect(reviewApplication(checked, 'APPROVE', '', '')).rejects.toMatchObject({ code: 'VERSION_CONFLICT' }); expect(fetcher).toHaveBeenCalledTimes(4)
  })
  it('own overview keeps existing entitlement barrier separate from review permissions', () => {
    expect(decodeOwnApplications({ ...applicationsFixture(), activeEntitlementIds: [entitlementFixture().entitlementId] }).activeEntitlementIds).toEqual([entitlementFixture().entitlementId])
    expect(() => decodeOwnApplications({ ...applicationsFixture(), activeEntitlementIds: true })).toThrow()
  })
})
