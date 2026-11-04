import { describe, expect, it } from 'vitest'
import { decodeVisitorAssignment, decodeVisitorCatalog, decodeVisitorTarget, visitorScopes } from '../../app/utils/visitor-assignments'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const row = { id, capability: 'server.content.read', scopeType: 'SERVER', scopeId: id, state: 'ACTIVE', expiresAt: null, revision: '9007199254740993', ownerAvailable: false }
describe('visitor assignment records never imply resource permission', () => {
  it('accepts exactly the release catalog and refuses unknown duplicate or mismatched scope entries', () => {
    const catalog = Object.entries(visitorScopes).map(([key, scopeType]) => ({ key, scopeType, ownerAvailable: false }))
    expect(decodeVisitorCatalog(catalog)).toHaveLength(7)
    expect(() => decodeVisitorCatalog([{ ...catalog[0], key: 'platform.administrator.manage' }, ...catalog.slice(1)])).toThrow()
    expect(() => decodeVisitorCatalog([catalog[0], catalog[0], ...catalog.slice(2)])).toThrow()
    expect(() => decodeVisitorCatalog([{ ...catalog[0], scopeType: 'POLL' }, ...catalog.slice(1)])).toThrow()
    expect(() => decodeVisitorCatalog([{ key: 'unknown.key', ownerAvailable: true }, ...catalog.slice(1)])).toThrow()
  })
  it('validates effective-state metadata and exact decimal revision without inferring owner admission', () => {
    expect(decodeVisitorAssignment({ ...row, allowed: true, visitorAdmitted: true })).not.toHaveProperty('allowed')
    expect(decodeVisitorAssignment(row).ownerAvailable).toBe(false)
    expect(() => decodeVisitorAssignment({ ...row, expiresAt: 'invalid' })).toThrow()
    expect(() => decodeVisitorAssignment({ ...row, revision: 1 })).toThrow()
    expect(() => decodeVisitorAssignment({ ...row, capability: 'server.access.qualify', scopeType: 'PROJECT' })).toThrow()
    expect(() => decodeVisitorAssignment({ ...row, capability: 'unknown.key', scopeType: undefined })).toThrow()
  })
  it('requires checked target identity and bounded assignment list', () => {
    expect(decodeVisitorTarget({ principalId: id, issuer: 'https://auth.example', subject: id, revision: '1', assignments: [row] }).assignments).toHaveLength(1)
    expect(() => decodeVisitorTarget({ principalId: id, subject: id, revision: '1', assignments: [] })).toThrow()
    expect(() => decodeVisitorTarget({ principalId: id, issuer: 'https://auth.example', subject: id, revision: '1', assignments: Array(101).fill(row) })).toThrow()
  })
})
