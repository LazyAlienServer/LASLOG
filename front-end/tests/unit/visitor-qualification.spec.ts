import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeEntitlementDetail, decodeGovernanceTarget, endEntitlement, grantEntitlement } from '../../app/utils/entitlement-governance'
import { decodeApplicationDetail, withdrawApplication } from '../../app/utils/whitelist-applications'
import { directEntitlementFixture, governanceTargetFixture } from '../fixtures/entitlement-governance'
import { applicationFixture } from '../fixtures/whitelist-applications'
import { serverId } from '../fixtures/servers'
import { entitlementId } from '../fixtures/whitelist-review'
afterEach(() => vi.unstubAllGlobals())
describe('independent server visitor eligibility', () => {
  it('requires explicit current support for visitor direct-grant presentation without sending an authority claim', async () => {
    const target = decodeGovernanceTarget({ ...governanceTargetFixture(), member: false, visitorQualified: true })
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' })).mockResolvedValueOnce(Response.json({ data: { entitlementId, repeated: false } })); vi.stubGlobal('fetch', fetcher)
    await grantEntitlement(serverId, target, 'reason', '', 'visitor-test-key')
    expect(JSON.parse(fetcher.mock.calls[1]![1].body)).not.toHaveProperty('visitorQualified')
    expect(() => decodeGovernanceTarget({ ...target, visitorQualified: 'true' })).toThrow()
  })
  it('keeps visitor entitlement origin through terminal support loss and rejects member-source relabelling', () => {
    const ended = directEntitlementFixture('VISITOR_ACCESS_ENDED')
    expect(decodeEntitlementDetail(ended).eligibility).toBe('VISITOR')
    expect(() => decodeEntitlementDetail({ ...ended, eligibility: 'MEMBER' })).toThrow()
    expect(() => decodeEntitlementDetail({ ...ended, eligibility: undefined })).toThrow()
    expect(decodeEntitlementDetail({ ...directEntitlementFixture(), eligibility: 'VISITOR' }).eligibility).toBe('VISITOR')
  })
  it('decodes closed visitor initial work without a review or fabricated renewal and refuses wrong origin', () => {
    const row = { ...applicationFixture('CLOSED'), source: 'VISITOR_SELF', endReason: 'VISITOR_ACCESS_ENDED' }
    const result = decodeApplicationDetail(row); expect(result.source).toBe('VISITOR_SELF'); expect(result.review).toBeNull(); expect(result.renewal).toBeNull()
    expect(() => decodeApplicationDetail({ ...row, source: 'MEMBER_SELF' })).toThrow()
    expect(() => decodeApplicationDetail({ ...row, state: 'APPROVED' })).toThrow()
  })
  it('accepts actual support-loss outcomes instead of fabricating manual withdrawal or removal', async () => {
    const csrf = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
    const checked = decodeApplicationDetail({ ...applicationFixture(), source: 'VISITOR_SELF' }); const closed = { ...applicationFixture('CLOSED'), source: 'VISITOR_SELF', endReason: 'VISITOR_ACCESS_ENDED' }
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(csrf)).mockResolvedValueOnce(Response.json({ data: closed })).mockResolvedValueOnce(Response.json(csrf)).mockResolvedValueOnce(Response.json({ data: directEntitlementFixture('VISITOR_ACCESS_ENDED') })); vi.stubGlobal('fetch', fetcher)
    expect((await withdrawApplication(checked)).state).toBe('CLOSED')
    expect((await endEntitlement({ ...directEntitlementFixture(), eligibility: 'VISITOR' }, 'remove', 'reason')).state).toBe('VISITOR_ACCESS_ENDED')
    expect(fetcher).toHaveBeenCalledTimes(4)
  })
})
