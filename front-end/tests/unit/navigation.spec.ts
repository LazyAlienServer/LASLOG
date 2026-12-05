import { describe, expect, it } from 'vitest'
import { loginHref, safePasswordReturnTo, safeReturnTo } from '../../app/utils/navigation'

describe('explicit workspace return destinations', () => {
  const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
  it('preserves canonical local UI routes including dynamic detail pages and future routes', () => {
    for (const path of ['/', '/workspace', '/servers', '/server-rules', '/projects', `/projects/${id}`, '/me/projects', '/manage/projects', `/profiles/${id}`, '/onboarding', '/notifications', '/setup', '/me/profile', '/me/access', '/me/security', '/manage/servers', '/admin/invitations', '/admin/members', '/admin/administrators', '/admin/visitor-access', '/admin/gateways', '/admin/operations', '/admin/audit', `/servers/${id}`, '/future-space/sub_page']) {
      expect(safeReturnTo(path)).toBe(path)
      expect(loginHref(path)).toBe(`/api/auth/login?returnTo=${encodeURIComponent(path)}`)
    }
  })
  it('never carries credentials, query strings, fragments, commands, protocol paths or external redirects', () => {
    for (const value of [undefined, null, 42, ['/admin/audit'], '//evil.example', 'https://evil.example', '/\\evil.example', '/api/auth/logout', '/login', '/login/oauth2/code/las-sso', '/logged-out', '/oauth2/authorization/las-sso', '/internal/oidc/backchannel-logout', '/actuator/health', '/minecraft-confirm', '/minecraft-confirm#secret', '/workspace?returnTo=//evil.example', '/workspace#token', '/%2f%2fevil.example', '/servers/../admin/audit', `/servers/${id}/`, '/manage/servers\n']) expect(safeReturnTo(value)).toBe('/workspace')
  })
  it('uses the same safe local UI path policy for password return targets', () => {
    expect(safePasswordReturnTo(`/servers/${id}`)).toBe(`/servers/${id}`)
    expect(safePasswordReturnTo('/projects')).toBe('/projects')
    expect(safePasswordReturnTo('/me/security')).toBe('/me/security')
    expect(safePasswordReturnTo('/manage/servers')).toBe('/manage/servers')
    expect(safePasswordReturnTo('/minecraft-confirm')).toBe('/workspace')
    expect(safePasswordReturnTo('/admin/audit?execute=true')).toBe('/workspace')
  })
})
