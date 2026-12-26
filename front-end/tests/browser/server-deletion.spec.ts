import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { impactReading, inspectImpact } from '../fixtures/operation-impact'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const none = { serverId: id, serverRevision: '2', serverState: 'ARCHIVED', requestId: null, state: 'NONE', revision: '0', requestedAt: null, dueAt: null, irreversibleAt: null, emailStatus: 'CHANNEL_UNAVAILABLE' }
const held = { ...none, requestId: id, state: 'HELD', revision: '1', requestedAt: '2026-10-01T00:00:00Z', dueAt: '2026-10-31T00:00:00Z' }
async function identity(page: Page) {
  await page.route(`**/api/v1/servers/${id}/deletion-impact`, route => route.fulfill({ json: impactReading('SERVER_DELETE', id, id, ['2', '0', ''], [{ code: 'START_30_DAY_WAIT', kind: 'CHANGE' }, { code: 'DELETION_CHILD_TOTALS', kind: 'UNKNOWN' }]) }))
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: { platformAdministrator: true, items: [] } } }))
}
async function inspect(page: Page) { await page.goto('/manage/servers'); await page.getByRole('button', { name: '读取服务器管理列表', exact: true }).click(); await page.getByRole('button', { name: '生命周期', exact: true }).click(); await page.getByLabel('待检查的服务器引用', { exact: false }).fill(id); await page.getByRole('button', { name: '明确检查服务器删除状态' }).click() }
test('deletion request is explicit and pins root plus inspected request and server versions', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${id}/deletion`, route => {
    if (route.request().method() === 'POST') { commands++; expect(route.request().headers()['if-match']).toBe('"v2"'); expect(route.request().postDataJSON()).toEqual({ serverId: id, action: 'REQUEST', requestId: null, expectedRequestRevision: '0', reason: 'retire after review', confirmed: true }); return route.fulfill({ json: { data: { ...held, state: 'WAITING', serverRevision: '3', revision: '0' } } }) }
    return route.fulfill({ json: { data: none } })
  })
  await inspect(page); expect(commands).toBe(0); await page.getByLabel('删除治理理由', { exact: false }).fill('retire after review'); await expect(page.getByRole('button', { name: '明确提交删除治理操作' })).toBeDisabled(); await inspectImpact(page); await page.getByRole('checkbox', { name: '确认对已检查的服务器和精确请求版本', exact: false }).check(); await page.getByRole('button', { name: '明确提交删除治理操作' }).click(); await expect(page.getByText('删除状态 WAITING', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('unhold retains original deadline, changing action clears consent and password failure never replays', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${id}/deletion`, route => { if (route.request().method() === 'POST') { commands++; expect(route.request().postDataJSON().action).toBe('UNHOLD'); return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) } return route.fulfill({ json: { data: held } }) })
  await inspect(page); await page.getByLabel('删除治理理由', { exact: false }).fill('resume after review'); await page.getByRole('checkbox', { name: '确认对已检查的服务器和精确请求版本', exact: false }).check(); await page.getByLabel('已检查请求的删除治理操作').selectOption('UNHOLD'); await expect(page.getByRole('checkbox', { name: '确认对已检查的服务器和精确请求版本', exact: false })).not.toBeChecked(); await expect(page.getByText('解除暂缓后不重新等待30天', { exact: false })).toBeVisible(); await page.getByRole('checkbox', { name: '确认对已检查的服务器和精确请求版本', exact: false }).check(); await page.getByRole('button', { name: '明确提交删除治理操作' }).click(); await expect(page.getByText('申请删除与解除暂缓需要发起登录', { exact: false })).toBeVisible(); expect(commands).toBe(1); await page.reload(); expect(commands).toBe(1)
})
test('executing deletion exposes safe status with no cancellation, former content or automatic retry', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${id}/deletion`, route => route.fulfill({ json: { data: { ...held, state: 'EXECUTING', irreversibleAt: '2026-11-01T00:00:00Z', rules: 'private former material' } } })); await inspect(page); await expect(page.getByText('删除状态 EXECUTING', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确提交删除治理操作' })).toHaveCount(0); await expect(page.getByText('private former material')).toHaveCount(0)
})
test('governance history is explicitly read as escaped text and never submits a command', async ({ page }) => {
  await identity(page); let historyReads = 0
  await page.route(`**/api/v1/servers/${id}/deletion`, route => route.fulfill({ json: { data: held } }))
  await page.route(`**/api/v1/servers/${id}/deletion-history`, route => { historyReads++; return route.fulfill({ json: { data: [{ eventId: id, serverId: id, requestId: id, actorId: id, action: 'HOLD', reason: '<script>literal governance reason</script>', occurredAt: '2026-10-20T00:00:00Z', retainUntil: '2028-10-20T00:00:00Z', token: 'do-not-render' }] } }) })
  await inspect(page); expect(historyReads).toBe(0); await page.getByRole('button', { name: '明确读取删除治理历史' }).click(); await expect(page.getByText('治理理由：<script>literal governance reason</script>', { exact: true })).toBeVisible(); await expect(page.getByText('do-not-render')).toHaveCount(0); expect(historyReads).toBe(1); await expect(page.getByRole('button', { name: '明确提交删除治理操作' })).toBeDisabled()
})
test('deletion controls keep exact references readable with mobile large text, keyboard and reduced motion', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${id}/deletion`, route => route.fulfill({ json: { data: held } })); await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspect(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByLabel('已检查请求的删除治理操作').focus(); await expect(page.getByLabel('已检查请求的删除治理操作')).toBeFocused(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
