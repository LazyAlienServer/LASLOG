import { afterEach, describe, expect, it, vi } from 'vitest'
import { acceptServerRules, decodeAvailableServers, decodeRuleAcceptance, inspectServerRules } from '../../app/utils/server-rules'
import { decodeServerDetail } from '../../app/utils/servers'
import { safeReturnTo } from '../../app/utils/navigation'
import { acceptanceFixture, availableFixture, previewFixture, rulesId } from '../fixtures/server-rules'
import { serverId } from '../fixtures/servers'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => vi.unstubAllGlobals())
describe('participant rule acknowledgement is not authority', () => {
  it('decodes bounded participant presentation without a synthetic grant', () => {
    expect(decodeAvailableServers({ ...availableFixture(), allowed: true })).not.toHaveProperty('allowed')
    expect(() => decodeAvailableServers({ ...availableFixture(), items: [...availableFixture().items, ...availableFixture().items] })).toThrow()
    expect(() => decodeAvailableServers({ ...availableFixture(), qualificationOwnerAvailable: 'false' })).toThrow()
    expect(safeReturnTo('/server-rules')).toBe('/server-rules')
  })
  it('keeps no publication distinct from unaccepted or originally accepted exact rules', () => {
    expect(decodeRuleAcceptance({ serverId, rulesId: null, rulesVersion: '0', acceptedAt: null }).rulesId).toBeNull()
    expect(decodeRuleAcceptance(acceptanceFixture()).acceptedAt).toBeNull()
    expect(decodeRuleAcceptance(acceptanceFixture('2026-10-14T00:00:00Z')).rulesId).toBe(rulesId)
    expect(() => decodeRuleAcceptance({ ...acceptanceFixture(), rulesId: null })).toThrow()
    expect(() => decodeRuleAcceptance({ serverId, rulesId: null, rulesVersion: '0', acceptedAt: '2026-10-14T00:00:00Z' })).toThrow()
    expect(() => decodeRuleAcceptance({ ...acceptanceFixture(), rulesVersion: 1 })).toThrow()
  })
  it('refuses mismatched preview and current-ack versions or ETags during read inspection', async () => {
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(previewFixture(), { headers: { ETag: '"v3"' } })).mockResolvedValueOnce(Response.json({ data: { ...acceptanceFixture(), rulesVersion: '2' } }))
    vi.stubGlobal('fetch', fetcher); await expect(inspectServerRules(serverId)).rejects.toThrow(); expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('sends exact checked rules/server If-Match and confirmation, without another principal or password', async () => {
    const checked = { preview: decodeServerDetail(previewFixture()), acceptance: decodeRuleAcceptance(acceptanceFixture()) }
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: acceptanceFixture('2026-10-14T00:00:00Z') }))
    vi.stubGlobal('fetch', fetcher); await acceptServerRules(checked)
    const [url, init] = fetcher.mock.calls[1]!; expect(url).toBe(`/api/v1/servers/${serverId}/rule-acceptance`); expect(init.method).toBe('POST'); expect(init.headers.get('If-Match')).toBe('"v3"'); expect(JSON.parse(init.body)).toEqual({ rulesId, rulesVersion: '1', confirmed: true }); expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('never retries stale confirmation or accepts an acknowledgement for a different body', async () => {
    const checked = { preview: decodeServerDetail(previewFixture()), acceptance: decodeRuleAcceptance(acceptanceFixture()) }
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ error: { code: 'VERSION_CONFLICT' } }, { status: 412 }))
    vi.stubGlobal('fetch', fetcher); await expect(acceptServerRules(checked)).rejects.toMatchObject({ code: 'VERSION_CONFLICT' }); expect(fetcher).toHaveBeenCalledTimes(2)
    fetcher.mockResolvedValueOnce(Response.json(proof)).mockResolvedValueOnce(Response.json({ data: { ...acceptanceFixture('2026-10-14T00:00:00Z'), rulesId: serverId } }))
    await expect(acceptServerRules(checked)).rejects.toMatchObject({ kind: 'invalid-response' }); expect(fetcher).toHaveBeenCalledTimes(4)
  })
})
