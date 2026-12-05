const returnRoutes = new Set(['/', '/workspace', '/servers', '/server-rules', '/onboarding', '/notifications', '/setup', '/me/profile', '/me/access', '/me/security', '/manage/servers', '/admin/invitations', '/admin/members', '/admin/administrators', '/admin/visitor-access', '/admin/gateways', '/admin/operations', '/admin/audit'])

export function safeReturnTo(value: unknown): string {
  return typeof value === 'string' && (returnRoutes.has(value) || /^\/servers\/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value)) ? value : '/workspace'
}

export function safePasswordReturnTo(value: unknown): string {
  const path = safeReturnTo(value)
  return path === '/server-rules' ? '/servers' : path.startsWith('/servers/') ? '/servers' : path
}

export function loginHref(value: unknown): string {
  return `/api/auth/login?returnTo=${encodeURIComponent(safeReturnTo(value))}`
}

export type AuthErrorReason = 'failed' | 'denied' | 'unavailable'
export interface AuthFailureNotice { reason: AuthErrorReason, requestId: string | null }

export function parseAuthFailure(reason: unknown, requestId: unknown): AuthFailureNotice | null {
  const value = Array.isArray(reason) ? reason[0] : reason
  if (typeof value !== 'string' || !value) return null
  const normalized: AuthErrorReason = value === 'unavailable' || value === 'denied' || value === 'failed' ? value : 'failed'
  const rawId = Array.isArray(requestId) ? requestId[0] : requestId
  const safeId = typeof rawId === 'string' && /^[A-Za-z0-9._-]{8,128}$/.test(rawId) ? rawId : null
  return { reason: normalized, requestId: safeId }
}
