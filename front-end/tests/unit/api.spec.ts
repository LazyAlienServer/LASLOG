import { describe, expect, it, vi } from 'vitest'
import { decodeEnvelope, requestJson } from '../../app/utils/api'
import { loginHref, safeReturnTo } from '../../app/utils/navigation'
import { createDevProxy } from '../../config/proxy'

describe('browser API transport', () => {
  it('uses same-origin, no-store, bounded requests and rejects redirects', async () => {
    const fetcher = vi.fn(async () => new Response('{"data":{"ok":true}}', { headers: { 'Content-Type': 'application/json' } }))
    await requestJson('/api/v1/probe', decodeEnvelope(value => value), {}, fetcher)
    expect(fetcher).toHaveBeenCalledWith('/api/v1/probe', expect.objectContaining({
      credentials: 'same-origin', cache: 'no-store', redirect: 'error', method: 'GET', signal: expect.any(AbortSignal),
    }))
  })

  it('does not send a mutation without reviewed CSRF proof', async () => {
    const fetcher = vi.fn()
    await expect(requestJson('/api/v1/probe', value => value, { method: 'POST' }, fetcher))
      .rejects.toMatchObject({ kind: 'csrf-required' })
    await expect(requestJson('/api/v1/probe', value => value, {
      method: 'POST', csrf: { headerName: 'Authorization', token: 'fixture' },
    }, fetcher)).rejects.toMatchObject({ kind: 'csrf-required' })
    expect(fetcher).not.toHaveBeenCalled()
  })

  it('submits explicit proof exactly once without replaying forbidden writes', async () => {
    const fetcher = vi.fn(async (_path: string, init: RequestInit) => {
      expect(new Headers(init.headers).get('X-CSRF-TOKEN')).toBe('fixture-proof')
      return new Response('{"error":{"code":"RECENT_AUTHENTICATION_REQUIRED"}}', {
        status: 403, headers: { 'Content-Type': 'application/json', 'X-Request-Id': 'fixture-request' },
      })
    })
    await expect(requestJson('/api/v1/probe', value => value, {
      method: 'POST', body: { confirmed: true }, csrf: { headerName: 'X-CSRF-TOKEN', token: 'fixture-proof' },
    }, fetcher)).rejects.toMatchObject({ status: 403, code: 'RECENT_AUTHENTICATION_REQUIRED', requestId: 'fixture-request' })
    expect(fetcher).toHaveBeenCalledTimes(1)
  })

  it('accepts strong representation hashes only in content commands', async () => {
    const tag = '"' + 'ab'.repeat(32) + '"'
    const options = { method: 'PUT' as const, csrf: { headerName: 'X-CSRF-TOKEN', token: 'fixture-proof' }, headers: { 'If-Match': tag } }
    const fetcher = vi.fn(async (_path: string, init: RequestInit) => {
      expect(new Headers(init.headers).get('If-Match')).toBe(tag)
      return new Response('{"data":true}', { headers: { 'Content-Type': 'application/json' } })
    })
    for (const path of ['/api/v1/announcements/id/commands', '/api/v1/platform/polls/id/interventions/commands']) {
      await requestJson(path, decodeEnvelope(value => value), options, fetcher)
    }
    await expect(requestJson('/api/v1/me/profile', value => value, options, fetcher)).rejects.toThrow('Invalid expected version')
    expect(fetcher).toHaveBeenCalledTimes(2)
  })
  it('sends a post revision only to the matching post and pin endpoint', async () => {
    const project = '019a0000-0000-7000-8000-000000000071'
    const post = '019a0000-0000-7000-8000-000000000072'
    const base = `/api/v1/projects/${project}/posts`
    const tag = `"post-${post}-9223372036854775807"`
    const options = { method: 'PUT' as const, csrf: { headerName: 'X-CSRF-TOKEN', token: 'fixture-proof' }, headers: { 'If-Match': tag } }
    const fetcher = vi.fn(async (_path: string, init: RequestInit) => {
      expect(new Headers(init.headers).get('If-Match')).toBe(tag)
      return new Response('{"data":true}', { headers: { 'Content-Type': 'application/json' } })
    })
    await requestJson(`${base}/${post}/pin`, decodeEnvelope(value => value), options, fetcher)
    for (const path of [`${base}/${project}`, `${base}/${post}/like`, '/api/v1/me/profile']) {
      await expect(requestJson(path, value => value, options, fetcher)).rejects.toThrow('Invalid expected version')
    }
    await expect(requestJson(`${base}/${post}`, value => value, {
      ...options, headers: { 'If-Match': `"post-${post}-9223372036854775808"` },
    }, fetcher)).rejects.toThrow('Invalid expected version')
    expect(fetcher).toHaveBeenCalledTimes(1)
  })

  it('only sends bounded strong If-Match and passes response metadata to versioned decoders', async () => {
    const fetcher = vi.fn(async (_path: string, init: RequestInit) => {
      expect(new Headers(init.headers).get('If-Match')).toBe('"v9007199254740993"')
      return new Response('{"data":{"revision":"9007199254740994"}}', { headers: { 'Content-Type': 'application/json', ETag: '"v9007199254740994"' } })
    })
    const decoded = await requestJson('/api/v1/me/profile', decodeEnvelope((value, response) => ({ value, etag: response?.headers.get('ETag') })), {
      method: 'PUT', body: { confirmed: true }, csrf: { headerName: 'X-CSRF-TOKEN', token: 'fixture-proof' }, headers: { 'If-Match': '"v9007199254740993"' },
    }, fetcher)
    expect(decoded.etag).toBe('"v9007199254740994"')
    for (const expected of ['*', 'W/"v1"', '"v9223372036854775808"', '"v1"\r\nInjected: value']) {
      await expect(requestJson('/api/v1/me/profile', value => value, { method: 'PUT', csrf: { headerName: 'X-CSRF-TOKEN', token: 'fixture-proof' }, headers: { 'If-Match': expected } }, fetcher)).rejects.toThrow()
    }
    expect(fetcher).toHaveBeenCalledTimes(1)
  })

  it.each(['https://example.com/api/v1/users', '//example.com/api/v1/users', '/api/v1/../auth/session', '/api/v1/%2e%2e/users', '/api/auth/profiles/@alice', '/api/v1/profiles/@alice/avatar', '/api/v1/profiles/@alice%2favatar'])('rejects nonlocal or ambiguous request path %s', async (path) => {
    const fetcher = vi.fn()
    await expect(requestJson(path, value => value, {}, fetcher)).rejects.toThrow()
    expect(fetcher).not.toHaveBeenCalled()
  })
})

describe('navigation and proxy', () => {
  it('allowlists page returns without secrets, queries or protocol routes', () => {
    expect(loginHref('/workspace')).toBe('/api/auth/login?returnTo=%2Fworkspace')
    expect(loginHref('/servers')).toBe('/api/auth/login?returnTo=%2Fservers')
    for (const path of ['//example.com', '/\\example.com', 'https://example.com', '/api/auth/logout', '/workspace?token=secret', '/workspace#secret', ['/']]) {
      expect(safeReturnTo(path)).toBe('/workspace')
    }
    expect(safeReturnTo('/')).toBe('/')
  })

  it('covers the intermediate authorization redirect and exact back-channel path', () => {
    expect(Object.keys(createDevProxy())).toEqual([
      '/api/', '/oauth2/authorization/', '/login/oauth2/', '/internal/oidc/',
    ])
    expect(createDevProxy()['/api/']).toEqual({ target: 'http://127.0.0.1:8090/api/', changeOrigin: false, xfwd: false })
  })

  it.each(['http://remote.example', 'https://user:secret@example.com', 'https://example.com/api', 'https://example.com?x=1'])('rejects unsafe proxy origin %s', (target) => {
    expect(() => createDevProxy(target)).toThrow()
  })
})
