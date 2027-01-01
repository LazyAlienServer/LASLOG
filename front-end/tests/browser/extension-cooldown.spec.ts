import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { finiteEntitlementFixture, extensionFixture, cooldownFixture, extensionId } from '../fixtures/extension-cooldown'
import { governanceTargetFixture } from '../fixtures/entitlement-governance'
import { managedFixture, principalId, serverId, serverFixture, serverFixtureTime } from '../fixtures/servers'
import { entitlementId } from '../fixtures/whitelist-review'
async function identity(page: Page, platform = true) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId, relationship: 'MEMBER', administrator: platform, revision: '3', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(platform) } }))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: serverFixture('3') }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/targets/${principalId}`, route => route.fulfill({ json: { data: { ...governanceTargetFixture(), entitlements: [finiteEntitlementFixture()] } } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: finiteEntitlementFixture() }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/extensions`, route => route.fulfill({ json: { data: [extensionFixture()] } }))
  await page.route(`**/api/v1/admin/servers/${serverId}/cooldowns/targets/${principalId}`, route => route.fulfill({ json: { data: cooldownFixture() } }))
}
async function managed(page: Page) { await page.goto('/manage/servers'); await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByLabel('选择受管服务器').selectOption(serverId); await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await page.getByRole('button', { name: '权益与冷却', exact: true }).click() }
async function inspectExtension(page: Page) {
  await page.clock.setFixedTime(new Date(serverFixtureTime))
  await managed(page)
  await page.getByLabel('权益管理操作').selectOption('EXTEND')
  await page.getByLabel('权益目标 LAS LOG 主体引用').fill(principalId)
  await page.getByRole('button', { name: '明确检查权益目标' }).click()
  await page.getByLabel('目标的权益记录').selectOption(entitlementId)
  await page.getByRole('button', { name: '明确检查指定权益详情' }).click()
}
async function inspectCooldown(page: Page) { await managed(page); await page.getByLabel('冷却目标 LAS LOG 主体引用').fill(principalId); await page.getByRole('button', { name: '明确检查申请冷却来源' }).click() }
test('direct extension is checked-version explicit and allows indefinite without additional password', async ({ page }) => {
  await identity(page, false); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/extend`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ expiresAt: null, reason: 'extension reason', confirmed: true }); return route.fulfill({ json: { data: { ...finiteEntitlementFixture(), revision: '1', expiresAt: null } } }) })
  await inspectExtension(page); await page.getByLabel('直接延长理由（必填，最多512字符）').fill('extension reason'); await expect(page.getByRole('button', { name: '明确直接延长指定权益' })).toBeDisabled(); await page.getByRole('checkbox', { name: '明确将定期权益改为无限期。' }).check(); await page.getByRole('checkbox', { name: /确认将此权益动作/ }).check(); await page.getByRole('button', { name: '明确直接延长指定权益' }).click(); await expect(page.getByText('权益已明确延长，原授予与申请历史保持不变', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('later expiry and mode changes require new confirmation and conflicts require reinspection', async ({ page }) => {
  await identity(page); let commands = 0; await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/extend`, route => { commands++; return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await inspectExtension(page); await page.getByLabel('直接延长理由（必填，最多512字符）').fill('reason'); await page.getByLabel('延长后的到期时间（UTC Z，须晚于原到期）').fill('2026-12-01T00:00:00Z'); await expect(page.getByRole('checkbox', { name: /确认将此权益动作/ })).toBeDisabled(); await page.getByLabel('延长后的到期时间（UTC Z，须晚于原到期）').fill('2027-02-01T00:00:00Z'); await page.getByRole('checkbox', { name: /确认将此权益动作/ }).check(); await page.getByRole('checkbox', { name: '明确将定期权益改为无限期。' }).check(); await expect(page.getByRole('checkbox', { name: /确认将此权益动作/ })).not.toBeChecked(); await page.getByRole('checkbox', { name: /确认将此权益动作/ }).check(); await page.getByRole('button', { name: '明确直接延长指定权益' }).click(); await expect(page.getByText('目标、版本、待处理申请或权益状态已变化', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('extension history reasons are escaped and controls remain keyboard usable with mobile large text', async ({ page }) => {
  await identity(page); const literal = '<img src=x onerror="window.__extensionExecuted=true">'; await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/extensions`, route => route.fulfill({ json: { data: [{ ...extensionFixture(), reason: literal }] } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspectExtension(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByRole('button', { name: '明确读取权益延长历史' }).click(); await expect(page.getByText(`延长理由：${literal}`, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__extensionExecuted'))).toBe(false); await page.getByRole('checkbox', { name: '明确将定期权益改为无限期。' }).focus(); await page.keyboard.press('Space'); await expect(page.getByRole('checkbox', { name: '明确将定期权益改为无限期。' })).toBeChecked(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
test('platform-only cooldown ending binds exact inspected digest and version then invalidates management snapshots', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/admin/servers/${serverId}/cooldowns/targets/${principalId}/end`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v3"'); expect(route.request().postDataJSON()).toEqual({ reason: 'waive inspected', confirmed: true, expectedImpactDigest: 'a'.repeat(64) }); return route.fulfill({ json: { data: { overrideId: extensionId, endedSources: 1 } } }) })
  await inspectCooldown(page); expect(commands).toBe(0); await page.getByLabel('提前结束冷却理由（必填，最多512字符）').fill('waive inspected'); await page.getByRole('checkbox', { name: /确认只提前结束上述已检查/ }).check(); await page.getByRole('button', { name: '明确提前结束已检查冷却' }).click(); await expect(page.getByText('已检查的精确冷却来源已提前结束', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确提前结束已检查冷却' })).toHaveCount(0); expect(commands).toBe(1)
})
test('password refusal clears cooldown inspection and return never automatically repeats the command', async ({ page }) => {
  await identity(page); let commands = 0; await page.route(`**/api/v1/admin/servers/${serverId}/cooldowns/targets/${principalId}/end`, route => { commands++; return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) })
  await inspectCooldown(page); await page.getByLabel('提前结束冷却理由（必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: /确认只提前结束上述已检查/ }).check(); await page.getByRole('button', { name: '明确提前结束已检查冷却' }).click(); await expect(page.getByText('提前结束冷却需要当前浏览器登录最近15分钟密码证据', { exact: false })).toBeVisible(); expect(commands).toBe(1); await page.reload(); await expect(page.getByRole('heading', { name: '受管服务器配置' })).toBeVisible(); expect(commands).toBe(1)
})
test('scoped administrators never see cooldown override and a malformed snapshot cannot be confirmed', async ({ page }) => {
  await identity(page, false); await managed(page); await expect(page.getByRole('heading', { name: '平台管理员申请冷却治理' })).toHaveCount(0)
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(true) } })); await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await page.route(`**/api/v1/admin/servers/${serverId}/cooldowns/targets/${principalId}`, route => route.fulfill({ json: { data: { ...cooldownFixture(), serverRevision: 3 } } })); await page.getByLabel('冷却目标 LAS LOG 主体引用').fill(principalId); await page.getByRole('button', { name: '明确检查申请冷却来源' }).click(); await expect(page.getByText('申请冷却暂时无法确认', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确提前结束已检查冷却' })).toHaveCount(0)
})
test('cooldown reason changes clear confirmation and conflict never silently retries', async ({ page }) => {
  await identity(page); let commands = 0; await page.route(`**/api/v1/admin/servers/${serverId}/cooldowns/targets/${principalId}/end`, route => { commands++; return route.fulfill({ status: 409, json: { error: { code: 'STATE_CONFLICT' } } }) })
  await inspectCooldown(page); await page.getByLabel('提前结束冷却理由（必填，最多512字符）').fill('first reason'); await page.getByRole('checkbox', { name: /确认只提前结束上述已检查/ }).check(); await page.getByLabel('提前结束冷却理由（必填，最多512字符）').fill('changed reason'); await expect(page.getByRole('checkbox', { name: /确认只提前结束上述已检查/ })).not.toBeChecked(); await page.getByRole('checkbox', { name: /确认只提前结束上述已检查/ }).check(); await page.getByRole('button', { name: '明确提前结束已检查冷却' }).click(); await expect(page.getByText('冷却来源、期限或服务器版本已变化', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('owner reads extension history through own route without gaining extension controls', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/entitlements/me`, route => route.fulfill({ json: { data: [finiteEntitlementFixture()] } })); await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/me`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: finiteEntitlementFixture() })); await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/extensions/me`, route => route.fulfill({ json: { data: [extensionFixture()] } }))
  await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人独立白名单权益' }).click(); await page.getByLabel('本人权益记录', { exact: true }).selectOption(entitlementId); await page.getByRole('button', { name: '明确读取本人权益详情' }).click(); await page.getByRole('button', { name: '明确读取权益延长历史' }).click(); await expect(page.getByText('延长理由：extension reason', { exact: true })).toBeVisible(); await expect(page.getByRole('button', { name: '明确直接延长指定权益' })).toHaveCount(0)
})
