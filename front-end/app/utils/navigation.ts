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
