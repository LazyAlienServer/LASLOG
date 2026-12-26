import { describe, expect, it } from 'vitest'
import { decodeAuthorizationCatalog, decodeAuthorizationExplanation } from '../../app/utils/authorization'
import { candidateFixture, catalogFixture, id } from '../fixtures/authorization'
function decodeChecked(value: unknown, capability = 'profile.self.read', resourceType = 'SELF', resourceId: string | null = null) {
  return decodeAuthorizationExplanation(value, decodeAuthorizationCatalog(catalogFixture()), { capability, resourceType, resourceId, principalId: id })
}
describe('shared definitions and explanation are not permission tokens', () => {
  it('keeps gateway credential governance platform-only and separate from service identity', () => {
    const value = catalogFixture(); const row = decodeAuthorizationCatalog(value).capabilities.find(item => item.key === 'platform.gateway.manage')!
    expect(row.source).toBe('SYSTEM_ROLE'); expect(row.visitorGrantable).toBe(false); expect(row.delegable).toBe(false)
    expect(row.remainingChecks).toContain('OPERATION_SPECIFIC_PASSWORD')
    value.capabilities.find(item => item.key === 'platform.gateway.manage')!.source = 'SERVICE_ASSIGNMENT'
    expect(() => decodeAuthorizationCatalog(value)).toThrow()
  })
  it('accepts exact immutable definitions and strips arbitrary role or allow metadata', () => {
    const value = catalogFixture(); Object.assign(value, { allowed: true, businessPermissions: { '*': true } })
    const future = { ...value.capabilities[0]!, key: 'future.special.read', source: 'FUTURE_SOURCE', path: 'FUTURE_PATH', scopeType: 'FUTURE_SCOPE' }
    value.capabilities.push(future)
    const decoded = decodeAuthorizationCatalog(value); expect(decoded.capabilities.some(row => row.key === future.key)).toBe(false); expect(decoded).not.toHaveProperty('allowed')
    expect(() => decodeAuthorizationCatalog({ ...value, protocolVersion: 2 })).toThrow()
    expect(decodeChecked({ ...candidateFixture(), targetSubject: 'private', token: 'private' })).not.toHaveProperty('token')
  })
  it('rejects unknown duplicate wrongly scoped visitor delegation and missing supporting definitions', () => {
    const original = catalogFixture()
    expect(() => decodeAuthorizationCatalog({ ...original, capabilities: [...original.capabilities.slice(1), original.capabilities[1]] })).toThrow()
    const wrong = catalogFixture(); wrong.capabilities[0]!.source = 'SYSTEM_ROLE'; expect(() => decodeAuthorizationCatalog(wrong)).toThrow()
    const delegated = catalogFixture(); delegated.capabilities[0]!.delegable = true; expect(() => decodeAuthorizationCatalog(delegated)).toThrow()
    const poll = catalogFixture(); poll.capabilities.find(row => row.key === 'poll.vote')!.requiredCapabilities = []; expect(() => decodeAuthorizationCatalog(poll)).toThrow()
    const assurance = catalogFixture(); assurance.capabilities.find(row => row.key === 'platform.invitation.manage')!.remainingChecks = ['CURRENT_STATE_ON_EXECUTION']; expect(() => decodeAuthorizationCatalog(assurance)).toThrow()
  })
  it('refuses reusable ALLOW fabricated sources unsafe versions and private resource facts on refusal', () => {
    const original = candidateFixture(); expect(decodeChecked(original).dependencies[0]!.revision).toBe('9007199254740993')
    expect(() => decodeChecked({ ...original, catalogRevision: 'b'.repeat(64) })).toThrow()
    expect(() => decodeChecked({ ...original, scopeId: '08961f23-9276-4ba7-88c0-9fab37c14f87' })).toThrow()
    expect(() => decodeChecked({ ...original, decision: 'ALLOWED' })).toThrow()
    expect(() => decodeChecked({ ...original, allowed: true })).toThrow()
    expect(() => decodeChecked({ ...original, sources: ['SYSTEM_ROLE'] })).toThrow()
    expect(() => decodeChecked({ ...original, dependencies: [{ kind: 'PLATFORM', revision: 1 }, { kind: 'PROFILE', revision: '0' }] })).toThrow()
    expect(() => decodeChecked({ ...original, decision: 'DENIED', reason: 'RESOURCE_ACCESS_NOT_ESTABLISHED', sources: [], scopeType: null, scopeId: null, dependencies: [...original.dependencies, { kind: 'RESOURCE', revision: '0' }] })).toThrow()
    expect(() => decodeChecked({ ...original, remainingChecks: [] })).toThrow()
  })
  it('accepts only scoped or platform inherited server sources with a resource revision', () => {
    const base = candidateFixture(); const server = { ...base, capability: 'server.rules.manage', evaluatedPath: 'SERVER_ADMIN', scopeType: 'SERVER', dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '3' }], remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT'] }
    expect(decodeChecked({ ...server, sources: ['SCOPED_ASSIGNMENT'] }, 'server.rules.manage', 'SERVER', id).sources).toEqual(['SCOPED_ASSIGNMENT'])
    expect(decodeChecked({ ...server, sources: ['SYSTEM_ROLE'] }, 'server.rules.manage', 'SERVER', id).sources).toEqual(['SYSTEM_ROLE'])
    expect(() => decodeChecked({ ...server, sources: ['VISITOR_ASSIGNMENT'] }, 'server.rules.manage', 'SERVER', id)).toThrow()
    expect(() => decodeChecked({ ...server, sources: ['SYSTEM_ROLE'], dependencies: base.dependencies }, 'server.rules.manage', 'SERVER', id)).toThrow()
  })
  it('accepts fixed project metadata and exact-work proof, not retired delegation or another work', () => {
    const fixture = catalogFixture()
    const checks = ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT']
    const profile = { key: 'project.profile.update', path: 'PROJECT_ADMIN', scopeType: 'PROJECT', source: 'SCOPED_ASSIGNMENT', implemented: true, ownerAvailable: true, visitorGrantable: false, delegable: false, requiredCapabilities: [], remainingChecks: checks }
    const work = { ...profile, key: 'project.work.edit', path: 'PROJECT_WORK', scopeType: 'WORK' }
    const catalog = decodeAuthorizationCatalog({ ...fixture, capabilities: [...fixture.capabilities, profile, work] })
    expect(catalog.capabilities.find(row => row.key === profile.key)?.delegable).toBe(false)
    expect(() => decodeAuthorizationCatalog({ ...fixture, capabilities: [...fixture.capabilities, { ...profile, delegable: true }] })).toThrow()
    const base = candidateFixture()
    const proof = { ...base, capability: work.key, scopeType: 'WORK', evaluatedPath: 'PROJECT_WORK', sources: ['SCOPED_ASSIGNMENT'], dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '3' }], remainingChecks: checks }
    const query = { capability: work.key, resourceType: 'WORK', resourceId: id, principalId: id }
    expect(decodeAuthorizationExplanation(proof, catalog, query).scopeId).toBe(id)
    expect(() => decodeAuthorizationExplanation({ ...proof, scopeId: '08961f23-9276-4ba7-88c0-9fab37c14f87' }, catalog, query)).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...proof, scopeType: 'PROJECT' }, catalog, query)).toThrow()
  })
  it('self rule acknowledgement remains baseline and retains current-rule validation without admin inheritance', () => {
    const base = candidateFixture(); const answer = { ...base, capability: 'server.rules.self.accept', evaluatedPath: 'SERVER_PARTICIPANT', scopeType: 'SERVER', dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '3' }], remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CURRENT_RULES_VERSION', 'CONFIRMATION_VERSION_AUDIT'] }
    expect(decodeChecked(answer, 'server.rules.self.accept', 'SERVER', id).sources).toEqual(['BASELINE'])
    expect(() => decodeChecked({ ...answer, sources: ['SYSTEM_ROLE'] }, 'server.rules.self.accept', 'SERVER', id)).toThrow()
    expect(() => decodeChecked({ ...answer, remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT'] }, 'server.rules.self.accept', 'SERVER', id)).toThrow()
  })
  it('initial application requires membership source without pretending candidate completes application gates', () => {
    const base = candidateFixture(); const answer = { ...base, capability: 'server.whitelist.apply', evaluatedPath: 'SERVER_APPLICATION', scopeType: 'SERVER', sources: ['MEMBERSHIP'], dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '3' }], remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CURRENT_RULES_VERSION', 'CONFIRMATION_VERSION_AUDIT'] }
    expect(decodeChecked(answer, 'server.whitelist.apply', 'SERVER', id).sources).toEqual(['MEMBERSHIP'])
    expect(decodeChecked({ ...answer, sources: ['VISITOR_ASSIGNMENT'] }, 'server.whitelist.apply', 'SERVER', id).sources).toEqual(['VISITOR_ASSIGNMENT'])
    expect(() => decodeChecked({ ...answer, sources: ['SYSTEM_ROLE'] }, 'server.whitelist.apply', 'SERVER', id)).toThrow()
    expect(() => decodeChecked({ ...answer, dependencies: base.dependencies }, 'server.whitelist.apply', 'SERVER', id)).toThrow()
  })
})
