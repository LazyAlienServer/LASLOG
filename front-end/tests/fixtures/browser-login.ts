import { expect } from '@playwright/test'
import type { Page, Route } from '@playwright/test'
import { principalId } from './servers'

export const loginRef = '019a0000-0000-7000-8000-000000000010'
export const otherLoginRef = '019a0000-0000-7000-8000-000000000011'
export const newLoginRef = '019a0000-0000-7000-8000-000000000012'
export const newSubject = '019a0000-0000-7000-8000-000000000013'
const observedAt = '2026-11-14T12:00:00Z'
const dates = { createdAt: '2026-11-14T11:00:00Z', idleExpiresAt: '2026-11-14T13:00:00Z', absoluteExpiresAt: '2026-11-14T14:00:00Z' }
const original = { subject: principalId, reference: loginRef, expired: false, inventoryUnavailable: false }

export function holdReply() {
  const { promise: wait, resolve } = Promise.withResolvers<undefined>()
  return { wait, release: () => resolve(undefined) }
}

interface BrowserLoginFixture {
  subject: string
  reference: string
  expired: boolean
  inventoryUnavailable: boolean
  otherAvailable: boolean
  authReply?: Promise<void>
  inventoryReply?: Promise<void>
}

export async function returnToTab(page: Page) {
  // Headless Chromium need not mark a tab hidden. Exercise the plugin's actual DOM event.
  await page.evaluate(() => { document.dispatchEvent(new Event('visibilitychange')) })
}

export interface CapturedCommand { path: string, key: string | undefined, body: unknown }

export function captureCommand(route: Route): CapturedCommand {
  const request = route.request()
  return { path: new URL(request.url()).pathname, key: request.headers()['idempotency-key'], body: request.postDataJSON() as unknown }
}

export async function browserLoginFixture(page: Page): Promise<BrowserLoginFixture> {
  const login: BrowserLoginFixture = { ...original, otherAvailable: true }
  await page.route('**/api/auth/session', async (route) => {
    await login.authReply
    if (login.expired) return route.fulfill({ status: 401, json: { error: { code: 'SESSION_EXPIRED' } } })
    return route.fulfill({ json: { authenticated: true, user: { sub: login.subject, username: 'Fixture' } } })
  })
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId: login.subject, relationship: 'MEMBER', administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/me/browser-sessions?*', async (route) => {
    await login.inventoryReply
    if (login.inventoryUnavailable) return route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } })
    const currentSession = { ...dates, sessionRef: login.reference, current: true, persistent: false, revision: '0' }
    const items = login.otherAvailable ? [{ ...dates, sessionRef: otherLoginRef, current: false, persistent: true, revision: '7' }] : []
    return route.fulfill({ json: { data: { observedAt, currentSession, items, nextCursor: null } } })
  })
  return login
}

export const lostLoginCases = [
  { label: 'a different account', change: { subject: newSubject, reference: newLoginRef } },
  { label: 'a new login for the same account', change: { reference: newLoginRef } },
  { label: 'an expired login', change: { expired: true } },
  { label: 'an unavailable login reference', change: { inventoryUnavailable: true } },
] as const

export async function pauseTabRecheck(page: Page, login: BrowserLoginFixture) {
  const response = holdReply()
  login.authReply = response.wait
  await returnToTab(page)
  await expect(page.getByRole('heading', { name: '正在检查会话' })).toBeVisible()
  return response.release
}

export async function restoreFixtureLogin(page: Page, login: BrowserLoginFixture) {
  Object.assign(login, original)
  const resume = await pauseTabRecheck(page, login)
  resume()
}
