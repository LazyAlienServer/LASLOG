import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'

test('actual Nuxt proxy preserves API/query/body/cookie and request metadata', { tag: '@dev-fixture' }, async ({ request }) => {
  const response = await request.post('/api/v1/probe?target=A%2FB', {
    headers: { Cookie: 'fixture_cookie=transport-only' }, data: { confirmed: true },
  })
  expect(await response.json()).toEqual({
    method: 'POST', url: '/api/v1/probe?target=A%2FB', host: '127.0.0.1:13000',
    cookie: 'fixture_cookie=transport-only', forwarded: null, body: '{"confirmed":true}',
  })
  expect(response.headers()['x-request-id']).toBe('fixture-request')
  expect(response.headers()['cache-control']).toBe('no-store')
})

test('login, intermediate authorization and callback paths reach upstream intact', { tag: '@dev-fixture' }, async ({ request }) => {
  const login = await request.get('/api/auth/login?returnTo=%2Fworkspace', { maxRedirects: 0 })
  expect(login.status()).toBe(302)
  expect(login.headers().location).toBe('/oauth2/authorization/las-sso?returnTo=%2Fworkspace')
  const authorization = await request.get(login.headers().location!, { maxRedirects: 0 })
  expect(authorization.status()).toBe(302)
  const callback = await request.get(authorization.headers().location!)
  expect((await callback.json()).url).toBe('/login/oauth2/code/las-sso?code=fixture&state=fixture')
})

test('logout and back-channel POSTs keep exact protocol paths and form bytes', { tag: '@dev-fixture' }, async ({ request }) => {
  for (const path of ['/api/auth/logout', '/api/auth/logout/global', '/internal/oidc/backchannel-logout']) {
    const response = await request.post(path, { headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, data: 'logout_token=fixture%2Bvalue' })
    expect(await response.json()).toMatchObject({ method: 'POST', url: path, body: 'logout_token=fixture%2Bvalue' })
  }
})

test('dependency failure blocks workspace without a false anonymous redirect', { tag: '@dev-fixture' }, async ({ page }) => {
  await page.goto('/workspace')
  await expect(page.getByRole('heading', { name: '暂时无法确认登录状态' })).toBeVisible()
  await expect(page).toHaveURL(/\/workspace$/)
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toHaveCount(0)
  await page.getByRole('button', { name: '重新检查', exact: true }).click()
  await expect(page.getByText('HTTP 503 · SSO_STATE_UNAVAILABLE')).toBeVisible()
})

test('explicit anonymous snapshot redirects via Nuxt middleware to a safe login target', async ({ page }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: false, user: null } }))
  await page.goto('/workspace')
  await expect(page).toHaveURL(/\/login\?returnTo=\/workspace$/)
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toHaveAttribute('href', '/api/auth/login?returnTo=%2Fworkspace&persist=true')
  await page.getByRole('checkbox', { name: /在此浏览器保持登录/ }).uncheck()
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toHaveAttribute('href', '/api/auth/login?returnTo=%2Fworkspace')
})

test('fixture identity gives no member/admin claim; subsequent lost session removes it', async ({ page }) => {
  let authenticated = true
  await page.route('**/api/auth/session', route => route.fulfill({ json: authenticated
    ? { authenticated: true, user: { sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture', businessPermissions: { admin: true } } }
    : { authenticated: false, user: null } }))
  await page.goto('/workspace')
  await expect(page.getByRole('heading', { name: '欢迎，Fixture' })).toBeVisible()
  await expect(page.getByText('入站状态尚未确认', { exact: false })).toBeVisible()
  authenticated = false
  await page.getByRole('button', { name: '重新检查会话' }).click()
  await expect(page.getByRole('heading', { name: '欢迎，Fixture' })).toHaveCount(0)
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toBeVisible()
})

test('signed-out page alone does not assert logout completion', async ({ page }) => {
  await page.goto('/signed-out')
  await expect(page.getByRole('heading', { name: '暂时无法确认登录状态' })).toBeVisible()
  await expect(page.getByText('已成功退出', { exact: true })).toHaveCount(0)
})

test('logged-out protocol callback reaches BFF instead of SPA', { tag: '@dev-fixture' }, async ({ request }) => {
  const response = await request.get('/logged-out?state=fixture-state')
  expect(await response.json()).toMatchObject({ url: '/logged-out?state=fixture-state' })
})

const logoutProof = 'fixture-proof-123456789012345678901234567890'
const logoutContext = { 'X-Laslog-Login-Context': 'd3254809-8807-48df-b3be-8b849d233bc2' }
async function countLogoutProofs(page: Page) {
  const visitProof = 'fixture-foreground-visit-proof-1234567890'
  let proofs = 0
  await page.route('**/api/v1/me/foreground-visit', (route) => {
    expect(route.request().headers()['x-csrf-token']).toBe(visitProof)
    return route.fulfill({ status: 204 })
  })
  await page.route('**/api/auth/csrf', (route) => {
    // V93 requests its own no-referrer proof for a foreground visit.
    const visit = !route.request().headers().referer
    if (!visit) {
      proofs++
      expect(route.request().headers()['x-laslog-login-context']).toBe(logoutContext['X-Laslog-Login-Context'])
    }
    return route.fulfill({ headers: visit ? {} : logoutContext, json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: visit ? visitProof : logoutProof } })
  })
  return () => proofs
}

test('logout obtains a fresh masked proof and submits one top-level POST', async ({ page, baseURL }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ headers: logoutContext, json: { authenticated: true, user: {
    sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture',
  } } }))
  const proofs = await countLogoutProofs(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ headers: logoutContext, json: { data: { relationship: 'UNENTERED', principalId: null, revision: null, administrator: false, initialization: { state: 'NOT_APPLICABLE', missing: [] } } } }))
  await page.goto('/me/security')
  const submitted = page.waitForRequest(request => request.url().endsWith('/api/auth/logout') && request.method() === 'POST')
  await page.getByRole('button', { name: '退出此浏览器' }).click()
  const request = await submitted
  expect(request.isNavigationRequest()).toBe(true)
  expect(request.headers().origin).toBe(new URL(baseURL!).origin)
  expect(request.postData()).toBe(`_csrf=${logoutProof}`)
  expect(proofs()).toBe(1)
})

test('CSRF dependency failure keeps identity and sends no logout', async ({ page }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ headers: logoutContext, json: { authenticated: true, user: {
    sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture',
  } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHENTICATION_STATE_UNAVAILABLE' } } }))
  let posts = 0
  page.on('request', request => { if (request.method() === 'POST') posts++ })
  await page.goto('/me/security')
  await page.getByRole('button', { name: '退出此浏览器' }).click()
  await expect(page.locator('.logout-actions').getByRole('alert')).toContainText('退出请求尚未发送')
  await expect(page.getByRole('heading', { name: '会话与安全', exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Fixture', exact: true })).toBeVisible()
  expect(posts).toBe(0)
})

test('global logout requires explicit confirmation and retains redirect form semantics', async ({ page }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ headers: logoutContext, json: { authenticated: true, user: {
    sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture',
  } } }))
  const proofs = await countLogoutProofs(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ headers: logoutContext, json: { data: { relationship: 'UNENTERED', principalId: null, revision: null, administrator: false, initialization: { state: 'NOT_APPLICABLE', missing: [] } } } }))
  await page.goto('/me/security')
  await page.getByRole('button', { name: '退出 SSO 会话' }).click()
  await expect(page.getByText('将跳转至 SSO 结束当前 SSO 会话', { exact: false })).toBeVisible()
  expect(proofs()).toBe(0)
  const submitted = page.waitForRequest(request => request.url().endsWith('/api/auth/logout/global') && request.method() === 'POST')
  await page.getByRole('button', { name: '确认并前往 SSO' }).click()
  const request = await submitted
  expect(request.isNavigationRequest()).toBe(true)
  expect(request.postData()).toBe(`_csrf=${logoutProof}`)
  expect(proofs()).toBe(1)
})

test('brand entrance follows a confirmed session and never offers a local password form', async ({ page }, testInfo) => {
  let authenticated = false
  await page.route('**/api/auth/session', route => route.fulfill({ json: authenticated
    ? { authenticated: true, user: { sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture' } }
    : { authenticated: false, user: null } }))
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.goto('/')
  await expect(page.getByRole('heading', { name: 'LAS LOG', exact: true })).toBeVisible()
  const explore = page.getByRole('link', { name: '探索 LAS LOG' })
  await expect(explore).toHaveAttribute('href', '/login')
  await expect(page.getByRole('link', { name: '打开管理空间' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('brand-home.png') })
  await explore.click()
  await expect(page.getByRole('heading', { name: '账号验证' })).toBeVisible()
  await expect(page.locator('input[type="password"]')).toHaveCount(0)
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toHaveAttribute('href', '/api/auth/login?returnTo=%2Fworkspace&persist=true')
  await page.screenshot({ path: testInfo.outputPath('brand-login.png') })
  await page.getByRole('link', { name: '登录后接受邀请' }).click()
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toHaveAttribute('href', '/api/auth/login?returnTo=%2Fonboarding&persist=true')
  await page.setViewportSize({ width: 320, height: 620 })
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320)
  authenticated = true
  await page.goto('/')
  await expect(page.getByRole('link', { name: '进入工作台' })).toHaveAttribute('href', '/workspace')
})

test('mobile/reduced-motion/large text keep content usable and keyboard skip works', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.goto('/')
  await expect(page.getByRole('heading', { name: '暂时无法确认登录状态' })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('overview-mobile.png'), fullPage: true })
  await page.keyboard.press('Tab')
  await expect(page.getByRole('link', { name: '跳到主要内容' })).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(page.locator('main')).toBeFocused()
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.setViewportSize({ width: 812, height: 375 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})

test('generated static SPA loads deep links and preserves API failures without HTML fallback', { tag: '@dev-fixture' }, async ({ page, request }, testInfo) => {
  const errors: string[] = []
  page.on('pageerror', error => errors.push(error.message))
  await page.setViewportSize({ width: 1440, height: 1000 })
  await page.goto('http://127.0.0.1:18091/')
  await expect(page.getByRole('heading', { name: '暂时无法确认登录状态' })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('overview-desktop.png'), fullPage: true })
  await page.goto('http://127.0.0.1:18091/workspace')
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: '暂时无法确认登录状态' })).toBeVisible()
  await page.goto('http://127.0.0.1:18091/servers')
  await expect(page.getByRole('heading', { name: '服务器', exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: '暂时无法确认登录状态' })).toBeVisible()
  await page.goto('http://127.0.0.1:18091/server-rules')
  await expect(page.getByRole('heading', { name: '服务器规则', exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: '暂时无法确认登录状态' })).toBeVisible()
  const response = await request.get('http://127.0.0.1:18091/api/auth/session')
  expect(response.status()).toBe(503)
  expect(response.headers()['content-type']).toBe('application/json')
  expect(errors).toEqual([])
})

test('password verification obtains fresh CSRF and navigates a top-level POST without command replay', async ({ page, baseURL }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: {
    sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture',
  } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: {
    headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890',
  } }))
  await page.goto('/me/security')
  await expect(page.getByText('此浏览器尚无有效的近期密码认证', { exact: false })).toBeVisible()
  const submitted = page.waitForRequest(request => request.url().endsWith('/api/auth/reauthenticate') && request.method() === 'POST')
  await page.getByRole('button', { name: '前往 SSO 验证密码' }).click()
  const request = await submitted
  expect(request.isNavigationRequest()).toBe(true)
  expect(request.postData()).toBe('_csrf=fixture-proof-123456789012345678901234567890&returnTo=%2Fme%2Fsecurity')
  expect(request.headers().origin).toBe(new URL(baseURL!).origin)
})

test('recent-password return is display evidence and never automatically submits a protected command', async ({ page }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: {
    sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture',
  } } }))
  const start = new Date(Math.floor(Date.now() / 1000) * 1000).toISOString().replace('.000Z', 'Z')
  const end = new Date(Date.parse(start) + 900_000).toISOString().replace('.000Z', 'Z')
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: true, authTime: start, expiresAt: end } }))
  let posts = 0
  page.on('request', request => { if (request.method() === 'POST') posts++ })
  await page.goto('/me/security')
  await expect(page.getByText('此浏览器已完成近期密码认证', { exact: false })).toBeVisible()
  await expect(page.getByText('认证成功后请返回并自行重新提交操作', { exact: false })).toBeVisible()
  expect(posts).toBe(0)
})

test('password state outage or proof failure cannot appear recent or submit reauthentication', async ({ page }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: {
    sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture',
  } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHENTICATION_STATE_UNAVAILABLE' } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ status: 503, json: {} }))
  let posts = 0
  page.on('request', request => { if (request.method() === 'POST') posts++ })
  await page.goto('/me/security')
  await expect(page.getByText('暂时无法确认密码认证状态', { exact: false })).toBeVisible()
  await page.getByRole('button', { name: '前往 SSO 验证密码' }).click()
  await expect(page.getByText('暂时无法确认密码认证状态', { exact: false })).toBeVisible()
  expect(posts).toBe(0)
  await expect(page.getByText('此浏览器已完成近期密码认证', { exact: false })).toHaveCount(0)
})

test('password panel remains usable on a small screen with large text and no password input', async ({ page }) => {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: {
    sub: 'd3254809-8807-48df-b3be-8b849d233bc1', username: 'Fixture',
  } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.goto('/me/security')
  await expect(page.getByRole('heading', { name: '近期密码认证', exact: true })).toBeVisible()
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await expect(page.locator('input[type="password"]')).toHaveCount(0)
  await page.getByRole('button', { name: '前往 SSO 验证密码' }).focus()
  await expect(page.getByRole('button', { name: '前往 SSO 验证密码' })).toBeFocused()
  await page.setViewportSize({ width: 812, height: 375 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
