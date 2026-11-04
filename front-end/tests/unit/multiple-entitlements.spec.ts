import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeEntitlementSupport } from '../../app/utils/entitlement-support'
import { decodeOwnApplications, submitRenewal } from '../../app/utils/whitelist-applications'
import { decodeGovernanceTarget, grantEntitlement } from '../../app/utils/entitlement-governance'
import { governanceTargetFixture } from '../fixtures/entitlement-governance'
import { renewalOverview, replacementId } from '../fixtures/renewal'
import { checkedApplicationRules, applicationId } from '../fixtures/whitelist-applications'
import { serverId, principalId } from '../fixtures/servers'
import { entitlementId } from '../fixtures/whitelist-review'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => vi.unstubAllGlobals())
describe('independent entitlement support', () => {
  it('accepts union and earliest recheck without treating support as a game allow', () => {
    const value = { principalId, serverId, revision: '12', sourceIds: [entitlementId, replacementId], effectiveUntil: '2027-02-01T00:00:00Z', nextRecheckAt: '2027-01-01T00:00:00Z' }
    expect(decodeEntitlementSupport({ ...value, allowed: true })).not.toHaveProperty('allowed')
    expect(decodeEntitlementSupport({ ...value, effectiveUntil: null }).sourceIds).toHaveLength(2)
    for (const invalid of [{ ...value, sourceIds: [entitlementId, entitlementId] }, { ...value, sourceIds: [] }, { ...value, revision: 12 }, { ...value, nextRecheckAt: '2028-01-01T00:00:00Z' }]) expect(() => decodeEntitlementSupport(invalid)).toThrow()
  })
  it('keeps every active ID and requires unique renewal candidates owned by that support set', () => {
    const original = renewalOverview(); const candidate = { ...original.renewalCandidates[0]!, entitlementId: replacementId }
    const value = { ...original, activeEntitlementIds: [entitlementId, replacementId], renewalCandidates: [...original.renewalCandidates, candidate] }
    expect(decodeOwnApplications(value).renewalCandidates).toHaveLength(2)
    expect(() => decodeOwnApplications({ ...value, activeEntitlementIds: [entitlementId] })).toThrow()
    expect(() => decodeOwnApplications({ ...value, renewalCandidates: [candidate, candidate] })).toThrow()
  })
  it('never guesses a renewal source when several are present and submits the explicit selected revision', async () => {
    const original = renewalOverview(); const value = { ...original, activeEntitlementIds: [entitlementId, replacementId], renewalCandidates: [...original.renewalCandidates, { ...original.renewalCandidates[0]!, entitlementId: replacementId, revision: '4' }] }
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { applicationId, repeated: false } })); vi.stubGlobal('fetch', fetcher)
    await expect(submitRenewal(checkedApplicationRules() as Parameters<typeof submitRenewal>[0], value, 'reason', 'multiple-renew-key')).rejects.toThrow(); expect(fetcher).not.toHaveBeenCalled()
    await submitRenewal(checkedApplicationRules() as Parameters<typeof submitRenewal>[0], value, 'reason', 'multiple-renew-key', replacementId)
    expect(fetcher.mock.calls[1]![0]).toContain(`/${replacementId}/renewals`); expect(JSON.parse(fetcher.mock.calls[1]![1].body).expectedEntitlementRevision).toBe('4')
  })
  it('allows an explicit additional grant without sending projected authority or replacing an existing source ID', async () => {
    const target = decodeGovernanceTarget(governanceTargetFixture(true)); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { entitlementId: replacementId, repeated: false } })); vi.stubGlobal('fetch', fetcher)
    expect((await grantEntitlement(serverId, target, 'additional independent source', '', 'multiple-grant-key')).entitlementId).toBe(replacementId)
    const body = JSON.parse(fetcher.mock.calls[1]![1].body); expect(body).not.toHaveProperty('support'); expect(body).not.toHaveProperty('entitlementId'); expect(target.support.sourceIds).toEqual([entitlementId])
  })
})
