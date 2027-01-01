import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeEntitlementDetail, decodeGovernanceTarget, decodeGameExecutionStatus, endEntitlement, fetchEntitlementDetail, fetchEntitlementExecution, fetchGovernanceTarget, governanceReason, grantEntitlement } from '../../app/utils/entitlement-governance'
import { decodeOwnEntitlements } from '../../app/utils/whitelist-review'
import { directEntitlementFixture, governanceTargetFixture } from '../fixtures/entitlement-governance'
import { principalId, serverFixtureTime, serverId } from '../fixtures/servers'
import { applicationId } from '../fixtures/whitelist-applications'
import { entitlementId, reviewerId } from '../fixtures/whitelist-review'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})
describe('member entitlement governance contract', () => {
  it('validates independent direct source attribution and terminal evidence without copying authority fields', () => {
    const row = directEntitlementFixture(); expect(decodeEntitlementDetail({ ...row, allowed: true })).not.toHaveProperty('allowed')
    expect(decodeOwnEntitlements([row])[0]!.applicationId).toBeNull()
    expect(() => decodeEntitlementDetail({ ...row, applicationId })).toThrow()
    expect(() => decodeEntitlementDetail({ ...row, grant: { ...row.grant, selfGrant: true } })).toThrow()
    expect(() => decodeEntitlementDetail({ ...row, grant: null })).toThrow()
    expect(decodeEntitlementDetail(directEntitlementFixture('ADMINISTRATIVE_REMOVAL')).ending!.emailStatus).toBe('CHANNEL_UNAVAILABLE')
    const surrendered = directEntitlementFixture('VOLUNTARY_SURRENDER'); expect(() => decodeEntitlementDetail({ ...surrendered, ending: { ...surrendered.ending, actorPrincipalId: reviewerId } })).toThrow()
    expect(() => decodeEntitlementDetail({ ...row, ending: surrendered.ending })).toThrow()
  })
  it('requires bounded unique references, exact versions and coherent target states', () => {
    expect(decodeGovernanceTarget(governanceTargetFixture(true)).entitlements).toHaveLength(1)
    const row = directEntitlementFixture(); expect(() => decodeGovernanceTarget({ ...governanceTargetFixture(), entitlements: [row, row] })).toThrow()
    expect(() => decodeGovernanceTarget({ ...governanceTargetFixture(), serverRevision: 3 })).toThrow()
    expect(() => decodeGovernanceTarget({ ...governanceTargetFixture(), entitlements: [{ ...row, state: 'EXPIRED', endedAt: row.createdAt }] })).toThrow()
    expect(() => decodeEntitlementDetail(row, new Response('', { headers: { ETag: 'W/"v0"' } }))).toThrow()
  })
  it('uses own versus management detail routes and rejects swapped holder or server references', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json({ data: { ...governanceTargetFixture(), principalId: reviewerId } })).mockResolvedValueOnce(Response.json({ ...directEntitlementFixture(), serverId: reviewerId }, { headers: { ETag: '"v0"' } })); vi.stubGlobal('fetch', fetcher)
    await expect(fetchGovernanceTarget(serverId, principalId)).rejects.toMatchObject({ kind: 'invalid-response' })
    await expect(fetchEntitlementDetail(serverId, entitlementId, true)).rejects.toMatchObject({ kind: 'invalid-response' })
    expect(fetcher.mock.calls[1]![0]).toBe(`/api/v1/servers/${serverId}/entitlements/${entitlementId}/me`)
  })
  it('direct grant sends only normalized checked target/reason/expiry and exact server version with proof and key', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { entitlementId, repeated: false } })); vi.stubGlobal('fetch', fetcher)
    await grantEntitlement(serverId, governanceTargetFixture(), '  reason  ', '', 'direct-test-key')
    const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/entitlements`); expect(init.headers.get('If-Match')).toBe('"v3"'); expect(init.headers.get('Idempotency-Key')).toBe('direct-test-key'); expect(init.headers.get('X-CSRF-TOKEN')).toBe(proof.token); expect(JSON.parse(init.body)).toEqual({ principalId, reason: 'reason', expiresAt: null, confirmed: true })
  })
  it('pending or ineligible targets, invalid reasons and offset expiry send no command', async () => {
    vi.setSystemTime(serverFixtureTime)
    const fetcher = vi.fn(); vi.stubGlobal('fetch', fetcher)
    for (const checked of [{ ...governanceTargetFixture(), member: false }, { ...governanceTargetFixture(), pendingApplicationId: applicationId }, { ...governanceTargetFixture(), suspended: true }]) await expect(grantEntitlement(serverId, checked, 'reason', '', 'direct-test-key')).rejects.toThrow()
    for (const reason of ['', 'bad\ntext', 'a'.repeat(513)]) expect(() => governanceReason(reason)).toThrow()
    await expect(grantEntitlement(serverId, governanceTargetFixture(), 'reason', '2027-01-01T00:00:00+08:00', 'direct-test-key')).rejects.toThrow(); expect(fetcher).not.toHaveBeenCalled()
  })
  it('removal and own surrender use entitlement versions and distinct strict bodies without password claims', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: directEntitlementFixture('ADMINISTRATIVE_REMOVAL') })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: directEntitlementFixture('VOLUNTARY_SURRENDER') })); vi.stubGlobal('fetch', fetcher)
    await endEntitlement(directEntitlementFixture(), 'remove', 'correction'); await endEntitlement(directEntitlementFixture(), 'surrender')
    expect(JSON.parse(fetcher.mock.calls[1]![1].body)).toEqual({ reason: 'correction', confirmed: true }); expect(fetcher.mock.calls[1]![1].headers.get('If-Match')).toBe('"v0"'); expect(JSON.parse(fetcher.mock.calls[3]![1].body)).toEqual({ confirmed: true })
  })
  it('password refusal and state conflict never retry or synthesize a successful ending', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } }, { status: 403 })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'STATE_CONFLICT' } }, { status: 409 })); vi.stubGlobal('fetch', fetcher)
    await expect(endEntitlement(directEntitlementFixture(), 'remove', 'reason')).rejects.toMatchObject({ code: 'RECENT_AUTHENTICATION_REQUIRED' }); await expect(endEntitlement(directEntitlementFixture(), 'surrender')).rejects.toMatchObject({ code: 'STATE_CONFLICT' }); expect(fetcher).toHaveBeenCalledTimes(4)
  })
  it('does not accept a successful ending response for a different holder', async () => {
    const row = directEntitlementFixture('ADMINISTRATIVE_REMOVAL'); const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { ...row, principalId: entitlementId } })); vi.stubGlobal('fetch', fetcher)
    await expect(endEntitlement(directEntitlementFixture(), 'remove', 'reason')).rejects.toMatchObject({ kind: 'invalid-response' })
  })
  it('keeps committed 202 ending distinct from completed execution and rejects contradictory headers', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: directEntitlementFixture('VOLUNTARY_SURRENDER') }, { status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' } })).mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: directEntitlementFixture('VOLUNTARY_SURRENDER') }, { status: 202, headers: { 'X-Game-Execution': 'APPLIED' } })); vi.stubGlobal('fetch', fetcher)
    expect((await endEntitlement(directEntitlementFixture(), 'surrender')).executionState).toBe('ENFORCEMENT_PENDING')
    await expect(endEntitlement(directEntitlementFixture(), 'surrender')).rejects.toMatchObject({ kind: 'invalid-response' }); expect(fetcher).toHaveBeenCalledTimes(4)
  })
  it('reads execution through the exact own route without repeating the ending command', async () => {
    const fetcher = vi.fn().mockResolvedValue(Response.json({ data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' } })); vi.stubGlobal('fetch', fetcher)
    expect((await fetchEntitlementExecution(serverId, entitlementId, true)).state).toBe('APPLIED'); expect(fetcher.mock.calls[0]![0]).toBe(`/api/v1/servers/${serverId}/entitlements/${entitlementId}/execution/me`); expect(fetcher.mock.calls[0]![1].method).toBe('GET'); expect(fetcher).toHaveBeenCalledTimes(1)
  })
  it('refuses an applied label with outstanding or malformed execution counts', () => {
    for (const pending of ['1', 0, '-1', '9223372036854775808']) expect(() => decodeGameExecutionStatus({ state: 'APPLIED', pendingCommands: pending, appliedCommands: '1' })).toThrow()
    expect(() => decodeGameExecutionStatus({ state: 'NOT_REQUIRED', pendingCommands: '0', appliedCommands: '1' })).toThrow()
  })
})
