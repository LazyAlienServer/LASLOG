import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchServerQueue } from '../../app/utils/server-queues'
import { principalId, serverId } from '../fixtures/servers'
import { queueHolder, queuePage, queueRecord, serverQueueSummary } from '../fixtures/server-queues'
import { applicationId } from '../fixtures/whitelist-applications'

const filters = { serverId, principalId, q: '', state: '', kind: '', from: '', to: '' }
const foreign = 'fb254809-8807-48df-b3be-8b849d233bc7'

afterEach(() => vi.unstubAllGlobals())

describe('server queue projection', () => {
  it('does not pass through private contents on valid scoped summaries and records', async () => {
    const row = queueRecord(applicationId, 'SUBMITTED', { kind: 'INITIAL', statement: 'protected', person: { ...queueHolder, contact: 'protected' } })
    const fetcher = vi.fn().mockResolvedValueOnce(Response.json(queuePage([row])))
      .mockResolvedValueOnce(Response.json(queuePage([{ ...serverQueueSummary, internalAddress: 'private' }])))
    vi.stubGlobal('fetch', fetcher)
    const record = (await fetchServerQueue('applications', filters)).items[0]
    expect(record).not.toHaveProperty('statement')
    expect(record).not.toHaveProperty('person.contact')
    const summary = (await fetchServerQueue('summary', { ...filters, principalId: '' })).items[0]
    expect(summary).not.toHaveProperty('internalAddress')
  })

  it('fails closed on another server, a mismatched holder, a hidden person or missing renewal evidence', async () => {
    const initial = queueRecord(applicationId, 'SUBMITTED', { kind: 'INITIAL' })
    for (const row of [
      { ...initial, serverId: foreign },
      { ...initial, person: { ...queueHolder, principalId: foreign } },
      { ...initial, person: { ...queueHolder, kind: 'DELETED_USER' } },
      { ...initial, kind: 'RENEWAL', relatedId: null },
    ]) {
      vi.stubGlobal('fetch', vi.fn().mockResolvedValue(Response.json(queuePage([row]))))
      await expect(fetchServerQueue('applications', filters)).rejects.toMatchObject({ kind: 'invalid-response' })
    }
  })

  it('distinguishes infinite sources from absent or malformed expiry and invalid continuation', async () => {
    const group = { serverId, serverName: serverQueueSummary.name, principalId, person: queueHolder, sourceCount: 3, effectiveUntil: null }
    vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(Response.json(queuePage([group])))
      .mockResolvedValueOnce(Response.json(queuePage([{ ...group, effectiveUntil: 'sometime' }])))
      .mockResolvedValueOnce(Response.json(queuePage([group], '../unsafe'))))
    await expect(fetchServerQueue('entitlements', filters)).resolves.toMatchObject({ items: [{ sourceCount: 3, effectiveUntil: null }] })
    await expect(fetchServerQueue('entitlements', filters)).rejects.toMatchObject({ kind: 'invalid-response' })
    await expect(fetchServerQueue('entitlements', filters)).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})
