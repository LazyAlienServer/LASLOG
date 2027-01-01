import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { decodeCooldown, decodeExtensions, endCooldown, extendEntitlement, fetchCooldown, fetchExtensions } from '../../app/utils/extension-cooldown'
import { cooldownFixture, extensionFixture, extensionId, finiteEntitlementFixture } from '../fixtures/extension-cooldown'
import { principalId, serverFixtureTime, serverId } from '../fixtures/servers'
import { entitlementId, reviewerId } from '../fixtures/whitelist-review'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }

beforeEach(() => vi.setSystemTime(serverFixtureTime))
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})
describe('direct extension and exact cooldown governance transport', () => {
  it('decodes immutable extension facts, strips unrelated authority and rejects duplicate or shortening history', () => {
    const row = extensionFixture(); expect(decodeExtensions([{ ...row, allowed: true }])[0]).not.toHaveProperty('allowed'); expect(() => decodeExtensions([row, row])).toThrow(); expect(() => decodeExtensions([{ ...row, expiresAt: row.previousExpiresAt }])).toThrow(); expect(() => decodeExtensions([{ ...row, reason: 'line\nbreak' }])).toThrow(); expect(() => decodeExtensions([{ ...row, revision: 1 }])).toThrow()
  })
  it('sends checked entitlement version and null indefinite expiry without password or authority claims', async () => {
    const checked = finiteEntitlementFixture(); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { ...checked, revision: '1', expiresAt: null } })); vi.stubGlobal('fetch', fetcher); await extendEntitlement(checked, null, ' indefinite ')
    const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/entitlements/${entitlementId}/extend`); expect(init.headers.get('If-Match')).toBe('"v0"'); expect(JSON.parse(init.body)).toEqual({ expiresAt: null, reason: 'indefinite', confirmed: true }); expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('rejects terminal, indefinite, due and nonlater extension commands before network requests', async () => {
    const checked = finiteEntitlementFixture(); const fetcher = vi.fn(); vi.stubGlobal('fetch', fetcher)
    await expect(extendEntitlement(checked, checked.expiresAt, 'reason')).rejects.toThrow()
    await expect(extendEntitlement({ ...checked, expiresAt: null }, null, 'reason')).rejects.toThrow()
    await expect(extendEntitlement({ ...checked, state: 'EXPIRED' }, null, 'reason')).rejects.toThrow()
    await expect(extendEntitlement({ ...checked, expiresAt: serverFixtureTime }, null, 'reason')).rejects.toThrow()
    await expect(extendEntitlement({ ...checked, expiresAt: '2020-01-01T00:00:00Z' }, null, 'reason')).rejects.toThrow()
    expect(fetcher).not.toHaveBeenCalled()
  })
  it('accepts canonical equivalent microsecond expiry without accepting a different revision or holder', async () => {
    const checked = finiteEntitlementFixture(); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { ...checked, revision: '1', expiresAt: '2027-02-01T00:00:00Z' } })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { ...checked, principalId: reviewerId, revision: '1', expiresAt: null } })); vi.stubGlobal('fetch', fetcher)
    await expect(extendEntitlement(checked, '2027-02-01T00:00:00.000000Z', 'reason')).resolves.toMatchObject({ revision: '1' }); await expect(extendEntitlement(checked, null, 'reason')).rejects.toMatchObject({ kind: 'invalid-response' })
  })
  it('validates bounded exact cooldown union, source duration, unique sources, server revision and digest', () => {
    const checked = cooldownFixture(); expect(decodeCooldown({ ...checked, allowed: true })).not.toHaveProperty('allowed'); expect(() => decodeCooldown({ ...checked, sources: [...checked.sources, ...checked.sources] })).toThrow(); expect(() => decodeCooldown({ ...checked, impactDigest: 'bad' })).toThrow(); expect(() => decodeCooldown({ ...checked, serverRevision: 3 })).toThrow(); expect(() => decodeCooldown({ ...checked, sources: [{ ...checked.sources[0], cooldownUntil: checked.sources[0]!.endedAt }] })).toThrow(); expect(decodeCooldown({ ...checked, sources: [], cooldownUntil: null }).sources).toEqual([])
  })
  it('cooldown end binds checked exact digest, server If-Match and reason with fresh proof', async () => {
    const checked = cooldownFixture(); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { overrideId: extensionId, endedSources: 1 } })); vi.stubGlobal('fetch', fetcher); await endCooldown(checked, 'reason'); const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/admin/servers/${serverId}/cooldowns/targets/${principalId}/end`); expect(init.headers.get('If-Match')).toBe('"v3"'); expect(JSON.parse(init.body)).toEqual({ reason: 'reason', confirmed: true, expectedImpactDigest: checked.impactDigest })
  })
  it('expired or empty snapshots cannot waive sources, and password refusal never retries', async () => {
    const checked = cooldownFixture(); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } }, { status: 403 })); vi.stubGlobal('fetch', fetcher); await expect(endCooldown({ ...checked, sources: [] }, 'reason')).rejects.toThrow(); await expect(endCooldown({ ...checked, sources: [{ ...checked.sources[0]!, cooldownUntil: '2020-01-01T00:00:00Z' }] }, 'reason')).rejects.toThrow(); await expect(endCooldown(checked, 'reason')).rejects.toMatchObject({ code: 'RECENT_AUTHENTICATION_REQUIRED' }); expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('known target and own-history routes reject mismatched identity without introducing command replay', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ data: { ...cooldownFixture(), principalId: reviewerId } })).mockResolvedValueOnce(Response.json({ data: [extensionFixture()] })); vi.stubGlobal('fetch', fetcher); await expect(fetchCooldown(serverId, principalId)).rejects.toMatchObject({ kind: 'invalid-response' }); await expect(fetchExtensions(serverId, entitlementId, true)).resolves.toHaveLength(1); expect(fetcher.mock.calls[1]![0]).toBe(`/api/v1/servers/${serverId}/entitlements/${entitlementId}/extensions/me`)
  })
})
