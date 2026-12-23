import { afterEach, describe, expect, it, vi } from 'vitest'
import { acceptServerRules, decodeAvailableServers, decodeRuleAcceptance, decodeServerAccess, inspectServerRules, serverAccessLabel } from '../../app/utils/server-rules'
import { decodeServerDetail } from '../../app/utils/servers'
import { safeReturnTo } from '../../app/utils/navigation'
import { acceptanceFixture, accessFixture, availableFixture, previewFixture, rulesId } from '../fixtures/server-rules'
import { serverId } from '../fixtures/servers'
const proof = { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' }
afterEach(() => vi.unstubAllGlobals())
describe('personal access is an observation, not a second admission policy', () => {
  it('uses server time and exact expiry boundaries, including the last day', () => {
    const result = decodeServerAccess(accessFixture())
    const observed = Date.parse(result.observedAt)
    const render = (seconds: number) => serverAccessLabel(result.items[0]!.status, new Date(observed + seconds * 1000).toISOString(), observed)
    expect(render(30 * 86400)).toEqual({ text: '剩余 30 天', tone: 'info' })
    expect(render(7 * 86400 + 1)).toEqual({ text: '剩余 8 天', tone: 'info' })
    expect(render(7 * 86400)).toEqual({ text: '剩余 7 天', tone: 'warning' })
    expect(render(86401)).toEqual({ text: '剩余 2 天', tone: 'warning' })
    expect(render(86400)).toEqual({ text: '即将到期', tone: 'danger' })
    expect(render(0).text).toBe('请刷新状态')
    expect(serverAccessLabel('ACTIVE', null, observed)).toEqual({ text: '正常', tone: 'positive' })
    expect(serverAccessLabel('RENEWING', null, observed)).toEqual({ text: '续期中', tone: 'pending' })
  })

  it('rejects malformed access facts instead of inventing normal access or an open intake', () => {
    const data = accessFixture()
    for (const patch of [{ sourceCount: 0 }, { status: 'ALLOW' }, { status: 'ACTIVE', supportedUntil: null, sourceCount: 0 },
      { status: 'RENEWING', renewal: true }, { status: 'COOLDOWN' }, { supportedUntil: null }, { rulesPublished: false, rulesAccepted: true }]) {
      expect(() => decodeServerAccess({ ...data, items: [{ ...data.items[0], ...patch }] })).toThrow()
    }
  })
})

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
