const FORBIDDEN_RETURN_PREFIXES = ['/api', '/oauth2', '/login', '/logged-out', '/internal', '/actuator', '/minecraft-confirm']

function isSafeLocalUiPath(value: unknown): value is string {
  if (typeof value !== 'string' || value.length === 0 || value.length > 256) return false
  if (value !== '/' && !/^(\/[A-Za-z0-9_-]+)+$/.test(value)) return false
  return !FORBIDDEN_RETURN_PREFIXES.some(prefix => value === prefix || value.startsWith(`${prefix}/`))
}

export function safeReturnTo(value: unknown): string {
  return isSafeLocalUiPath(value) ? value : '/workspace'
}

export function safePasswordReturnTo(value: unknown): string {
  return safeReturnTo(value)
}

export function loginHref(value: unknown, persist?: boolean): string {
  const base = `/api/auth/login?returnTo=${encodeURIComponent(safeReturnTo(value))}`
  return persist ? `${base}&persist=true` : base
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
