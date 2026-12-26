import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchOperationImpact } from '../../app/utils/operation-impact'
import type { ImpactSource } from '../../app/utils/operation-impact'
import { impactReading } from '../fixtures/operation-impact'

const scope = 'd3254809-8807-48df-b3be-8b849d233bc1'
const target = 'dd254809-8807-48df-b3be-8b849d233bc2'
const source: ImpactSource = { action: 'SERVER_BAN', scopeId: scope, targetId: target, versions: ['3'], intent: 'confidential reason' }
const fixture = () => impactReading('SERVER_BAN', scope, target, ['3'], [
  { code: 'REJECT_TARGET_APPLICATION', kind: 'CHANGE', count: 0 },
  { code: 'GAME_EXECUTION', kind: 'UNKNOWN' },
], '2026-12-26T12:00:00.001234Z')

function returnReading(body: unknown) {
  const fetch = vi.fn().mockImplementation(async () => new Response(JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json' },
  }))
  vi.stubGlobal('fetch', fetch)
  return fetch
}

afterEach(() => vi.unstubAllGlobals())

describe('operation impact reads', () => {
  it('uses a no-store exact target GET without the draft; separates known zero and unknown', async () => {
    const fetch = returnReading(fixture())
    const reading = await fetchOperationImpact(source)
    expect(fetch).toHaveBeenCalledWith(`/api/v1/servers/${scope}/bans/targets/${target}/impact`, expect.objectContaining({
      method: 'GET', cache: 'no-store', credentials: 'same-origin', body: undefined,
    }))
    expect(reading.items.map(({ kind, count }) => [kind, count])).toEqual([['CHANGE', 0], ['UNKNOWN', null]])
    expect(reading.recheckAt).toBe(Date.parse('2026-12-26T12:00:00.001Z'))
  })

  it.each(['other target', 'other action', 'hidden zero', 'duplicate effect'])('rejects %s rather than confirming it', async condition => {
    const body = fixture()
    const data = body.data
    if (condition === 'other target') data.targetId = scope
    if (condition === 'other action') data.action = 'SERVER_ARCHIVE'
    if (condition === 'hidden zero') data.effects[1]!.count = 0
    if (condition === 'duplicate effect') data.effects.push(data.effects[0]!)
    returnReading(body)
    await expect(fetchOperationImpact(source)).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})
