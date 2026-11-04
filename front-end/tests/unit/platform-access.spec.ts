import { describe, expect, it } from 'vitest'
import { decodeAccessImpact, decodeAccessResult, impactLabel } from '../../app/utils/platform-access'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const target = { principalId: id, issuer: 'https://auth.example', subject: id, active: false, member: true, suspended: false, usable: false }
const preview = { revision: '9007199254740993', action: 'DEMOTE', target, impacts: [{ domain: 'platform', resourceId: id, effect: 'END_MEMBERSHIP', version: '0' }], impactDigest: 'a'.repeat(64), remainingUsableAdministrators: '1' }
describe('platform governance binds checked action target and responsibility versions', () => {
  it('keeps exact decimal versions and accepts only supported actions and impact shapes', () => {
    expect(decodeAccessImpact(preview).revision).toBe('9007199254740993')
    expect(() => decodeAccessImpact({ ...preview, action: 'PROMOTE' })).toThrow()
    expect(() => decodeAccessImpact({ ...preview, impactDigest: 'invalid' })).toThrow()
    expect(() => decodeAccessImpact({ ...preview, revision: 1 })).toThrow()
    expect(() => decodeAccessImpact({ ...preview, impacts: [{ ...preview.impacts[0], version: '9223372036854775808' }] })).toThrow()
  })
  it('never derives a successful relationship or suspension from identity or missing result fields', () => {
    expect(decodeAccessResult({ principalId: id, member: false, suspended: false, revision: '2', changed: true }).member).toBe(false)
    expect(() => decodeAccessResult({ authenticated: true, administrator: true })).toThrow()
    expect(() => decodeAccessResult({ principalId: id, member: false, revision: '2', changed: true })).toThrow()
  })
  it('unknown domain effects use bounded generic explanatory text', () => {
    expect(impactLabel('END_MEMBERSHIP')).toContain('保留访客资料')
    expect(impactLabel('FUTURE_EFFECT')).toBe('处理所属领域的已确认责任变化')
  })
})
