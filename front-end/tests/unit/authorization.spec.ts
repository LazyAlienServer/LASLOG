import { describe, expect, it } from 'vitest'
import { decodeAuthorizationCatalog, decodeAuthorizationExplanation } from '../../app/utils/authorization'
import { candidateFixture, catalogFixture } from '../fixtures/authorization'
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
    const decoded = decodeAuthorizationCatalog(value); expect(decoded.capabilities).toHaveLength(47); expect(decoded).not.toHaveProperty('allowed')
    expect(decodeAuthorizationExplanation({ ...candidateFixture(), targetSubject: 'private', token: 'private' })).not.toHaveProperty('token')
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
    const original = candidateFixture(); expect(decodeAuthorizationExplanation(original).dependencies[0]!.revision).toBe('9007199254740993')
    expect(() => decodeAuthorizationExplanation({ ...original, decision: 'ALLOWED' })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...original, allowed: true })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...original, sources: ['SYSTEM_ROLE'] })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...original, dependencies: [{ kind: 'PLATFORM', revision: 1 }, { kind: 'PROFILE', revision: '0' }] })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...original, decision: 'DENIED', reason: 'RESOURCE_ACCESS_NOT_ESTABLISHED', sources: [], scopeType: null, scopeId: null, dependencies: [...original.dependencies, { kind: 'RESOURCE', revision: '0' }] })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...original, remainingChecks: [] })).toThrow()
  })
  it('accepts only scoped or platform inherited server sources with a resource revision', () => {
    const base = candidateFixture(); const server = { ...base, capability: 'server.rules.manage', evaluatedPath: 'SERVER_ADMIN', scopeType: 'SERVER', dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '3' }], remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT'] }
    expect(decodeAuthorizationExplanation({ ...server, sources: ['SCOPED_ASSIGNMENT'] }).sources).toEqual(['SCOPED_ASSIGNMENT'])
    expect(decodeAuthorizationExplanation({ ...server, sources: ['SYSTEM_ROLE'] }).sources).toEqual(['SYSTEM_ROLE'])
    expect(() => decodeAuthorizationExplanation({ ...server, sources: ['VISITOR_ASSIGNMENT'] })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...server, sources: ['SYSTEM_ROLE'], dependencies: base.dependencies })).toThrow()
  })
  it('self rule acknowledgement remains baseline and retains current-rule validation without admin inheritance', () => {
    const base = candidateFixture(); const answer = { ...base, capability: 'server.rules.self.accept', evaluatedPath: 'SERVER_PARTICIPANT', scopeType: 'SERVER', dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '3' }], remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CURRENT_RULES_VERSION', 'CONFIRMATION_VERSION_AUDIT'] }
    expect(decodeAuthorizationExplanation(answer).sources).toEqual(['BASELINE'])
    expect(() => decodeAuthorizationExplanation({ ...answer, sources: ['SYSTEM_ROLE'] })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...answer, remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CONFIRMATION_VERSION_AUDIT'] })).toThrow()
  })
  it('initial application requires membership source without pretending candidate completes application gates', () => {
    const base = candidateFixture(); const answer = { ...base, capability: 'server.whitelist.apply', evaluatedPath: 'SERVER_APPLICATION', scopeType: 'SERVER', sources: ['MEMBERSHIP'], dependencies: [...base.dependencies, { kind: 'RESOURCE', revision: '3' }], remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_VALIDATION', 'CURRENT_RULES_VERSION', 'CONFIRMATION_VERSION_AUDIT'] }
    expect(decodeAuthorizationExplanation(answer).sources).toEqual(['MEMBERSHIP'])
    expect(decodeAuthorizationExplanation({ ...answer, sources: ['VISITOR_ASSIGNMENT'] }).sources).toEqual(['VISITOR_ASSIGNMENT'])
    expect(() => decodeAuthorizationExplanation({ ...answer, sources: ['SYSTEM_ROLE'] })).toThrow()
    expect(() => decodeAuthorizationExplanation({ ...answer, dependencies: base.dependencies })).toThrow()
  })
})
