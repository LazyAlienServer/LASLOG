import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchActivityOnline, fetchActivityOverview, fetchActivityParticipation } from '../../app/utils/minecraft-activity'
import { principalId, serverId } from '../fixtures/servers'

const signal = new AbortController().signal
const at = '2026-10-01T00:00:00Z'
const population = { status: 'COMPLETE', count: 1, observedAt: at }

function respond(data: unknown) {
  const fetcher = vi.fn(async () => Response.json({ data }))
  vi.stubGlobal('fetch', fetcher)
  return fetcher
}

afterEach(() => vi.unstubAllGlobals())

describe('Minecraft activity API', () => {
  it('allows legacy missing role counts without converting them to zero or people counts', async () => {
    const fetcher = respond({
      overall: { ...population, roleCount: 2 },
      servers: [{ serverId, name: '旧服', population }],
    })
    await expect(fetchActivityOverview(signal, 6)).resolves.toMatchObject({
      overall: { count: 1, roleCount: 2 }, servers: [{ population: { count: 1, roleCount: null } }],
    })
    expect(fetcher).toHaveBeenCalledWith('/api/v1/minecraft/activity/overview?limit=6', expect.objectContaining({ method: 'GET' }))
  })

  it('preserves additive role-count zero but rejects an invalid fractional count', async () => {
    respond({ overall: { ...population, count: 0, roleCount: 0 }, servers: [] })
    await expect(fetchActivityOverview(signal)).resolves.toMatchObject({ overall: { count: 0, roleCount: 0 } })
    respond({ overall: { ...population, roleCount: 1.5 }, servers: [] })
    await expect(fetchActivityOverview(signal)).rejects.toMatchObject({ kind: 'invalid-response' })
  })

  it('keeps separate characters that share a local profile, and round-trips an opaque continuation', async () => {
    const items = ['First_Character', 'Second_Character'].map(gameName => ({
      gameName, displayName: 'Same player', profileId: principalId, relationship: 'MEMBER', hasAvatar: true,
      remoteUuid: 'not-allowed', networkIdentifier: 'also-not-allowed',
    }))
    const cursor = 'opaque:/+=='
    const fetcher = respond({ status: 'PARTIAL', observedAt: at, items, nextCursor: cursor })
    const data = await fetchActivityOnline(serverId, cursor, signal)
    expect(data.items).toEqual(items.map(({ gameName, displayName, profileId, relationship, hasAvatar }) => ({
      gameName, displayName, profileId, relationship, hasAvatar,
    })))
    expect(data.nextCursor).toBe(cursor)
    expect(fetcher).toHaveBeenCalledWith(`/api/v1/minecraft/activity/online?serverId=${serverId}&cursor=${encodeURIComponent(cursor)}`, expect.anything())
  })

  it('fails closed on invalid roster items or a response exceeding one page', async () => {
    const anonymous = { gameName: null, displayName: null, profileId: null, relationship: null, hasAvatar: false }
    const data = { status: 'COMPLETE', observedAt: null, items: [anonymous], nextCursor: null }
    respond(data)
    await expect(fetchActivityOnline('all', null, signal)).resolves.toEqual(data)
    respond({ ...data, items: [{ ...anonymous, profileId: '../private' }] })
    await expect(fetchActivityOnline('all', null, signal)).rejects.toMatchObject({ kind: 'invalid-response' })
    respond({ ...data, items: Array.from({ length: 21 }, () => anonymous) })
    await expect(fetchActivityOnline('all', null, signal)).rejects.toMatchObject({ kind: 'invalid-response' })
  })

  it('distinguishes valid zero participation from negative or missing metrics', async () => {
    const empty = { today: 0, week: 0, month: 0, participants: 0, seconds: 0 }
    const fetcher = respond(empty)
    await expect(fetchActivityParticipation(serverId, signal)).resolves.toEqual(empty)
    expect(fetcher).toHaveBeenCalledWith(`/api/v1/minecraft/activity/participation?serverId=${serverId}`, expect.anything())
    respond({ ...empty, seconds: -1 })
    await expect(fetchActivityParticipation('all', signal)).rejects.toMatchObject({ kind: 'invalid-response' })
    respond({ ...empty, month: undefined })
    await expect(fetchActivityParticipation('all', signal)).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})
