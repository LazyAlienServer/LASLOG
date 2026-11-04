import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeApplicationDetail, decodeOwnApplications, submitRenewal, withdrawApplication } from '../../app/utils/whitelist-applications'
import { decodeReviewPreview, reviewApplication } from '../../app/utils/whitelist-review'
import { checkedApplicationRules, applicationId } from '../fixtures/whitelist-applications'
import { renewalFixture, renewalOverview, renewalPreview, replacementId } from '../fixtures/renewal'
import { entitlementId } from '../fixtures/whitelist-review'
import { serverId } from '../fixtures/servers'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => vi.unstubAllGlobals())
describe('member renewal contract', () => {
  it('requires exact finite source/window ownership and strips candidate authority metadata', () => {
    const overview = renewalOverview(); expect(decodeOwnApplications({ ...overview, allowed: true })).not.toHaveProperty('allowed'); expect(() => decodeOwnApplications({ ...overview, activeEntitlementIds: [replacementId] })).toThrow(); expect(() => decodeOwnApplications({ ...overview, renewalCandidates: [{ ...overview.renewalCandidates[0], revision: 0 }] })).toThrow(); const app = renewalFixture(); expect(decodeApplicationDetail(app).renewal!.entitlementId).toBe(entitlementId); expect(() => decodeApplicationDetail({ ...app, renewal: { ...app.renewal, submittedExpiresAt: app.submittedAt } })).toThrow()
  })
  it('distinguishes immutable same-ID extension and new-ID replacement without accepting a half-approved outcome', () => {
    expect(decodeApplicationDetail(renewalFixture('APPROVED')).renewalOutcome!.mode).toBe('EXTENDED'); expect(decodeApplicationDetail(renewalFixture('APPROVED', 'REPLACED')).renewalOutcome!.entitlementId).toBe(replacementId); const app = renewalFixture('APPROVED'); expect(() => decodeApplicationDetail({ ...app, renewalOutcome: null })).toThrow(); expect(() => decodeApplicationDetail({ ...app, renewalOutcome: { ...app.renewalOutcome, mode: 'REPLACED' } })).toThrow(); expect(() => decodeApplicationDetail({ ...renewalFixture(), renewalOutcome: app.renewalOutcome })).toThrow()
  })
  it('renewal preview uses no-store envelope and requires matching original revision facts', () => {
    const preview = renewalPreview(); expect(decodeReviewPreview({ data: preview }).renewalOriginal!.revision).toBe('0'); expect(() => decodeReviewPreview({ data: { ...preview, renewalOriginal: null } })).toThrow(); expect(() => decodeReviewPreview({ data: { ...preview, renewalOriginal: { ...preview.renewalOriginal, entitlementId: replacementId } } })).toThrow()
  })
  it('renewal submits only current rules, exact original revision and statement with server If-Match and key', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { applicationId, repeated: false } })); vi.stubGlobal('fetch', fetcher); await submitRenewal(checkedApplicationRules() as Parameters<typeof submitRenewal>[0], renewalOverview(), ' reason ', 'renewal-unit-key'); const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/entitlements/${entitlementId}/renewals`); expect(init.headers.get('If-Match')).toBe('"v3"'); expect(init.headers.get('Idempotency-Key')).toBe('renewal-unit-key'); expect(JSON.parse(init.body)).toEqual({ statement: 'reason', rulesId: checkedApplicationRules().acceptance.rulesId, rulesVersion: '1', expectedEntitlementRevision: '0', confirmed: true })
  })
  it('out-of-window, due, pending and cooldown snapshots cannot submit or auto-retry', async () => {
    const fetcher = vi.fn(); vi.stubGlobal('fetch', fetcher); const overview = renewalOverview(); for (const value of [{ ...overview, renewalCandidates: [] }, { ...overview, pendingApplicationId: applicationId }, { ...overview, cooldownUntil: new Date(Date.now() + 86400000).toISOString() }, { ...overview, renewalCandidates: [{ ...overview.renewalCandidates[0]!, windowOpensAt: new Date(Date.now() + 10000).toISOString() }] }, { ...overview, renewalCandidates: [{ ...overview.renewalCandidates[0]!, expiresAt: new Date(Date.now() - 1).toISOString() }] }]) await expect(submitRenewal(checkedApplicationRules() as Parameters<typeof submitRenewal>[0], value, 'reason', 'blocked-renewal-key')).rejects.toThrow(); expect(fetcher).not.toHaveBeenCalled()
  })
  it('review binds both application If-Match and inspected original entitlement revision', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { application: renewalFixture('APPROVED'), alreadyProcessed: false } })); vi.stubGlobal('fetch', fetcher); await reviewApplication(renewalPreview(), 'APPROVE', '', ''); const [, init] = fetcher.mock.calls[1]!; expect(init.headers.get('If-Match')).toBe('"v0"'); expect(JSON.parse(init.body)).toEqual({ decision: 'APPROVE', note: null, expiresAt: null, confirmed: true, expectedEntitlementRevision: '0' })
  })
  it('withdrawn and entitlement-ended renewals stay distinct without fabricated review or changed source', async () => {
    expect(decodeApplicationDetail(renewalFixture('CLOSED')).endReason).toBe('ENTITLEMENT_ENDED'); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: renewalFixture('WITHDRAWN') })); vi.stubGlobal('fetch', fetcher); const result = await withdrawApplication(renewalFixture()); expect(result.state).toBe('WITHDRAWN'); expect(result.renewal!.entitlementId).toBe(entitlementId); expect(result.review).toBeNull()
  })
  it('version conflicts send one command and never turn a pending renewal into a confirmed extension', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'VERSION_CONFLICT' } }, { status: 412 })); vi.stubGlobal('fetch', fetcher); await expect(reviewApplication(renewalPreview(), 'APPROVE', '', '')).rejects.toMatchObject({ code: 'VERSION_CONFLICT' }); expect(fetcher).toHaveBeenCalledTimes(2)
  })
})
