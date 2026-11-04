import { describe, expect, it } from 'vitest'
import { decodeAdministrators, decodeHostClaim, decodeRecoveryOperation } from '../../app/utils/recovery'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const claim = { claimId: id, mode: 'BOOTSTRAP', state: 'BOUND', expiresAt: '2026-10-12T01:00:00Z', recoveryExpiresAt: null }
describe('host recovery snapshots do not infer permanent authority', () => {
  it('rejects malformed or contradictory activation deadlines and modes', () => {
    expect(decodeHostClaim(claim).state).toBe('BOUND')
    expect(() => decodeHostClaim({ ...claim, state: 'ACTIVATED' })).toThrow()
    expect(() => decodeHostClaim({ ...claim, mode: 'RECOVERY', state: 'ACTIVATED' })).toThrow()
    expect(() => decodeHostClaim({ ...claim, expiresAt: 'invalid' })).toThrow()
    expect(() => decodeHostClaim({ authenticated: true, administrator: true })).toThrow()
  })
  it('validates constrained operation actions and exact target shape', () => {
    const operation = { id, claimId: id, action: 'ESTABLISH_SELF', target: null, state: 'PREPARED', reason: 'restore administration' }
    expect(decodeRecoveryOperation(operation)?.action).toBe('ESTABLISH_SELF')
    expect(decodeRecoveryOperation(null)).toBeNull()
    expect(() => decodeRecoveryOperation({ ...operation, action: 'GRANT_BUSINESS' })).toThrow()
    expect(() => decodeRecoveryOperation({ ...operation, action: 'SUSPEND_ADMIN' })).toThrow()
    expect(() => decodeRecoveryOperation({ ...operation, target: id })).toThrow()
  })
  it('refuses a usable administrator inconsistent with suspension or membership', () => {
    const row = { id, subject: id, issuer: 'https://auth.example', active: true, member: true, suspended: false, usable: true }
    expect(decodeAdministrators([row])[0]?.usable).toBe(true)
    expect(() => decodeAdministrators([{ ...row, suspended: true }])).toThrow()
    expect(() => decodeAdministrators([{ ...row, member: false }])).toThrow()
  })
})
