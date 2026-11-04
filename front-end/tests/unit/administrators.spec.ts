import { describe, expect, it } from 'vitest'
import { decodeAdministrator, decodeAdministratorChange, decodeAdministratorOverview } from '../../app/utils/administrators'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const admin = { principalId: id, issuer: 'https://auth.example', subject: id, active: true, member: true, suspended: false, usable: true }
describe('administrator governance relies on checked server facts', () => {
  it('rejects token role claims and inconsistent usable state', () => {
    expect(decodeAdministrator(admin).usable).toBe(true)
    expect(() => decodeAdministrator({ businessPermissions: { admin: true } })).toThrow()
    expect(() => decodeAdministrator({ ...admin, member: false })).toThrow()
    expect(() => decodeAdministrator({ ...admin, suspended: true })).toThrow()
  })
  it('keeps revisions exact and rejects overflowing or numeric snapshots', () => {
    expect(decodeAdministratorOverview({ revision: '9007199254740993', administrators: [admin] }).revision).toBe('9007199254740993')
    expect(() => decodeAdministratorOverview({ revision: 1, administrators: [admin] })).toThrow()
    expect(() => decodeAdministratorOverview({ revision: '9223372036854775808', administrators: [admin] })).toThrow()
    expect(() => decodeAdministratorOverview({ revision: '01', administrators: [admin] })).toThrow()
  })
  it('requires a referenced explicit changed/no-op result', () => {
    expect(decodeAdministratorChange({ principalId: id, active: false, changed: true, revision: '2' }).active).toBe(false)
    expect(() => decodeAdministratorChange({ administrator: true, revision: '2' })).toThrow()
    expect(() => decodeAdministratorChange({ principalId: id, active: true, changed: 'true', revision: '2' })).toThrow()
  })
})
