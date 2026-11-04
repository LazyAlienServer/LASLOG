import { describe, expect, it } from 'vitest'
import { decodeEntry, decodeInvitation, decodeIssued } from '../../app/utils/entry'

const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
describe('platform entry is not inferred from identity', () => {
  it('accepts only server entry relationship and validates administrator membership', () => {
    expect(decodeEntry({ relationship: 'UNENTERED', principalId: null, administrator: false, revision: null }).relationship).toBe('UNENTERED')
    expect(() => decodeEntry({ relationship: 'UNENTERED', principalId: null, administrator: true, revision: null })).toThrow()
    expect(() => decodeEntry({ relationship: 'VISITOR', principalId: id, administrator: true, revision: '1' })).toThrow()
    expect(() => decodeEntry({ authenticated: true, businessPermissions: { admin: true } })).toThrow()
    expect(decodeEntry({ relationship: 'MEMBER', principalId: id, administrator: false, revision: '9007199254740993' }).revision).toBe('9007199254740993')
  })
  it('rejects unknown invitation kind, invalid dates and unsafe capacities', () => {
    const invitation = { invitationId: id, kind: 'BASIC_VISITOR', state: 'ACTIVE', expiresAt: '2026-10-19T00:00:00Z', remaining: 1, alreadyRedeemed: false, alreadyMember: false }
    expect(decodeInvitation(invitation).kind).toBe('BASIC_VISITOR')
    expect(() => decodeInvitation({ ...invitation, kind: 'ADMINISTRATOR' })).toThrow()
    expect(() => decodeInvitation({ ...invitation, remaining: -1 })).toThrow()
    expect(() => decodeInvitation({ ...invitation, expiresAt: 'invalid' })).toThrow()
  })
  it('requires single-delivery secret on first issue and no secret on replay', () => {
    const result = { invitationId: id, expiresAt: '2026-10-19T00:00:00Z', token: `${id}.${'A'.repeat(43)}`, repeated: false }
    expect(decodeIssued(result).token).toBe(result.token)
    expect(decodeIssued({ ...result, repeated: true, token: null }).token).toBeNull()
    expect(() => decodeIssued({ ...result, repeated: true })).toThrow()
    expect(() => decodeIssued({ ...result, token: null })).toThrow()
  })
})
