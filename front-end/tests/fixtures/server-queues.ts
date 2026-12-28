import type { Page } from '@playwright/test'
import { managedFixture, principalId, serverFixture, serverId } from './servers'

export const queueAt = '2026-10-14T00:00:00Z'
export const queueHolder = { principalId, kind: 'MEMBER', handle: 'queue-holder', displayName: '建筑成员', hasAvatar: false }
export const serverQueueSummary = {
  serverId, name: '琉璃生存服', state: 'ACTIVE', intake: 'OPEN', pendingApplications: 3, pendingAppeals: 1, administrators: 2,
}
export function queueRecord(id: string, state: string, overrides: Record<string, unknown> = {}) {
  return { id, state, serverId, serverName: serverQueueSummary.name, principalId, person: queueHolder,
    kind: null, at: queueAt, relatedId: null, expiresAt: null, self: false, ...overrides }
}
export function queuePage(items: unknown[], nextCursor: string | null = null) {
  return { data: { items, nextCursor } }
}
export async function queueEntrance(page: Page, administrator = false) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId, relationship: 'MEMBER', administrator, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/overview/home?*', route => route.fulfill({ json: { data: { entry: { principalId, relationship: 'MEMBER', administrator, revision: '0', initialization: { state: 'READY', missing: [] } }, sections: { MANAGEMENT: { status: 'DATA', items: [{ id: principalId, title: administrator ? 'PLATFORM' : 'SERVER' }] } } } } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(administrator) } }))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: serverFixture('3') }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(/\/api\/v1\/manage\/servers(?:\?|$)/, route => route.fulfill({ json: queuePage([serverQueueSummary]) }))
}
