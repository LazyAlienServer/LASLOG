import { afterEach, describe, expect, it, vi } from 'vitest'
import { decodeApplicationDetail, decodeOwnApplications, submitApplication, withdrawApplication } from '../../app/utils/whitelist-applications'
import { decodeServerDetail } from '../../app/utils/servers'
import { decodeRuleAcceptance } from '../../app/utils/server-rules'
import { applicationFixture, applicationId, applicationsFixture, checkedApplicationRules } from '../fixtures/whitelist-applications'
import { rulesId } from '../fixtures/server-rules'
import { serverId } from '../fixtures/servers'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
function checked() { const value = checkedApplicationRules(); return { preview: decodeServerDetail(value.preview), acceptance: decodeRuleAcceptance(value.acceptance) } }
afterEach(() => vi.unstubAllGlobals())
describe('initial own whitelist application contract', () => {
  it('keeps pending, terminal and cooldown states separate without fabricated authority', () => {
    expect(decodeOwnApplications({ ...applicationsFixture(true), allowed: true })).not.toHaveProperty('allowed')
    expect(() => decodeOwnApplications({ ...applicationsFixture(true), pendingApplicationId: null })).toThrow()
    expect(() => decodeApplicationDetail({ ...applicationFixture('CLOSED'), endReason: 'VOLUNTARY_WITHDRAWAL' })).toThrow()
    expect(() => decodeApplicationDetail({ ...applicationFixture(), endedAt: '2026-10-14T01:00:00Z' })).toThrow()
  })
  it('requires a strong exact textual application revision and canonical bounded statement', () => {
    expect(decodeApplicationDetail(applicationFixture(), new Response('', { headers: { ETag: '"v0"' } })).revision).toBe('0')
    expect(() => decodeApplicationDetail(applicationFixture(), new Response('', { headers: { ETag: '"v1"' } }))).toThrow()
    expect(() => decodeApplicationDetail({ ...applicationFixture(), statement: 'x'.repeat(2001) })).toThrow()
    expect(() => decodeApplicationDetail({ ...applicationFixture(), statement: '\uD800' })).toThrow()
    expect(() => decodeApplicationDetail({ ...applicationFixture(), revision: 0 })).toThrow()
  })
  it('binds submit to current rules, explicit own confirmation, server version and one request key', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { applicationId, repeated: false } })); vi.stubGlobal('fetch', fetcher)
    await submitApplication(checked(), decodeOwnApplications(applicationsFixture()), '  reason\r\nline  ', 'application-unit-key')
    const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/applications`); expect(init.headers.get('If-Match')).toBe('"v3"'); expect(init.headers.get('Idempotency-Key')).toBe('application-unit-key'); expect(JSON.parse(init.body)).toEqual({ statement: 'reason\nline', rulesId, rulesVersion: '1', confirmed: true }); expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('refuses paused, pending, cooldown and mismatched-rule drafts before issuing any request', async () => {
    const fetcher = vi.fn(); vi.stubGlobal('fetch', fetcher)
    for (const change of [{ intake: 'PAUSED' }, { pendingApplicationId: applicationId }, { cooldownUntil: '2027-01-01T00:00:00Z' }, { serverRevision: '4' }, { rulesVersion: '2' }]) await expect(submitApplication(checked(), decodeOwnApplications({ ...applicationsFixture(), ...change }), 'reason', 'blocked-unit-key')).rejects.toThrow()
    expect(fetcher).not.toHaveBeenCalled()
  })
  it('withdrawal uses checked application version and preserves original terminal response', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: applicationFixture('WITHDRAWN') })); vi.stubGlobal('fetch', fetcher)
    expect((await withdrawApplication(decodeApplicationDetail(applicationFixture()))).endedAt).toBe('2026-10-14T01:00:00Z')
    const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/applications/${applicationId}/withdraw`); expect(init.headers.get('If-Match')).toBe('"v0"'); expect(JSON.parse(init.body)).toEqual({ confirmed: true })
  })
  it('conflicting submission sends once and keeps a domain-specific paused refusal rather than inventing permission', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'APPLICATION_INTAKE_PAUSED' } }, { status: 409 })); vi.stubGlobal('fetch', fetcher)
    await expect(submitApplication(checked(), decodeOwnApplications(applicationsFixture()), 'reason', 'paused-unit-key')).rejects.toMatchObject({ code: 'APPLICATION_INTAKE_PAUSED' }); expect(fetcher).toHaveBeenCalledTimes(2)
  })
})
