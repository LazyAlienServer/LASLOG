import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { impactReading, inspectImpact } from '../fixtures/operation-impact'
import { directEntitlementFixture, governanceTargetFixture } from '../fixtures/entitlement-governance'
import { managedFixture, principalId, serverFixture, serverFixtureTime, serverId } from '../fixtures/servers'
import { applicationId } from '../fixtures/whitelist-applications'
import { entitlementId } from '../fixtures/whitelist-review'
const confirmation = /确认将此权益动作/
async function identity(page: Page, withEntitlement = false) {
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/removal-impact`, route => route.fulfill({ json: impactReading('SERVER_ENTITLEMENT_REMOVE', serverId, entitlementId, ['0', '0'], [{ code: 'REMOVE_EXACT_ENTITLEMENT', kind: 'CHANGE' }, { code: 'OTHER_ENTITLEMENT_SUPPORT', kind: 'PRESERVED', count: 1 }]) }))
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId, relationship: 'MEMBER', administrator: false, revision: '3', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(false) } }))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: serverFixture('3') }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/targets?*`, route => {
    expect(new URL(route.request().url()).searchParams.get('q')).toBe('@selected-member')
    return route.fulfill({ json: { data: { items: [governanceTargetFixture().person], nextCursor: null } } })
  })
  await page.route(`**/api/v1/servers/${serverId}/entitlements/targets/${principalId}`, route => route.fulfill({ json: { data: governanceTargetFixture(withEntitlement) } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: directEntitlementFixture() }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/me`, route => route.fulfill({ json: { data: [directEntitlementFixture()] } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/me`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: directEntitlementFixture() }))
}
async function openEntitlements(page: Page) { await page.goto('/manage/servers'); await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByLabel('选择受管服务器').selectOption(serverId); await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await page.getByRole('button', { name: '权益与冷却', exact: true }).click() }
async function chooseGrantTarget(page: Page) { await expect(page.getByLabel('权益目标 LAS LOG 主体引用')).toHaveCount(0); await page.getByLabel('按 @handle 或昵称查找权益目标').fill('@selected-member'); await page.getByRole('button', { name: '搜索权益目标' }).click(); await page.getByRole('button', { name: '选择 @selected-member' }).click(); await page.getByRole('button', { name: '检查目标与当前权益' }).click() }
async function inspectTarget(page: Page) { await openEntitlements(page); await chooseGrantTarget(page) }
async function inspectRemoval(page: Page) { await openEntitlements(page); await page.getByLabel('权益管理操作').selectOption('REMOVE'); await page.getByLabel('权益目标 LAS LOG 主体引用').fill(principalId); await page.getByRole('button', { name: '明确检查权益目标' }).click(); await page.getByLabel('目标的权益记录').selectOption(entitlementId); await page.getByRole('button', { name: '明确检查指定权益详情' }).click() }
async function inspectOwn(page: Page) { await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人独立白名单权益' }).click(); await page.getByLabel('本人权益记录', { exact: true }).selectOption(entitlementId); await page.getByRole('button', { name: '明确读取本人权益详情' }).click() }
test('direct member grant is explicit, versioned and independent of password and paused intake', async ({ page }) => {
  await page.clock.setFixedTime(new Date(serverFixtureTime))
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}`, route => route.request().method() === 'GET' ? route.fulfill({ headers: { ETag: '"v3"' }, json: serverFixture('3') }) : route.fulfill({ headers: { ETag: '"v4"' }, json: { ...serverFixture('4'), name: 'Updated server' } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v4"'); expect(route.request().headers()['idempotency-key']).toMatch(/^[a-f0-9-]{36}$/); expect(route.request().postDataJSON()).toEqual({ principalId, expiresAt: null, reason: 'reason', confirmed: true }); return route.fulfill({ json: { data: { entitlementId, repeated: false } } }) })
  await inspectTarget(page); expect(commands).toBe(0); await page.getByLabel('直接授予理由（必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: confirmation }).check()
  await page.getByRole('button', { name: '配置与管理员', exact: true }).click(); await page.getByLabel('服务器名称（1–64字符）', { exact: true }).fill('Updated server'); await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByRole('button', { name: '明确保存服务器配置' }).click(); await expect(page.getByText('已保存名称：Updated server', { exact: true })).toBeVisible(); await expect(page.getByRole('checkbox', { name: confirmation })).toHaveCount(0); await page.getByRole('button', { name: '权益与冷却', exact: true }).click(); await expect(page.getByRole('button', { name: '检查目标与当前权益' })).toHaveCount(0); expect(commands).toBe(0)
  await page.route(`**/api/v1/servers/${serverId}/entitlements/targets/${principalId}`, route => route.fulfill({ json: { data: { ...governanceTargetFixture(), serverRevision: '4' } } })); await chooseGrantTarget(page); await page.getByLabel('直接授予理由（必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByLabel('直接授予到期时间（可选，UTC Z）').fill('2099-01-01T00:00:00Z'); await expect(page.getByRole('checkbox', { name: confirmation })).not.toBeChecked(); await page.getByLabel('直接授予到期时间（可选，UTC Z）').fill(''); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确直接授予成员权益' }).click(); await expect(page.getByText('独立成员权益已直接授予', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('pending blocks bypass while existing effective sources allow explicit independent grant', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/entitlements/targets/${principalId}`, route => route.fulfill({ json: { data: { ...governanceTargetFixture(), pendingApplicationId: applicationId } } }))
  await inspectTarget(page); await page.getByLabel('直接授予理由（必填，最多512字符）').fill('reason'); await expect(page.getByRole('checkbox', { name: confirmation })).toBeDisabled(); await expect(page.getByText(`有待处理申请：${applicationId}，不能直接授予。`, { exact: true })).toBeVisible()
  await page.route(`**/api/v1/servers/${serverId}/entitlements/targets/${principalId}`, route => route.fulfill({ json: { data: governanceTargetFixture(true) } })); await page.getByRole('button', { name: '检查目标与当前权益' }).click(); await expect(page.getByRole('checkbox', { name: confirmation })).toBeEnabled()
})
test('administrative removal requires exact inspection, handles password refusal and never auto-runs on return', async ({ page }) => {
  await identity(page, true); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/remove`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ reason: 'correction', confirmed: true }); return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) })
  await inspectRemoval(page); await page.getByLabel('行政移除理由（必填，最多512字符）').fill('correction'); await inspectImpact(page); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确行政移除指定权益' }).click(); await expect(page.getByText('行政移除需要当前浏览器登录最近15分钟的密码证据', { exact: false })).toBeVisible(); expect(commands).toBe(1); await page.reload(); await expect(page.getByRole('heading', { name: '受管服务器配置' })).toBeVisible(); expect(commands).toBe(1); await expect(page.getByRole('button', { name: '明确行政移除指定权益' })).toHaveCount(0)
})
test('successful removal reports immutable ending and unavailable email without claiming delivery', async ({ page }) => {
  await identity(page, true)
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/remove`, route => route.fulfill({ json: { data: directEntitlementFixture('ADMINISTRATIVE_REMOVAL') } }))
  await inspectRemoval(page); await page.getByLabel('行政移除理由（必填，最多512字符）').fill('correction'); await inspectImpact(page); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确行政移除指定权益' }).click(); await expect(page.getByText('行政移除已确认，同服务器重新申请冷却7天', { exact: false })).toBeVisible(); await expect(page.getByText('原始结束理由：correction', { exact: true })).toBeVisible(); await expect(page.getByText('邮件渠道不可用（CHANNEL_UNAVAILABLE）', { exact: false })).toBeVisible()
})
test('owner surrender warns and sends only checked-version confirmation without extra password', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/surrender`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ confirmed: true }); return route.fulfill({ json: { data: directEntitlementFixture('VOLUNTARY_SURRENDER') } }) })
  await inspectOwn(page); expect(commands).toBe(0); await expect(page.getByText('主动放弃不可撤销', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确放弃本人权益' })).toBeDisabled(); await page.getByRole('checkbox', { name: /确认主动放弃这份本人权益/ }).check(); await page.getByRole('button', { name: '明确放弃本人权益' }).click(); await expect(page.getByText('本人权益已主动放弃，不新增申请冷却', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确放弃本人权益' })).toHaveCount(0); expect(commands).toBe(1)
})
test('surrender conflicts clear detail and require a fresh read without retry', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/surrender`, route => { commands++; return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await inspectOwn(page); await page.getByRole('checkbox', { name: /确认主动放弃这份本人权益/ }).check(); await page.getByRole('button', { name: '明确放弃本人权益' }).click(); await expect(page.getByText('权益版本、到期或状态已变化', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确放弃本人权益' })).toHaveCount(0); expect(commands).toBe(1)
})
test('grant reasons are escaped, keyboard usable and wrap at mobile large text and landscape', async ({ page }) => {
  await identity(page, true); const literal = '<img src=x onerror="window.__entitlementExecuted=true">'
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}`, route => { const row = directEntitlementFixture(); return route.fulfill({ headers: { ETag: '"v0"' }, json: { ...row, grant: { ...row.grant, reason: literal } } }) })
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspectRemoval(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await expect(page.getByText(`原始授予理由：${literal}`, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__entitlementExecuted'))).toBe(false); await page.getByLabel('行政移除理由（必填，最多512字符）').fill('reason'); await inspectImpact(page); await expect(page.getByRole('checkbox', { name: confirmation })).toBeEnabled(); await page.getByRole('checkbox', { name: confirmation }).focus(); await page.keyboard.press('Space'); await expect(page.getByRole('checkbox', { name: confirmation })).toBeChecked(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
test('mismatched entitlement ETag never enables ending or changes another target', async ({ page }) => {
  await identity(page, true); await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}`, route => route.fulfill({ headers: { ETag: '"v9"' }, json: directEntitlementFixture() }))
  await inspectRemoval(page); await expect(page.getByText('权益管理状态暂时无法确认', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确行政移除指定权益' })).toHaveCount(0)
})
test('qualified visitor grant is explicit and never sends a client qualification claim', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/entitlements/targets/${principalId}`, route => route.fulfill({ json: { data: { ...governanceTargetFixture(), member: false, visitorQualified: true } } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements`, route => { commands++; expect(route.request().postDataJSON()).toEqual({ principalId, expiresAt: null, reason: 'visitor', confirmed: true }); return route.fulfill({ json: { data: { entitlementId, repeated: false } } }) })
  await inspectTarget(page); await expect(page.getByText('独立访客资格：当前存在支持', { exact: false })).toBeVisible(); await page.getByLabel('直接授予理由（必填，最多512字符）').fill('visitor'); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确直接授予访客权益' }).click(); await expect(page.getByText('独立访客权益已直接授予', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('visitor-origin terminal entitlement remains ended and explains promotion nonconversion', async ({ page }) => {
  await identity(page); const ended = directEntitlementFixture('VISITOR_ACCESS_ENDED')
  await page.route(`**/api/v1/servers/${serverId}/entitlements/me`, route => route.fulfill({ json: { data: [ended] } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/me`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: ended }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspectOwn(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await expect(page.getByText('升级成员不转换此来源', { exact: false })).toBeVisible(); await expect(page.getByText('VISITOR_ACCESS_ENDED', { exact: false }).first()).toBeVisible(); await expect(page.getByRole('button', { name: '明确放弃本人权益' })).toHaveCount(0); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
test('support loss returned during removal is not presented as an administrative removal or cooldown', async ({ page }) => {
  await identity(page, true); const active = { ...directEntitlementFixture(), eligibility: 'VISITOR' }
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: active }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/remove`, route => route.fulfill({ json: { data: directEntitlementFixture('VISITOR_ACCESS_ENDED') } }))
  await inspectRemoval(page); await page.getByLabel('行政移除理由（必填，最多512字符）').fill('reason'); await inspectImpact(page); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确行政移除指定权益' }).click(); await expect(page.getByText('未执行行政移除、不新增冷却', { exact: false })).toBeVisible(); await expect(page.getByText('行政移除已确认，同服务器重新申请冷却7天', { exact: false })).toHaveCount(0)
})
test('pending ending displays separate execution state and checks the receipt without resubmitting', async ({ page }) => {
  await page.clock.install()
  await identity(page, true); let endings = 0; let reads = 0
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/remove`, route => { endings++; return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: directEntitlementFixture('ADMINISTRATIVE_REMOVAL') } }) })
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/execution`, route => { reads++; return route.fulfill({ json: { data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' } } }) })
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspectRemoval(page); await page.getByLabel('行政移除理由（必填，最多512字符）').fill('reason'); await inspectImpact(page); await page.getByRole('checkbox', { name: confirmation }).check(); await page.getByRole('button', { name: '明确行政移除指定权益' }).click()
  await expect(page.getByText('游戏执行待确认', { exact: false })).toBeVisible(); expect(reads).toBe(0); expect(endings).toBe(1)
  await page.clock.fastForward(3_100)
  await expect(page.getByText('本次权益结束的游戏执行回执已确认', { exact: false })).toBeVisible()
  await page.clock.fastForward(30_000)
  expect(reads).toBe(1); expect(endings).toBe(1)
  await page.addStyleTag({ content: ':root { font-size: 24px; }' }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
test('own pending execution read failure stays unknown and does not repeat surrender', async ({ page }) => {
  await identity(page); let endings = 0; let reads = 0
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/surrender`, route => { endings++; return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: directEntitlementFixture('VOLUNTARY_SURRENDER') } }) })
  await page.route(`**/api/v1/servers/${serverId}/entitlements/${entitlementId}/execution/me`, route => { reads++; return route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }) })
  await inspectOwn(page); await page.getByRole('checkbox', { name: /确认主动放弃这份本人权益/ }).check(); await page.getByRole('button', { name: '明确放弃本人权益' }).click(); await expect(page.getByText('游戏执行待确认', { exact: false })).toBeVisible()
  await page.getByRole('button', { name: '读取本次权益结束的游戏执行状态' }).click(); await expect(page.getByText('游戏执行状态暂时无法确认', { exact: false })).toBeVisible(); await expect(page.getByText('本次权益结束的游戏执行回执已确认', { exact: false })).toHaveCount(0); expect(reads).toBe(1); expect(endings).toBe(1)
})
