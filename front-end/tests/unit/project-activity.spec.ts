import { describe, expect, it, vi } from 'vitest'
import { decodeActivityItem, decodeProjectActivity, fetchProjectPost } from '../../app/utils/project-activity'

const id = '019a0000-0000-7000-8000-000000000041'
const occurredAt = '2026-11-14T12:00:00Z'
const state = { count: '9', likedByMe: true, canLike: true, canSeePeople: true }
const post = { id, occurredAt, type: 'POST', body: '现在的工作', imageIds: [], etag: `"post-${id}-12"`, likes: state, canEdit: true, canRemove: true, canPin: false }
const page = { pinned: post, items: [], canPost: true, readOnly: false, nextCursor: null }

describe('authoritative project activity projection', () => {
  it('keeps the pinned item out of the time-ordered page and filters the correct source', () => {
    expect(decodeProjectActivity(page, 'POST').pinned?.etag).toBe(post.etag)
    expect(() => decodeProjectActivity({ ...page, items: [post] }, 'ALL')).toThrow()
    expect(() => decodeProjectActivity(page, 'WORK')).toThrow()
  })

  it('preserves canonical post text under the server Unicode contract', () => {
    for (const body of ['\u00a0', '\u2007\u202f', '\ufeff', '🙂\n内容', '🙂'.repeat(2000)]) {
      expect(decodeActivityItem({ ...post, body })).toMatchObject({ body })
    }
    for (const body of ['', '\u2003\n\u3000', '\u2003content', 'a\rb', 'a\u0085b', '\ud800', '🙂'.repeat(2001)]) {
      expect(() => decodeActivityItem({ ...post, body })).toThrow()
    }
  })

  it('requests versioned detail and retains only the canonical edit token for commands', async () => {
    const project = '019a0000-0000-7000-8000-000000000040'
    const validator = `"${'a'.repeat(64)}"`
    const response = (etag: string) => new Response(JSON.stringify({ data: post }), {
      headers: { 'Content-Type': 'application/json', ETag: etag },
    })
    const fetch = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(response(validator))
      .mockResolvedValueOnce(response(post.etag))
      .mockResolvedValueOnce(response(`W/${validator}`))
    try {
      await expect(fetchProjectPost(project, id)).resolves.toMatchObject({ etag: post.etag })
      expect(fetch).toHaveBeenCalledWith(`/api/v1/projects/${project}/posts/${id}?representation=versioned`, expect.anything())
      await expect(fetchProjectPost(project, id)).rejects.toMatchObject({ kind: 'invalid-response' })
      await expect(fetchProjectPost(project, id)).rejects.toMatchObject({ kind: 'invalid-response' })
    }
    finally {
      fetch.mockRestore()
    }
  })

  it('rejects borrowed edit tags and event reaction controls', () => {
    expect(() => decodeActivityItem({ ...post, etag: '"post-019a0000-0000-7000-8000-000000000042-12"' })).toThrow()
    const event = { id, occurredAt, type: 'EVENT', event: 'PROJECT_COMPLETED' }
    expect(decodeActivityItem(event)).not.toHaveProperty('likes')
    expect(() => decodeActivityItem({ ...event, likes: state })).toThrow()
  })

  it('preserves author image order and rejects ambiguous attachment projections', () => {
    const a = '019a0000-0000-7000-8000-000000000042'
    const b = '019a0000-0000-7000-8000-000000000043'
    expect(decodeActivityItem({ ...post, imageIds: [b, a] })).toMatchObject({ imageIds: [b, a] })
    for (const imageIds of [[a, a], [null], [a, 'https://example.invalid/image']]) {
      expect(() => decodeActivityItem({ ...post, imageIds })).toThrow()
    }
  })

  it('does not display a positive personal reaction with zero current likes', () => {
    expect(() => decodeActivityItem({ ...post, likes: { ...state, count: '0' } })).toThrow()
    expect(decodeActivityItem({ id, occurredAt, type: 'WORK', title: 'Piece', likes: { ...state, canLike: false } }))
      .toMatchObject({ id, likes: { likedByMe: true, canLike: false, count: '9' } })
  })
})
