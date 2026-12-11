import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeInvitation, issueMemberServerInvitation, redeemInvitation } from '../../app/utils/entry'
import { decodeMemberServers, memberConsents } from '../../app/utils/member-invitation-servers'
import { decodeEntitlementDetail } from '../../app/utils/entitlement-governance'
import { memberInvitationFixture, memberOfferFixture, memberRulesId, memberInvitationId, memberToken, invitedEntitlementFixture } from '../fixtures/member-invitations'
import { entitlementId } from '../fixtures/whitelist-review'
import { serverId } from '../fixtures/servers'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => vi.unstubAllGlobals())
describe('attached member invitation contract', () => {
  it('restricts current rule disclosure to member offers and coalesces unavailable scopes without private facts', () => {
    expect(decodeInvitation(memberInvitationFixture()).memberServers[0]!.rulesId).toBe(memberRulesId)
    const unavailable = { ...memberOfferFixture(), usable: false, name: null, serverRevision: null, rulesId: null, rulesVersion: null, rules: null }; expect(decodeMemberServers([unavailable])[0]!.rules).toBeNull()
    expect(() => decodeMemberServers([{ ...unavailable, rules: 'private' }])).toThrow(); expect(() => memberConsents([unavailable])).toThrow(); expect(() => decodeInvitation({ ...memberInvitationFixture(), kind: 'BASIC_VISITOR' })).toThrow(); expect(() => decodeMemberServers([memberOfferFixture(), memberOfferFixture()])).toThrow()
  })
  it('signs only checked server references/expiry/version/reason with explicit confirmation and fresh CSRF', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { invitationId: memberInvitationId, expiresAt: '2099-10-20T00:00:00Z', token: memberToken, repeated: false } })); vi.stubGlobal('fetch', fetcher)
    await issueMemberServerInvitation(7, [{ serverId, expiresAt: null, expectedServerRevision: '3' }], '  reason  ', '', 'member-invitation-key')
    expect(JSON.parse(fetcher.mock.calls[1]![1].body)).toEqual({ kind: 'MEMBER_INVITATION', maxRedemptions: 1, lifetimeDays: 7, targetPrincipalId: null, serverEntitlements: [{ serverId, expiresAt: null, expectedServerRevision: '3' }], reason: 'reason', confirmed: true }); expect(fetcher.mock.calls[1]![1].headers.get('X-CSRF-TOKEN')).toBe(proof.token)
  })
  it('redeems exact purpose-bound rule consents without grantor or eligibility claims and preserves source references', async () => {
    const consents = memberConsents([memberOfferFixture()]); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { invitationId: memberInvitationId, relationship: 'MEMBER', redeemedAt: '2026-10-20T00:00:00Z', repeated: false, entitlementIds: [entitlementId], deferredState: 'APPLIED' } })); vi.stubGlobal('fetch', fetcher)
    const result = await redeemInvitation(memberToken, memberInvitationId, consents); expect(result.entitlementIds).toEqual([entitlementId]); expect(JSON.parse(fetcher.mock.calls[1]![1].body)).toEqual({ token: memberToken, confirmed: true, serverConsents: [{ serverId, rulesId: memberRulesId, rulesVersion: '1', serverRevision: '3' }] })
  })
  it('requires independent MEMBER_INVITATION attribution rather than fabricated direct grant or application', () => {
    const row = invitedEntitlementFixture(); expect(decodeEntitlementDetail(row).invitation!.invitationId).toBe(memberInvitationId)
    for (const invalid of [{ ...row, invitation: null }, { ...row, eligibility: 'VISITOR' }, { ...row, applicationId: entitlementId }, { ...row, invitation: { ...row.invitation, rulesVersion: 1 } }]) expect(() => decodeEntitlementDetail(invalid)).toThrow()
  })
})
