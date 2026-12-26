import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { serverId, principalId, managedFixture } from '../fixtures/servers'
const gateway = '019a0000-0000-7000-8000-000000000001'
const endpoint = { endpointId: '019a0000-0000-7000-8000-000000000002', serverName: 'game', address: '127.0.0.1', port: 25566, present: true, revision: '0', serverId: null as string | null }
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/admin/gateways', route => route.fulfill({ json: { data: [{ gatewayId: gateway, name: 'Proxy', state: 'ACTIVE', revision: '0', serverIds: [] }] } }))
  await page.route(`**/api/v1/admin/gateways/${gateway}/endpoints`, route => route.fulfill({ json: { data: { revision: '1', endpoints: [endpoint] } } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture() } }))
}
async function inspect(page: Page) {
  await page.goto('/admin/gateways'); await page.getByRole('button', { name: '读取网关列表' }).click(); await page.getByRole('button', { name: '检查 Proxy', exact: true }).click()
  await page.getByRole('button', { name: '端点管理', exact: true }).click()
  await page.getByRole('button', { name: '读取端点与可绑定服务器' }).click(); await page.getByLabel('连接端点', { exact: true }).selectOption('game')
  await page.getByLabel('绑定业务服务器', { exact: true }).selectOption(serverId)
}
test('endpoint binding uses checked revision and explicit confirmation, pending stays independently inspectable', async ({ page }) => {
  await identity(page); let writes = 0; let reads = 0
  await page.route(`**/api/v1/admin/gateways/${gateway}/endpoints/game/binding`, route => {
    writes++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ serverId, reason: 'bind game', confirmed: true })
    return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: { ...endpoint, serverId, revision: '1' } } })
  })
  await page.route(`**/api/v1/admin/gateways/${gateway}/execution`, route => { reads++; return route.fulfill({ json: { data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' } } }) })
  await inspect(page); expect(writes).toBe(0)
  await page.getByLabel('端点绑定原因', { exact: true }).fill('bind game')
  await expect(page.getByRole('button', { name: '明确提交端点绑定' })).toBeDisabled()
  const consent = page.getByRole('checkbox', { name: /确认将已检查的端点/ }); await consent.check()
  await page.getByLabel('绑定业务服务器', { exact: true }).selectOption(''); await expect(consent).not.toBeChecked()
  await page.getByLabel('绑定业务服务器', { exact: true }).selectOption(serverId); await consent.check(); await page.getByRole('button', { name: '明确提交端点绑定' }).click()
  await expect(page.getByText('游戏执行待确认', { exact: false })).toBeVisible(); expect(reads).toBe(0)
  await page.getByRole('button', { name: '读取此范围的游戏执行状态' }).click(); await expect(page.getByText('此范围已记录的游戏执行指令均有回执', { exact: false })).toBeVisible()
  expect(writes).toBe(1); expect(reads).toBe(1); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('password or version refusal discards endpoint inspection and never replays on return', async ({ page }) => {
  await identity(page); let writes = 0
  await page.route(`**/api/v1/admin/gateways/${gateway}/endpoints/game/binding`, route => { writes++; return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) })
  await inspect(page); await page.getByLabel('端点绑定原因', { exact: true }).fill('bind'); await page.getByRole('checkbox', { name: /确认将已检查的端点/ }).check(); await page.getByRole('button', { name: '明确提交端点绑定' }).click()
  await expect(page.getByText('需要本浏览器近期密码认证', { exact: false })).toBeVisible(); await expect(page.getByLabel('连接端点', { exact: true })).toHaveCount(0)
  await page.reload(); await expect(page.getByRole('heading', { name: '网关管理', exact: true })).toBeVisible(); expect(writes).toBe(1)
})
test('empty gateway registration delivers secret once without target UUID fields or persistent storage', async ({ page }) => {
  await identity(page); let writes = 0
  let key: string | undefined
  const token = `${gateway}.${'a'.repeat(43)}`
  await page.route('**/api/v1/admin/gateways', route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: { data: [] } })
    writes++; expect(route.request().postDataJSON()).toEqual({ name: 'Test proxy', reason: 'register', confirmed: true }); expect(route.request().headers()['idempotency-key']).toMatch(/^[a-f0-9-]{36}$/)
    if (key) expect(route.request().headers()['idempotency-key']).toBe(key)
    key = route.request().headers()['idempotency-key']
    return route.fulfill({ json: { data: { gatewayId: gateway, credential: writes === 1 ? token : null, repeated: writes !== 1 } } })
  })
  await page.goto('/admin/gateways'); await page.getByLabel('网关名称', { exact: true }).fill('Test proxy'); await page.getByLabel('网关登记原因', { exact: true }).fill('register')
  await page.getByRole('checkbox', { name: /确认登记网关/ }).check(); await page.getByRole('button', { name: '明确登记网关' }).click()
  await expect(page.getByText(token, { exact: true })).toBeVisible(); await page.getByRole('button', { name: '清除已显示凭据' }).click(); await expect(page.getByText(token, { exact: true })).toHaveCount(0)
  await page.getByRole('checkbox', { name: /确认登记网关/ }).check(); await page.getByRole('button', { name: '明确登记网关' }).click()
  await expect(page.getByText('本次没有可显示的凭据', { exact: false })).toBeVisible()
  await expect.poll(() => writes).toBe(2); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0'); await page.reload(); await expect(page.getByText(token, { exact: true })).toHaveCount(0)
})
test('removed endpoint cannot be rebound and native controls wrap on mobile large text', async ({ page }, testInfo) => {
  await identity(page)
  await page.route(`**/api/v1/admin/gateways/${gateway}/endpoints`, route => route.fulfill({ json: { data: { revision: '2', endpoints: [{ ...endpoint, present: false, serverId }] } } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspect(page)
  await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByLabel('端点绑定原因', { exact: true }).fill('inspect missing')
  await expect(page.getByRole('checkbox', { name: /确认将已检查的端点/ })).toBeDisabled()
  await page.getByLabel('绑定业务服务器', { exact: true }).selectOption(''); await page.getByRole('checkbox', { name: /确认将已检查的端点/ }).focus(); await page.keyboard.press('Space')
  await expect(page.getByRole('button', { name: '明确提交端点绑定' })).toBeEnabled(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('gateway-endpoint-mobile.png'), fullPage: true })
})
