import { describe, expect, it, vi } from 'vitest'
import { ApiFailure } from '../../app/utils/api'
import { createSessionController, decodeSession } from '../../app/utils/session'
import type { SessionState } from '../../app/utils/session'

const identity = { sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Example' }
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { 'Content-Type': 'application/json' },
})

describe('session boundary', () => {
  it('recognizes only the explicit anonymous snapshot', () => {
    expect(decodeSession({ authenticated: false, user: null })).toEqual({ status: 'anonymous' })
    expect(() => decodeSession({ authenticated: false })).toThrow()
    expect(() => decodeSession({ authenticated: 'false', user: null })).toThrow()
  })

  it('retains stable identity without business claims or tokens', () => {
    expect(decodeSession({ authenticated: true, user: { ...identity, businessPermissions: { admin: true }, accessToken: 'fixture' } }))
      .toEqual({ status: 'authenticated', user: identity })
    expect(() => decodeSession({ authenticated: true, user: { ...identity, sub: 'mutable-login-name' } })).toThrow()
    expect(() => decodeSession({ authenticated: true, user: null })).toThrow()
  })

  it.each([401, 403, 503])('keeps HTTP %s separate from anonymous', async (status) => {
    const states: SessionState[] = []
    const controller = createSessionController(state => states.push(state), async () => json({}, status))
    expect(await controller.check()).toMatchObject({ status: 'unavailable', error: { status } })
    expect(states.map(state => state.status)).toEqual(['checking', 'unavailable'])
  })

  it('rejects an SPA HTML fallback instead of displaying anonymous', async () => {
    const controller = createSessionController(() => {}, async () => new Response('<html>SPA</html>'))
    expect(await controller.check()).toMatchObject({ status: 'unavailable', error: { kind: 'invalid-response' } })
  })

  it('coalesces concurrent checks, then rechecks after completion', async () => {
    let finish!: (response: Response) => void
    const fetcher = vi.fn(() => new Promise<Response>(resolve => { finish = resolve }))
    const controller = createSessionController(() => {}, fetcher)
    const first = controller.check()
    expect(controller.check()).toBe(first)
    expect(fetcher).toHaveBeenCalledTimes(1)
    finish(json({ authenticated: false, user: null }))
    await first
    const second = controller.check()
    expect(fetcher).toHaveBeenCalledTimes(2)
    finish(json({ authenticated: false, user: null }))
    await second
  })

  it('does not restore identity from a late pre-reset check', async () => {
    let finish!: (response: Response) => void
    const states: SessionState[] = []
    const controller = createSessionController(state => states.push(state), () => new Promise(resolve => { finish = resolve }))
    const first = controller.check()
    controller.reset()
    finish(json({ authenticated: true, user: identity }))
    expect(await first).toEqual({ status: 'unknown' })
    expect(states.map(state => state.status)).toEqual(['checking', 'unknown'])
  })

  it('fails closed on network failure and can recover explicitly', async () => {
    const fetcher = vi.fn().mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValueOnce(json({ authenticated: false, user: null }))
    const controller = createSessionController(() => {}, fetcher)
    expect(await controller.check()).toEqual({ status: 'unavailable', error: new ApiFailure('network') })
    expect(await controller.check()).toEqual({ status: 'anonymous' })
  })
})
