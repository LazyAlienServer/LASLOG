import { describe, expect, it } from 'vitest'
import { decodeInvitation } from '../../app/utils/entry'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const grant = { capability: 'poll.read', scopeType: 'POLL', scopeId: id, expiresAt: null }
const scoped = { invitationId: id, kind: 'SCOPED_VISITOR', state: 'ACTIVE', expiresAt: '2026-12-31T00:00:00Z', remaining: 2, alreadyRedeemed: false, alreadyMember: false, grants: [grant], memberServers: [] }
describe('scoped invitation snapshots are not permission claims', () => {
  it('accepts immutable scoped metadata and strips extra identity or allow fields', () => {
    const value = decodeInvitation({ ...scoped, targetSubject: id, allowed: true, grants: [{ ...grant, allowed: true }] })
    expect(value.kind).toBe('SCOPED_VISITOR'); expect(value.grants).toEqual([grant]); expect(value).not.toHaveProperty('targetSubject'); expect(value).not.toHaveProperty('allowed')
  })
  it('rejects missing duplicate unsafe or mismatched snapshot entries', () => {
    expect(() => decodeInvitation({ ...scoped, grants: [] })).toThrow()
    expect(() => decodeInvitation({ ...scoped, grants: [grant, grant] })).toThrow()
    expect(() => decodeInvitation({ ...scoped, grants: [{ ...grant, capability: 'platform.administrator.manage' }] })).toThrow()
    expect(() => decodeInvitation({ ...scoped, grants: [{ ...grant, scopeType: 'SERVER' }] })).toThrow()
    expect(() => decodeInvitation({ ...scoped, grants: [{ ...grant, expiresAt: 'invalid' }] })).toThrow()
  })
  it('member and basic invitations cannot silently carry capabilities and snapshot size is bounded', () => {
    expect(() => decodeInvitation({ ...scoped, kind: 'MEMBER_INVITATION' })).toThrow()
    expect(() => decodeInvitation({ ...scoped, kind: 'BASIC_VISITOR' })).toThrow()
    expect(() => decodeInvitation({ ...scoped, grants: Array(11).fill(grant) })).toThrow()
    expect(decodeInvitation({ ...scoped, kind: 'BASIC_VISITOR', grants: [] }).grants).toEqual([])
  })
})
