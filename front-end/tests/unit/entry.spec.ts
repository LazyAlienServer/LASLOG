import { describe, expect, it } from 'vitest'
import { decodeEntry, decodeInvitation, decodeInvitationReceipt, decodeIssued, decodeRedemption } from '../../app/utils/entry'
import { memberOfferFixture } from '../fixtures/member-invitations'

const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
describe('platform entry is not inferred from identity', () => {
  it('accepts only server entry relationship and validates administrator membership', () => {
    const unentered = { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null, initialization: { state: 'NOT_APPLICABLE', missing: [] } }
    expect(decodeEntry(unentered).relationship).toBe('UNENTERED')
    expect(() => decodeEntry({ ...unentered, administrator: true })).toThrow()
    expect(() => decodeEntry({ relationship: 'VISITOR', principalId: id, administrator: true, revision: '1', initialization: { state: 'READY', missing: [] } })).toThrow()
    expect(() => decodeEntry({ authenticated: true, businessPermissions: { admin: true } })).toThrow()
    const member = { relationship: 'MEMBER', principalId: id, administrator: false, revision: '9007199254740993', initialization: { state: 'PENDING_INITIALIZATION', missing: ['QQ'] } }
    expect(decodeEntry(member)).toMatchObject({ revision: '9007199254740993', initialization: { state: 'PENDING_INITIALIZATION', missing: ['QQ'] } })
    expect(() => decodeEntry({ ...member, relationship: 'VISITOR' })).toThrow()
    expect(() => decodeEntry({ ...member, initialization: { state: 'READY', missing: ['HANDLE'] } })).toThrow()
    expect(() => decodeEntry({ ...member, initialization: { state: 'PENDING_INITIALIZATION', missing: ['QQ', 'QQ'] } })).toThrow()
    expect(() => decodeEntry({ ...member, relationship: ['MEMBER'] })).toThrow()
    expect(() => decodeEntry({ ...member, revision: '9223372036854775808' })).toThrow()
  })
  it('rejects unknown invitation kind, invalid dates and unsafe capacities', () => {
    const invitation = { invitationId: id, kind: 'BASIC_VISITOR', state: 'ACTIVE', expiresAt: '2026-10-19T00:00:00Z', remaining: 1, alreadyRedeemed: false, alreadyMember: false, grants: [], memberServers: [] }
    expect(decodeInvitation(invitation).kind).toBe('BASIC_VISITOR')
    expect(() => decodeInvitation({ ...invitation, kind: 'ADMINISTRATOR' })).toThrow()
    expect(() => decodeInvitation({ ...invitation, remaining: -1 })).toThrow()
    expect(() => decodeInvitation({ ...invitation, expiresAt: 'invalid' })).toThrow()
    expect(() => decodeInvitation({ ...invitation, expiresAt: '2026-02-30T00:00:00Z' })).toThrow()
    expect(() => decodeInvitation({ ...invitation, memberServers: undefined })).toThrow()
  })
  it('requires single-delivery secret on first issue and no secret on replay', () => {
    const result = { invitationId: id, expiresAt: '2026-10-19T00:00:00Z', token: `${id}.${'A'.repeat(43)}`, repeated: false }
    expect(decodeIssued(result).token).toBe(result.token)
    expect(decodeIssued({ ...result, repeated: true, token: null }).token).toBeNull()
    expect(() => decodeIssued({ ...result, repeated: true })).toThrow()
    expect(() => decodeIssued({ ...result, token: null })).toThrow()
  })
  it('keeps pending, applied, closed and unattached receipts distinct', () => {
    const base = { invitationId: id, relationship: 'MEMBER', redeemedAt: '2026-10-19T00:00:00Z', revision: '9007199254740993', activateBefore: null, completedAt: null, entitlementIds: [], consentChanges: [] }
    const changed = { ...base, state: 'PENDING', reason: 'CONSENT_STALE', consentChanges: [memberOfferFixture()] }
    expect(decodeInvitationReceipt(changed).consentChanges[0]?.rulesVersion).toBe('1')
    expect(() => decodeInvitationReceipt({ ...changed, entitlementIds: [id] })).toThrow()
    expect(() => decodeInvitationReceipt({ ...changed, completedAt: base.redeemedAt })).toThrow()
    expect(() => decodeInvitationReceipt({ ...changed, relationship: 'VISITOR' })).toThrow()
    expect(() => decodeInvitationReceipt({ ...changed, reason: 'RETRY' })).toThrow()
    expect(decodeInvitationReceipt({ ...base, state: 'NONE', reason: null, revision: null }).state).toBe('NONE')
    expect(decodeInvitationReceipt({ ...base, state: 'APPLIED', reason: null, revision: null, entitlementIds: [id] }).entitlementIds).toEqual([id])
    expect(decodeInvitationReceipt({ ...base, state: 'CLOSED', reason: 'RESTORE_UNVERIFIED', completedAt: base.redeemedAt }).state).toBe('CLOSED')
    expect(() => decodeInvitationReceipt({ ...base, state: 'CLOSED', reason: 'RETRY', completedAt: base.redeemedAt })).toThrow()
  })
  it('rejects fabricated source IDs and distinguishes an already-member no-op', () => {
    const noOp = { invitationId: id, relationship: 'MEMBER', repeated: false, redeemedAt: null, deferredState: null, entitlementIds: [] }
    expect(decodeRedemption(noOp).redeemedAt).toBeNull()
    expect(() => decodeRedemption({ ...noOp, repeated: true })).toThrow()
    expect(() => decodeRedemption({ ...noOp, redeemedAt: '2026-10-19T00:00:00Z', deferredState: 'PENDING', entitlementIds: [id] })).toThrow()
    expect(() => decodeRedemption({ ...noOp, redeemedAt: '2026-10-19T00:00:00Z', deferredState: 'APPLIED', entitlementIds: [id, id.toUpperCase()] })).toThrow()
  })
})
