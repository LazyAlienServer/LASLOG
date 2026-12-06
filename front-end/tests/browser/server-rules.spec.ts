import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { acceptanceFixture, availableFixture, previewFixture, rulesId } from '../fixtures/server-rules'
import { principalId, serverId } from '../fixtures/servers'
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: previewFixture() }))
}
async function inspect(page: Page) { await page.getByRole('button', { name: '读取可预览服务器' }).click(); await page.getByLabel('预览服务器', { exact: true }).selectOption(serverId); await page.getByRole('button', { name: '明确读取当前规则' }).click(); await expect(page.getByText('当前规则版本 1', { exact: true })).toBeVisible() }
test('reading rules never accepts until explicit current-version confirmation and uses checked ETag', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: { data: acceptanceFixture() } })
    commands++; expect(route.request().postDataJSON()).toEqual({ rulesId, rulesVersion: '1', confirmed: true }); expect(route.request().headers()['if-match']).toBe('"v3"'); return route.fulfill({ json: { data: acceptanceFixture('2026-10-14T00:00:00Z') } })
  })
  await page.goto('/server-rules'); await inspect(page); expect(commands).toBe(0); await expect(page.getByRole('button', { name: '明确接受当前规则' })).toBeDisabled(); await page.getByRole('checkbox', { name: /我已阅读并接受/ }).check(); await page.getByRole('button', { name: '明确接受当前规则' }).click(); await expect(page.getByText('本人已接受当前版本', { exact: false })).toBeVisible(); expect(commands).toBe(1)
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('rule conflict clears inspected authority and never retries or auto-accepts replacement text', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.request().method() === 'GET' ? route.fulfill({ json: { data: acceptanceFixture() } }) : (commands++, route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } })))
  await page.goto('/server-rules'); await inspect(page); await page.getByRole('checkbox', { name: /我已阅读并接受/ }).check(); await page.getByRole('button', { name: '明确接受当前规则' }).click(); await expect(page.getByText('服务器或规则版本已变化', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确接受当前规则' })).toHaveCount(0); expect(commands).toBe(1)
})
test('escaped plain rules and external links remain readable with keyboard and mobile large text', async ({ page }) => {
  await identity(page); const text = '<img src=x onerror="window.__rulesExecuted=true">'
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: { ...previewFixture(), rules: text, links: [{ label: 'Docs', url: 'https://example.org/docs' }] } }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: acceptanceFixture() } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/server-rules'); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await inspect(page)
  await expect(page.getByText(text, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__rulesExecuted'))).toBe(false); await expect(page.getByRole('link', { name: 'Docs（外部 HTTPS 链接）' })).toHaveAttribute('rel', 'noopener noreferrer')
  await page.getByRole('checkbox', { name: /我已阅读并接受/ }).focus(); await page.keyboard.press('Space'); await expect(page.getByRole('checkbox', { name: /我已阅读并接受/ })).toBeChecked(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('unpublished or previously acknowledged version cannot masquerade as a fresh acceptance command', async ({ page }) => {
  await identity(page); let published = false
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: published ? previewFixture() : { ...previewFixture(), rulesVersion: '0', rules: null } }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: published ? acceptanceFixture('2026-10-14T00:00:00Z') : { serverId, rulesId: null, rulesVersion: '0', acceptedAt: null } } }))
  await page.goto('/server-rules'); await page.getByRole('button', { name: '读取可预览服务器' }).click(); await page.getByLabel('预览服务器', { exact: true }).selectOption(serverId); await page.getByRole('button', { name: '明确读取当前规则' }).click(); await expect(page.getByText('管理员尚未发布规则，当前不能接受。')).toBeVisible(); await expect(page.getByRole('button', { name: '明确接受当前规则' })).toHaveCount(0)
  published = true; await page.getByRole('button', { name: '明确读取当前规则' }).click(); await expect(page.getByText('本人已接受当前版本', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确接受当前规则' })).toHaveCount(0)
})
test('visitor-unavailable list and mismatched read versions are not confirmed permissions', async ({ page }) => {
  await identity(page); let member = false
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: member ? availableFixture() : { qualificationOwnerAvailable: false, items: [] } } }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: { ...acceptanceFixture(), rulesVersion: '2' } } }))
  await page.goto('/server-rules'); await page.getByRole('button', { name: '读取可预览服务器' }).click(); await expect(page.getByText('当前没有可预览的服务器', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确接受当前规则' })).toHaveCount(0)
  member = true; await page.getByRole('button', { name: '读取可预览服务器' }).click(); await page.getByLabel('预览服务器', { exact: true }).selectOption(serverId); await page.getByRole('button', { name: '明确读取当前规则' }).click(); await expect(page.getByText('当前规则或本人状态暂时无法确认', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确接受当前规则' })).toHaveCount(0)
})
test('server selection changes discard confirmation and anonymous navigation keeps fixed local return', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: acceptanceFixture() } }))
  await page.goto('/server-rules'); await inspect(page); await page.getByRole('checkbox', { name: /我已阅读并接受/ }).check(); await page.getByLabel('预览服务器', { exact: true }).selectOption(''); await expect(page.getByRole('button', { name: '明确接受当前规则' })).toHaveCount(0)
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: false, user: null } })); await page.reload(); await expect(page).toHaveURL(/\/login\?returnTo=\/server-rules$/); await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toHaveAttribute('href', '/api/auth/login?returnTo=%2Fserver-rules&persist=true')
})
