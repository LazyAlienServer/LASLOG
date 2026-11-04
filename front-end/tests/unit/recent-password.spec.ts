import { describe, expect, it, vi } from 'vitest'
import { decodeRecentPassword, fetchRecentPassword } from '../../app/utils/recent-password'

describe('own-session password evidence view', () => {
  it('does not infer recent authentication from login or a missing deadline', () => {
    expect(decodeRecentPassword({ recent: false, authTime: null, expiresAt: null })).toEqual({ recent: false, authTime: null, expiresAt: null })
    expect(() => decodeRecentPassword({ authenticated: true })).toThrow()
    expect(() => decodeRecentPassword({ recent: true, authTime: null, expiresAt: null })).toThrow()
  })
  it('requires exact fifteen-minute server instants without extending by client time', () => {
    const value = { recent: true, authTime: '2026-10-12T00:00:00Z', expiresAt: '2026-10-12T00:15:00Z' }
    expect(decodeRecentPassword(value)).toEqual(value)
    expect(() => decodeRecentPassword({ ...value, expiresAt: '2026-10-12T00:16:00Z' })).toThrow()
    expect(() => decodeRecentPassword({ ...value, authTime: 123 })).toThrow()
  })
  it('queries the owned no-store endpoint without protocol redirect or command retry', async () => {
    const fetcher = vi.fn(async () => new Response(JSON.stringify({ recent: false, authTime: null, expiresAt: null }), { headers: { 'Content-Type': 'application/json' } }))
    await fetchRecentPassword(fetcher)
    expect(fetcher).toHaveBeenCalledWith('/api/auth/recent-password', expect.objectContaining({ credentials: 'same-origin', cache: 'no-store', redirect: 'error' }))
    expect(fetcher).toHaveBeenCalledTimes(1)
  })
})
