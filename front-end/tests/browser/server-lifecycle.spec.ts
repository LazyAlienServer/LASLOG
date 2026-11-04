import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { managedFixture, principalId, serverFixture, serverId } from '../fixtures/servers'
import { applicationFixture, applicationId, applicationsFixture } from '../fixtures/whitelist-applications'
const confirmation = /确认按已检查服务器版本/
async function setup(page: Page, archived = false, platform = true) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(platform) } }))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: { ...serverFixture(), state: archived ? 'ARCHIVED' : 'ACTIVE', intake: 'PAUSED' } }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/servers/${serverId}/lifecycle-history`, route => route.fulfill({ json: { data: [] } }))
}
async function inspect(page: Page) { await page.goto('/manage/servers'); await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByLabel('选择受管服务器').selectOption(serverId); await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await page.getByRole('button', { name: '生命周期', exact: true }).click() }
test('archive is explicit versioned reason confirmation and reports closures without game ack or cooldown', async ({ page }) => {
  await setup(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/archive`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ reason: 'reason', confirmed: true }); return route.fulfill({ json: { data: { serverId, state: 'ARCHIVED', intake: 'PAUSED', revision: '1', changed: true, closedApplications: 2, emailStatus: 'CHANNEL_UNAVAILABLE' } } }) })
  await inspect(page); expect(commands).toBe(0); await page.getByLabel('归档服务器理由（必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByLabel('归档服务器理由（必填，最多512字符）').fill('new'); await expect(page.getByRole('checkbox', { name: confirmation })).not.toBeChecked(); await page.getByLabel('归档服务器理由（必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确归档服务器', exact: true }).click(); await expect(page.getByText('本次关闭2份待审申请', { exact: false })).toBeVisible(); await expect(page.getByText('未新增申请冷却', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('archived page keeps ban governance while restoration leaves intake paused', async ({ page }) => {
  await setup(page, true); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/restore`, route => { commands++; return route.fulfill({ json: { data: { serverId, state: 'ACTIVE', intake: 'PAUSED', revision: '1', changed: true, closedApplications: 0, emailStatus: 'CHANNEL_UNAVAILABLE' } } }) })
  await inspect(page); await expect(page.getByText('服务器已归档，普通配置与新增／延长白名单不可用', { exact: false })).toBeVisible(); await expect(page.getByLabel('服务器配置操作')).toHaveCount(0); await expect(page.getByLabel('权益目标 LAS LOG 主体引用')).toHaveCount(0); await page.getByRole('button', { name: '封禁与申诉', exact: true }).click(); await expect(page.getByText('服务器封禁与申诉', { exact: false }).first()).toBeVisible(); await page.getByRole('button', { name: '生命周期', exact: true }).click(); await page.getByLabel('恢复服务器理由（必填，最多512字符）').fill('restore'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确恢复服务器', exact: true }).click(); await expect(page.getByText('申请入口PAUSED', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('password refusal or stale version discards inspection and never replays after navigation', async ({ page }) => {
  await setup(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/archive`, route => { commands++; return route.fulfill({ status: commands === 1 ? 403 : 412, json: { error: { code: commands === 1 ? 'RECENT_AUTHENTICATION_REQUIRED' : 'VERSION_CONFLICT' } } }) })
  await inspect(page); await page.getByLabel('归档服务器理由（必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确归档服务器', exact: true }).click(); await expect(page.getByText('归档与恢复均需要当前浏览器登录最近15分钟密码证据', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确归档服务器', exact: true })).toHaveCount(0); await page.reload(); expect(commands).toBe(1); await inspect(page); await page.getByLabel('归档服务器理由（必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确归档服务器', exact: true }).click(); await expect(page.getByText('生命周期状态或版本无法确认', { exact: false })).toBeVisible(); expect(commands).toBe(2)
})
test('scoped administrator sees escaped lifecycle history but no lifecycle command', async ({ page }) => {
  await setup(page, true, false); const literal = '<img src=x onerror="window.__lifecycleExecuted=true">'
  await page.route(`**/api/v1/servers/${serverId}/lifecycle-history`, route => route.fulfill({ json: { data: [{ eventId: principalId, action: 'ARCHIVE', actorPrincipalId: principalId, reason: literal, revision: '1', closedApplications: 0, emailStatus: 'CHANNEL_UNAVAILABLE', occurredAt: '2026-10-20T00:00:00Z' }] } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspect(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); const button = page.getByRole('button', { name: '明确读取服务器生命周期历史' }); await button.focus(); await page.keyboard.press('Enter'); await expect(page.getByText(`生命周期理由：${literal}`, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__lifecycleExecuted'))).toBe(false); await expect(page.getByRole('button', { name: '明确恢复服务器', exact: true })).toHaveCount(0); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
test('archived own application history shows closure without rejection or withdrawal cooldown', async ({ page }) => {
  await setup(page); const row = { ...applicationFixture('CLOSED'), endReason: 'SERVER_ARCHIVED' }
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), intake: 'PAUSED', items: [row] } } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: row }))
  await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText('SERVER_ARCHIVED', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确撤回本人申请' })).toHaveCount(0); await expect(page.getByText('同服务器重新申请冷却至', { exact: false })).toHaveCount(0)
})
test('archive pending execution stays visible after checked server is cleared and status reads never resubmit archive', async ({ page }) => {
  await setup(page); let commands = 0; let reads = 0
  await page.route(`**/api/v1/servers/${serverId}/archive`, route => { commands++; return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: { serverId, state: 'ARCHIVED', intake: 'PAUSED', revision: '1', changed: true, closedApplications: 0, emailStatus: 'CHANNEL_UNAVAILABLE' } } }) })
  await page.route(`**/api/v1/servers/${serverId}/execution`, route => { reads++; return route.fulfill({ json: { data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' } } }) })
  await inspect(page); await page.getByLabel('归档服务器理由（必填，最多512字符）').fill('archive'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确归档服务器', exact: true }).click(); await expect(page.getByText('游戏执行待确认', { exact: false })).toBeVisible(); expect(reads).toBe(0)
  await page.getByRole('button', { name: '读取此范围的游戏执行状态' }).click(); await expect(page.getByText('此范围已记录的游戏执行指令均有回执', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(reads).toBe(1)
})
