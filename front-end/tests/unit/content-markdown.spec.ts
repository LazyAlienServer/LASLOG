import { afterEach, describe, expect, it, vi } from 'vitest'
import MarkdownIt from 'markdown-it'
import { markdownImageLayout, markdownLink, parseContentMarkdown, parseLayoutSelection, protectedImageUrl } from '../../app/utils/content-markdown'
import { subscribeWorkMedia } from '../../app/utils/work-markdown-media'

const work = '00000000-0000-0000-0000-000000000001'
const other = '00000000-0000-0000-0000-000000000002'
const file = (n: number, owner = work) => `/api/v1/works/${owner}/files/00000000-0000-0000-0000-${String(n).padStart(12, '0')}/content?disposition=inline`
const scope = { principal: other, workId: work }

afterEach(() => vi.unstubAllGlobals())

describe('retained Markdown', () => {
  it('retains ordered standard image nodes independently of caption metadata', () => {
    const layout = parseLayoutSelection(`![wide](${file(1)})\n![tall](${file(2)})`, work)!
    layout.caption = `Do not fetch ![not an image](${file(3, other)}) <img>`
    layout.images.reverse()
    const stored = markdownImageLayout(layout)
    const inlineImages = new MarkdownIt().parse(stored, {}).flatMap(token => token.children ?? []).filter(token => token.type === 'image')
    expect(inlineImages.map(token => token.attrGet('src'))).toEqual([file(2), file(1)])
    expect(parseLayoutSelection(stored, work)).toEqual(layout)
    expect(parseLayoutSelection(markdownImageLayout(layout, true), work)?.caption).toBe('')
  })

  it('blocks other work and arbitrary URL queries, schemes, hosts, and URL credentials', () => {
    for (const url of [file(1, other), `${file(1)}&variant=preview`, file(1).replace('inline', 'download'), `https://example.invalid${file(1)}`, `//example.invalid${file(1)}`, `${file(1)}#secret`, 'data:image/png,x', 'blob:https://example.invalid/x']) {
      expect(protectedImageUrl(url, work)).toBeNull()
    }
    expect(protectedImageUrl(file(1).split('?')[0]!, work)).toBe(file(1))
    for (const href of ['https://user:pass@example.invalid/', 'mailto:member@example.invalid', 'tel:123', 'javascript:alert(1)', '//example.invalid', '/works#bad%00id']) expect(markdownLink(href)).toBeNull()
  })

  it('allows only an exact project description image in retained Markdown and editing tools', () => {
    const path = `/api/v1/projects/${work}/media/description/${other}/content?disposition=inline`
    const markdown = (url: string) => `![title](${url})`
    expect(parseLayoutSelection(markdown(path), undefined, work)?.images[0]?.url).toBe(path)
    for (const url of [path.replace(work, other), path.replace('/description/', '/cover/'), `${path}&variant=thumbnail`, file(1), `https://example.invalid${path}`])
      expect(parseLayoutSelection(markdown(url), undefined, work)).toBeNull()
    expect(parseLayoutSelection(markdown(path), work)).toBeNull()
  })

  it('reserves explicit anchors first, reports invalid and duplicate IDs, and counts H1–3 only', () => {
    const { headings, warnings } = parseContentMarkdown('# Materials\n\n## Renamed {#materials}\n\n## Materials {#materials}\n\n### 材料清单 {#invalid:id}\n\n#### Excluded\n\n### `literal {#code}`')
    expect(headings.map(item => [item.id, item.text])).toEqual([
      ['materials-2', 'Materials'], ['materials', 'Renamed'], ['materials-3', 'Materials'], ['材料清单', '材料清单'], ['literal-code', 'literal {#code}'],
    ])
    expect(warnings).toEqual([{ line: 5, type: 'duplicate' }, { line: 7, type: 'invalid' }])
  })

  it('accepts draft references only in author operations, without converting them to URLs', () => {
    const source = `![local](laslog-draft-image:${other})`
    const selection = parseLayoutSelection(source)!
    expect(markdownImageLayout(selection)).toBe(source)
    expect(parseContentMarkdown(source, work).parts[0]).toMatchObject({ media: { images: [{ url: null, alt: 'local' }] } })
    expect(parseContentMarkdown(source, work, true).parts[0]).toMatchObject({ media: { images: [{ url: null, draftId: other }] } })
  })
})

it('deduplicates per identity, keeps four running and cancels queued and ready work after revocation', async () => {
  const pending: { url: string, signal: AbortSignal, settle: (result: Response) => void }[] = []
  vi.stubGlobal('fetch', vi.fn((url: string, { signal }: RequestInit) => {
    const { promise, resolve: settle, reject } = Promise.withResolvers<Response>()
    signal!.addEventListener('abort', () => reject(signal!.reason), { once: true })
    pending.push({ url, signal: signal!, settle })
    return promise
  }))
  const listeners = Array.from({ length: 7 }, () => vi.fn())
  const release = listeners.map((listener, index) => subscribeWorkMedia(scope, file(Math.max(1, index)), 'preview', listener))
  try {
    expect(pending.map(flight => flight.url)).toEqual([1, 2, 3, 4].map(id => file(id) + '&variant=preview'))
    const raster = Uint8Array.from(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAE0lEQVR4nGP8z8DAwMDAxMDAAAANHQEDasKb6QAAAABJRU5ErkJggg==', 'base64'))
    pending[0]!.settle(new Response(raster, { headers: { 'content-type': 'image/png' } }))
    await vi.waitFor(() => expect(pending).toHaveLength(5))
    expect(listeners[0]!.mock.lastCall).toEqual(listeners[1]!.mock.lastCall)
    expect(listeners[0]!.mock.lastCall?.[0].src).toMatch(/^blob:/)
    pending[1]!.settle(new Response(null, { status: 403 }))
    await vi.waitFor(() => expect(listeners.every(listener => listener.mock.lastCall?.[0].state === 'unavailable')).toBe(true))
    expect(pending.slice(2).every(flight => flight.signal.aborted)).toBe(true)
    expect(pending).toHaveLength(5)
  } finally { release.forEach(stop => stop()) }
})

it('does not interpret the same image ID as a reference to another document or kind', () => {
  const url = `/api/v1/projects/${work}/media/task/${other}/${work}/content?disposition=inline`
  const source = `![diagram](${url})`
  const owner = { projectId: work, purpose: 'task', documentId: other } as const
  expect(parseContentMarkdown(source, undefined, false, owner).parts[0]).toMatchObject({ media: { images: [{ url }] } })
  expect(parseContentMarkdown(source, undefined, false, { ...owner, documentId: work }).parts[0]).toMatchObject({ media: { images: [{ url: null }] } })
  expect(parseContentMarkdown(source, undefined, false, { ...owner, purpose: 'task-completion' }).parts[0]).toMatchObject({ media: { images: [{ url: null }] } })
})

it('offers explicit animated original access without making the original request itself', async () => {
  const url = `/api/v1/projects/${work}/media/description/${other}/content?disposition=inline`
  const request = vi.fn()
    .mockResolvedValueOnce(Response.json({ error: { code: 'ANIMATED_PREVIEW_UNAVAILABLE' } }, { status: 503 }))
    .mockResolvedValueOnce(new Response(null, { status: 422 }))
  vi.stubGlobal('fetch', request)
  const observer = vi.fn()
  const project = { principal: other, projectId: work, purpose: 'description' } as const
  const release = subscribeWorkMedia(project, url, 'preview', observer)
  try {
    await vi.waitFor(() => expect(observer).toHaveBeenCalledWith({ state: 'retryable', animated: true }))
    expect(request).toHaveBeenCalledTimes(1)
    expect(request.mock.calls[0]).toEqual([`${url}&variant=preview`, expect.objectContaining({ cache: 'no-store' })])
  } finally { release() }
  const unsupported = vi.fn()
  const stop = subscribeWorkMedia(project, url, 'preview', unsupported)
  try {
    await vi.waitFor(() => expect(unsupported).toHaveBeenCalledWith({ state: 'unavailable' }))
  } finally { stop() }
})

it('does not reuse an in-progress request after its last consumer leaves or across identities', async () => {
  const requests: AbortSignal[] = []
  vi.stubGlobal('fetch', vi.fn((_url: string, { signal }: RequestInit) => {
    const { promise, reject } = Promise.withResolvers<Response>()
    requests.push(signal!)
    signal!.addEventListener('abort', () => reject(signal!.reason), { once: true })
    return promise
  }))
  const notified = vi.fn()
  const first = subscribeWorkMedia(scope, file(1), 'preview', notified)
  const second = subscribeWorkMedia({ principal: work, workId: work }, file(1), 'preview', notified)
  first()
  const next = subscribeWorkMedia(scope, file(1), 'inline', notified)
  try {
    expect(requests).toHaveLength(3)
    expect(requests.map(signal => signal.aborted)).toEqual([true, false, false])
    expect(notified).not.toHaveBeenCalled()
  } finally { second(); next() }
})
