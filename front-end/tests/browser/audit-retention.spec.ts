import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const header = 'eventId,occurredAt,actorKind,actorIssuer,actorSsoSubject,action,targetId,outcome\r\n'
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}
async function form(page: Page) { await page.goto('/admin/audit'); await page.getByText('按时间范围导出普通操作日志 CSV', { exact: true }).click(); await page.getByLabel('导出开始时间', { exact: false }).fill('2026-10-20T00:00:00Z'); await page.getByLabel('导出结束时间', { exact: false }).fill('2026-10-21T00:00:00Z'); await page.getByLabel('此次日志导出理由', { exact: false }).fill('review ordinary metadata') }
const confirm = (page: Page) => page.getByRole('checkbox', { name: '确认按上述区间和筛选导出普通日志快照', exact: false })
test('ordinary log download requires explicit scope confirmation and sends one CSRF-protected file request', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route('**/api/v1/admin/audit/export', route => { commands++; expect(route.request().postDataJSON()).toEqual({ fromAt: '2026-10-20T00:00:00Z', untilAt: '2026-10-21T00:00:00Z', action: null, reason: 'review ordinary metadata', confirmed: true }); expect(route.request().headers()['x-csrf-token']).toBeTruthy(); return route.fulfill({ body: header, headers: { 'Content-Type': 'text/csv;charset=UTF-8', 'Content-Disposition': 'attachment; filename="laslog-audit.csv"', 'X-Export-Id': id } }) })
  await form(page); const button = page.getByRole('button', { name: '明确生成并下载普通日志' }); await expect(button).toBeDisabled(); expect(commands).toBe(0); await confirm(page).check(); await page.getByLabel('精确动作代码', { exact: false }).fill('SERVER_ARCHIVED'); await expect(confirm(page)).not.toBeChecked(); await page.getByLabel('精确动作代码', { exact: false }).fill(''); await confirm(page).check(); const downloaded = page.waitForEvent('download'); await button.click(); const file = await downloaded; expect(file.suggestedFilename()).toBe('laslog-audit.csv'); expect(await file.failure()).toBeNull(); await expect(page.getByText('普通日志文件已生成', { exact: false })).toBeVisible(); expect(commands).toBe(1); await expect(confirm(page)).not.toBeChecked()
})
test('password refusal never downloads or replays an export after authentication return or reload', async ({ page }) => {
  await identity(page); let commands = 0; let downloads = 0; page.on('download', () => downloads++)
  await page.route('**/api/v1/admin/audit/export', route => { commands++; return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) })
  await form(page); await confirm(page).check(); await page.getByRole('button', { name: '明确生成并下载普通日志' }).click(); await expect(page.getByText('导出需要当前浏览器登录', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(downloads).toBe(0); await page.reload(); expect(commands).toBe(1)
})
test('aggregate protection counts and native export controls wrap on mobile with large text and keyboard', async ({ page }) => {
  await identity(page); let reads = 0
  await page.route('**/api/v1/admin/retention/status', route => { reads++; return route.fulfill({ json: { data: { policyVersion: 'w07-o1', notificationDays: 90, historyDays: 90, sharedCompletedAt: null, securityCompletedAt: null, lastFailedAt: null, legacyNotifications: '1', dueNotifications: '0', dueAudits: '9007199254740993', pinnedAudits: '1', dueEndedSessions: '2', pinnedEndedSessions: '2', subject: 'private actor' } } }) })
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/admin/audit'); expect(reads).toBe(0); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByRole('button', { name: '检查共享保留清理状态' }).click(); await expect(page.getByText('审计到期 9007199254740993', { exact: false })).toBeVisible(); await expect(page.getByText('private actor')).toHaveCount(0); const summary = page.getByText('按时间范围导出普通操作日志 CSV', { exact: true }); await summary.focus(); await page.keyboard.press('Enter'); await expect(page.getByLabel('导出开始时间', { exact: false })).toBeVisible(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('an HTML fallback or invalid file never masquerades as an exported empty log', async ({ page }) => {
  await identity(page); let downloads = 0; let commands = 0; page.on('download', () => downloads++)
  await page.route('**/api/v1/admin/audit/export', route => { commands++; return route.fulfill({ body: '<html>not a log</html>', contentType: 'text/html' }) }); await form(page); await confirm(page).check(); await page.getByRole('button', { name: '明确生成并下载普通日志' }).click(); await expect(page.getByText('清理状态或导出文件尚未确认', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(downloads).toBe(0); await expect(confirm(page)).not.toBeChecked()
})
