import { describe, expect, it } from 'vitest'
import { loginHref, safePasswordReturnTo, safeReturnTo } from '../../app/utils/navigation'

describe('explicit workspace return destinations', () => {
  const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
  it('preserves fixed spaces and canonical participant detail paths for login', () => {
    for (const path of ['/', '/workspace', '/servers', '/server-rules', '/onboarding', '/notifications', '/setup', '/me/profile', '/me/access', '/me/security', '/manage/servers', '/admin/invitations', '/admin/members', '/admin/administrators', '/admin/visitor-access', '/admin/gateways', '/admin/operations', '/admin/audit', `/servers/${id}`]) {
      expect(safeReturnTo(path)).toBe(path)
      expect(loginHref(path)).toBe(`/api/auth/login?returnTo=${encodeURIComponent(path)}`)
    }
  })
  it('never carries credentials, query strings, fragments, commands or external redirects', () => {
    for (const value of [undefined, null, 42, ['/admin/audit'], '//evil.example', 'https://evil.example', '/\\evil.example', '/api/auth/logout', '/minecraft-confirm', '/minecraft-confirm#secret', '/workspace?returnTo=//evil.example', '/workspace#token', '/%2f%2fevil.example', '/servers/../admin/audit', '/servers/not-a-uuid', `/servers/${id}/`, '/manage/servers\n']) expect(safeReturnTo(value)).toBe('/workspace')
  })
  it('keeps password return paths fixed and discards dynamic server selection', () => {
    expect(safePasswordReturnTo(`/servers/${id}`)).toBe('/servers')
    expect(safePasswordReturnTo('/server-rules')).toBe('/servers')
    expect(safePasswordReturnTo('/me/security')).toBe('/me/security')
    expect(safePasswordReturnTo('/manage/servers')).toBe('/manage/servers')
    expect(safePasswordReturnTo('/admin/audit?execute=true')).toBe('/workspace')
  })
})
