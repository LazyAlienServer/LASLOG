import { afterEach, describe, expect, it, vi } from 'vitest'
import { storageResources, storageSummary } from '../../app/utils/storage-admin'

const slots = { active: 0, limit: 4, principalLimit: 2, completed: '0', failed: '0', bytes: '0', globalRejected: '0', principalRejected: '0' }
const volume = { observedAt: '2026-12-24T00:00:00Z', totalBytes: '8192', usableBytes: '4096', pendingFiles: '0', pendingBytes: '0' }
const summary = { ready: true, downloads: 0, downloadLimit: 32, upload: slots, ordinary: slots, preview: slots, derivatives: { queued: 0, processing: 0, failed: '0', files: null, bytes: null } }
const image = { ownerKind: 'PROJECT_MEDIA', contentKind: 'IMAGE', files: '1', bytes: '1024' }
const project = 'a3f13133-b3cf-4550-8f2a-a2a57bf2366a'
const row = { id: project, kind: 'PROJECT', title: 'Project', projectId: null, files: '0', bytes: '0', imageFiles: '0', imageBytes: '0' }
const filters = { kind: 'PROJECT', projectId: null, q: '', order: 'BYTES' } as const

afterEach(() => vi.unstubAllGlobals())

function respond(data: unknown) {
  vi.stubGlobal('fetch', vi.fn().mockResolvedValueOnce(Response.json({ data })))
}

describe('storage administration responses', () => {
  it('accepts eight distinct inventory buckets without turning project media into a resource', async () => {
    const originals = ['WORK', 'ANNOUNCEMENT', 'POLL', 'PROJECT_MEDIA'].flatMap(ownerKind => [
      { ...image, ownerKind },
      { ...image, ownerKind, contentKind: 'OTHER_OR_UNCLASSIFIED', bytes: '2048' },
    ])
    respond({ ...summary, volume: { ...volume, originals } })
    await expect(storageSummary()).resolves.toMatchObject({ volume: { originals } })

    respond({ items: [row], nextCursor: null })
    await expect(storageResources(filters, null)).resolves.toEqual({ items: [row], nextCursor: null })
  })

  it('distinguishes empty physical inventory from a missing sample', async () => {
    respond({ ...summary, volume: { ...volume, originals: [] } })
    await expect(storageSummary()).resolves.toMatchObject({ volume: { originals: [] } })
    respond({ ...summary, volume: null })
    await expect(storageSummary()).resolves.toMatchObject({ volume: null })
  })

  it.each([
    ['logical project as a physical owner', [{ ...image, ownerKind: 'PROJECT' }]],
    ['unknown content classification', [{ ...image, contentKind: 'VIDEO' }]],
    ['repeated owner and classification', [image, { ...image, files: '2' }]],
    ['more than eight buckets', Array.from({ length: 9 }, () => image)],
  ])('rejects %s in physical inventory', async (_label, originals) => {
    respond({ ...summary, volume: { ...volume, originals } })
    await expect(storageSummary()).rejects.toMatchObject({ kind: 'invalid-response' })
  })

  it.each([
    ['physical owner as a resource', { ...row, kind: 'PROJECT_MEDIA' }],
    ['project aggregate with a parent', { ...row, projectId: project }],
  ])('rejects %s in the authorized resource list', async (_label, item) => {
    respond({ items: [item], nextCursor: null })
    await expect(storageResources(filters, null)).rejects.toMatchObject({ kind: 'invalid-response' })
  })
})
