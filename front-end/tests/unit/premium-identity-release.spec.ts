import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchPremiumIdentity, fetchPremiumReleaseByKey, fetchPremiumReleaseStatus, releasePremiumIdentity } from '../../app/utils/premium-identity-release'

const identityUuid = '019a0000-0000-7000-8000-000000000021'
const linkRef = '019a0000-0000-7000-8000-000000000022'
const operationRef = '019a0000-0000-7000-8000-000000000023'
const newerLink = '019a0000-0000-7000-8000-000000000024'
const checked = { identityUuid, linkRef, linkedAt: '2026-11-12T09:00:00.123456Z', revision: '9007199254740993' }
const command = { checked, key: 'original-command-key' }
const released = { operationRef, identityUuid, linkRef, state: 'RELEASED', mode: 'PREMIUM', revision: '9007199254740994', releasedAt: '2026-11-14T12:00:00Z' }
const status = { ...released, execution: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' }, physical: { state: 'UNKNOWN' } }

function reply(data: unknown, init?: ResponseInit) {
  const fetcher = vi.fn(async () => Response.json({ data }, init))
  vi.stubGlobal('fetch', fetcher)
  return fetcher
}

afterEach(() => vi.unstubAllGlobals())

describe('self-owned Premium binding management', () => {
  it('cannot accept a newer binding of the same official identity or an imprecise revision', async () => {
    const row = { ...checked, mode: 'PREMIUM', defaultDisplay: true } as const
    const detail = { ...checked, state: 'ACTIVE', mode: 'PREMIUM' }
    reply(detail)
    await expect(fetchPremiumIdentity(row)).resolves.toEqual(checked)
    reply({ ...detail, linkRef: newerLink })
    await expect(fetchPremiumIdentity(row)).rejects.toMatchObject({ kind: 'invalid-response' })
    reply({ ...detail, revision: 9007199254740992 })
    await expect(fetchPremiumIdentity(row)).rejects.toMatchObject({ kind: 'invalid-response' })
  })

  it('requires a coherent execution header and the exact result version before treating POST as a receipt', async () => {
    const proof = { headerName: 'X-CSRF-TOKEN', token: 'fixture-proof' }
    const fetcher = reply({ ...released, repeated: false }, { status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' } })
    await expect(releasePremiumIdentity(command, proof)).resolves.toMatchObject({ revision: '9007199254740994', executionState: 'ENFORCEMENT_PENDING' })
    expect(fetcher).toHaveBeenCalledExactlyOnceWith(`/api/v1/me/minecraft/premium-identities/${linkRef}/release`, expect.objectContaining({
      method: 'POST', body: '{"confirmed":true,"expectedRevision":"9007199254740993"}',
    }))
    reply({ ...released, repeated: false })
    await expect(releasePremiumIdentity(command, proof)).rejects.toMatchObject({ kind: 'invalid-response' })
    reply({ ...released, repeated: false, revision: '9007199254740995' }, { headers: { 'X-Game-Execution': 'APPLIED' } })
    await expect(releasePremiumIdentity(command, proof)).rejects.toMatchObject({ kind: 'invalid-response' })
  })

  it('only reads the original fact and never infers physical closure from applied execution', async () => {
    reply(status)
    await expect(fetchPremiumReleaseByKey(command)).resolves.toMatchObject({ physical: { state: 'UNKNOWN' } })
    reply({ ...status, linkRef: newerLink })
    await expect(fetchPremiumReleaseByKey(command)).rejects.toMatchObject({ kind: 'invalid-response' })
    reply({ ...status, operationRef: newerLink })
    await expect(fetchPremiumReleaseStatus(released)).rejects.toMatchObject({ kind: 'invalid-response' })
    reply({ ...status, physical: { state: 'NOT_REQUIRED' } })
    await expect(fetchPremiumReleaseStatus(released)).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})
