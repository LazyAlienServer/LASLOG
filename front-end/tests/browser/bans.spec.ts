import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { impactReading, inspectImpact } from '../fixtures/operation-impact'
import { banFixture, appealFixture, banTargetFixture, ownAppealsFixture, banId, appealId } from '../fixtures/bans'
import { managedFixture, principalId, serverId, serverFixture } from '../fixtures/servers'
import { applicationsFixture, applicationId } from '../fixtures/whitelist-applications'
import { reviewedFixture } from '../fixtures/whitelist-review'
import { queuePage, queueRecord } from '../fixtures/server-queues'
async function identity(page: Page) {
  await page.route(`**/api/v1/servers/${serverId}/bans/targets/${principalId}/impact`, route => route.fulfill({ json: impactReading('SERVER_BAN', serverId, principalId, ['3'], [{ code: 'BLOCK_SERVER_ADMISSION', kind: 'CHANGE' }, { code: 'GAME_EXECUTION', kind: 'UNKNOWN' }]) }))
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } })); await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } })); await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } })); await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(false) } })); await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: serverFixture('3') })); await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/servers/${serverId}/bans/targets/${principalId}`, route => route.fulfill({ json: { data: { ...banTargetFixture(), items: [banFixture()] } } })); await page.route(`**/api/v1/servers/${serverId}/bans/${banId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: banFixture() })); await page.route(`**/api/v1/servers/${serverId}/bans/me`, route => route.fulfill({ json: { data: [banFixture()] } })); await page.route(`**/api/v1/servers/${serverId}/bans/${banId}/appeals/me`, route => route.fulfill({ json: { data: ownAppealsFixture() } })); await page.route(`**/api/v1/servers/${serverId}/appeals/review-queue`, route => route.fulfill({ json: { data: [appealFixture()] } })); await page.route(`**/api/v1/servers/${serverId}/appeals/${appealId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: appealFixture() })); await page.route(`**/api/v1/servers/${serverId}/appeals/${appealId}/me`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: appealFixture() }))
}
async function managed(page: Page) {
  await page.route(/\/api\/v1\/manage\/servers\/bans(?:\?|$)/, route => route.fulfill({ json: queuePage([queueRecord(banId, 'ACTIVE')]) }))
  await page.goto(`/manage/servers?serverId=${serverId}`)
  await page.getByRole('button', { name: '封禁', exact: true }).click()
}
async function target(page: Page) {
  await page.getByRole('button', { name: '创建此服封禁' }).click()
  await page.getByLabel('封禁目标 LAS LOG 主体引用').fill(principalId)
  await page.getByRole('button', { name: '明确检查封禁目标' }).click()
}
async function lift(page: Page) { await managed(page); await page.getByRole('button', { name: '查看详情' }).click() }
async function own(page: Page) { await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人服务器封禁' }).click(); await page.getByLabel('本人封禁记录', { exact: true }).selectOption(banId); await page.getByRole('button', { name: '明确读取本人封禁与申诉状态' }).click() }
test('ended own appeal shows erased statement and note distinctly from absent input', async ({ page }) => {
  await identity(page); const ban = { ...banFixture('LIFTED'), reason: null, endingReason: null, expiredTextFields: ['reason', 'endingReason'] }; const appeal = { ...appealFixture('REJECTED'), statement: null, note: null, expiredTextFields: ['statement', 'note'] }
  await page.route(`**/api/v1/servers/${serverId}/bans/me`, route => route.fulfill({ json: { data: [ban] } })); await page.route(`**/api/v1/servers/${serverId}/bans/${banId}/appeals/me`, route => route.fulfill({ json: { data: { ban, items: [appeal], cooldownUntil: null } } })); await page.route(`**/api/v1/servers/${serverId}/appeals/${appealId}/me`, route => route.fulfill({ headers: { ETag: '"v1-text3"' }, json: appeal })); await own(page); await expect(page.getByText('文字已按保留规则清理', { exact: true })).toHaveCount(2); await page.getByLabel('本人申诉历史', { exact: true }).selectOption(appealId); await page.getByRole('button', { name: '明确读取本人申诉详情' }).click(); await expect(page.getByText('文字已按保留规则清理', { exact: false })).toHaveCount(4); await expect(page.getByRole('button', { name: '明确撤回本人申诉' })).toHaveCount(0); await expect(page.getByRole('button', { name: '明确提交本人申诉' })).toBeDisabled()
})
async function review(page: Page) {
  await page.route(/\/api\/v1\/manage\/servers\/appeals(?:\?|$)/, route => route.fulfill({ json: queuePage([queueRecord(appealId, 'SUBMITTED', { relatedId: banId })]) }))
  await page.goto(`/manage/servers?serverId=${serverId}`)
  await page.getByRole('button', { name: '申诉', exact: true }).click()
  await page.getByRole('button', { name: '查看详情' }).click()
}
test('ban creation is explicit checked target/server version and requires no extra password', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/bans/targets/${principalId}`, route => route.fulfill({ json: { data: banTargetFixture() } })); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/bans`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v3"'); expect(route.request().headers()['idempotency-key']).toMatch(/^[a-f0-9-]{36}$/); expect(route.request().postDataJSON()).toEqual({ principalId, reason: 'reason', expiresAt: null, confirmed: true }); return route.fulfill({ json: { data: { id: banId, repeated: false } } }) })
  await managed(page); await target(page); await page.getByLabel('封禁治理理由（必填，最多512字符）').fill('reason'); await inspectImpact(page)
  const confirmation = page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ })
  const expiry = page.getByLabel('封禁到期时间（可选，UTC Z）')
  await confirmation.check()
  await expiry.fill(new Date(Date.now() + 86_400_000).toISOString())
  await expect(confirmation).not.toBeChecked()
  await expiry.fill('')
  await inspectImpact(page)
  await confirmation.check()
  await page.getByRole('button', { name: '明确提交封禁治理动作' }).click(); await expect(page.getByText('封禁治理结果已确认：已创建封禁', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('self-target is visible as a prohibited operation and never becomes confirmed', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/bans/targets/${principalId}`, route => route.fulfill({ json: { data: { ...banTargetFixture(), selfTarget: true } } })); await managed(page); await target(page); await expect(page.getByText('目标为本人，禁止创建或解除本人封禁。', { exact: true })).toBeVisible(); await page.getByLabel('封禁治理理由（必填，最多512字符）').fill('reason'); await expect(page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ })).toBeDisabled()
})
test('manual lift password refusal discards inspection and never automatically runs on return', async ({ page }) => {
  await identity(page); let commands = 0; await page.route(`**/api/v1/servers/${serverId}/bans/${banId}/lift`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) }); await lift(page); await page.getByLabel('封禁治理理由（必填，最多512字符）').fill('lift reason'); await page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ }).check(); await page.getByRole('button', { name: '明确提交封禁治理动作' }).click(); await expect(page.getByText('解封或接受申诉需要当前登录最近15分钟密码证据', { exact: false })).toBeVisible(); expect(commands).toBe(1); await page.reload(); await expect(page.getByRole('heading', { name: '受管服务器配置' })).toBeVisible(); expect(commands).toBe(1)
})
test('owner explicitly submits appeal text against checked ban version without lifting restriction', async ({ page }) => {
  await identity(page); let commands = 0; await page.route(`**/api/v1/servers/${serverId}/bans/${banId}/appeals`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ statement: 'my appeal', confirmed: true }); return route.fulfill({ json: { data: { id: appealId, repeated: false } } }) }); await own(page); await page.getByLabel('申诉说明（必填，最多2000码点）').fill('my appeal'); await page.getByRole('checkbox', { name: /确认以本人账号对已检查的有效封禁/ }).check(); await page.getByRole('button', { name: '明确提交本人申诉' }).click(); await expect(page.getByText('申诉已提交', { exact: false })).toBeVisible(); await expect(page.getByText('提交不解除封禁', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('appeal withdrawal warns about seven days and MOOT result is not mislabelled withdrawal', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/bans/${banId}/appeals/me`, route => route.fulfill({ json: { data: ownAppealsFixture(true) } })); await page.route(`**/api/v1/servers/${serverId}/appeals/${appealId}/withdraw`, route => { expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ confirmed: true }); return route.fulfill({ json: { data: appealFixture('MOOT') } }) }); await own(page); await expect(page.getByRole('button', { name: '明确提交本人申诉' })).toBeDisabled(); await page.getByLabel('本人申诉历史', { exact: true }).selectOption(appealId); await page.getByRole('button', { name: '明确读取本人申诉详情' }).click(); await page.getByRole('checkbox', { name: /确认撤回本人申诉，并接受同一封禁7天/ }).check(); await page.getByRole('button', { name: '明确撤回本人申诉' }).click(); await expect(page.getByText('封禁已结束，申诉已无待决事项，不产生撤回冷却。', { exact: true })).toBeVisible()
})
test('appeal review binds both versions, decision changes clear confirmation, conflict never retries', async ({ page }) => {
  await identity(page); let commands = 0; await page.route(`**/api/v1/servers/${serverId}/appeals/${appealId}/review`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ decision: 'ACCEPT', note: 'reason', expectedBanRevision: '0', confirmed: true }); return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) }); await review(page); await page.getByLabel('申诉审核意见（拒绝必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ }).check(); await page.getByLabel('申诉审核决定', { exact: true }).selectOption('ACCEPT'); await expect(page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ })).not.toBeChecked(); await page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ }).check(); await page.getByRole('button', { name: '明确提交封禁治理动作' }).click(); await expect(page.getByText('封禁、申诉或作用域版本已变化', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('escaped private reasons and appeal text wrap with large mobile text, reduced motion and keyboard', async ({ page }) => {
  await identity(page); const literal = '<img src=x onerror="window.__banExecuted=true">'; await page.route(`**/api/v1/servers/${serverId}/bans/${banId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: { ...banFixture(), reason: literal } })); await page.route(`**/api/v1/servers/${serverId}/appeals/${appealId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: { ...appealFixture(), statement: literal } })); await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await review(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await expect(page.getByText(`封禁理由：${literal}`, { exact: true })).toBeVisible(); await expect(page.getByText(`申诉说明：${literal}`, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__banExecuted'))).toBe(false); await page.getByLabel('申诉审核意见（拒绝必填，最多512字符）').fill('reason'); await page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ }).focus(); await page.keyboard.press('Space'); await expect(page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ })).toBeChecked(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
test('system rejection shows exact causing ban without a made-up reviewer or reopen command', async ({ page }) => {
  await identity(page); const initial = reviewedFixture('REJECT', 'SERVER_BANNED'); const app = { ...initial, review: { ...initial.review, actorKind: 'SYSTEM', reviewerPrincipalId: null, banId } }; await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), items: [app] } } })); await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: app })); await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText(`SYSTEM因服务器封禁自动拒绝，封禁引用：${banId}。这不是人工审核，不会因解封重新打开。`, { exact: true })).toBeVisible(); await expect(page.getByRole('button', { name: '明确撤回本人申请' })).toHaveCount(0)
})
test('pending ban remains inspectable after management form clears and never automatically repeats creation', async ({ page }) => {
  await identity(page); let commands = 0; let reads = 0
  await page.route(`**/api/v1/servers/${serverId}/bans/targets/${principalId}`, route => route.fulfill({ json: { data: banTargetFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/bans`, route => { commands++; return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: { id: banId, repeated: false } } }) })
  await page.route(`**/api/v1/servers/${serverId}/bans/${banId}/execution`, route => { reads++; return route.fulfill({ json: { data: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' } } }) })
  await managed(page); await target(page); await page.getByLabel('封禁治理理由（必填，最多512字符）').fill('ban'); await inspectImpact(page); await page.getByRole('checkbox', { name: /确认对已检查的目标、封禁/ }).check(); await page.getByRole('button', { name: '明确提交封禁治理动作' }).click()
  await expect(page.getByText('游戏执行待确认', { exact: false })).toBeVisible(); expect(reads).toBe(0); await page.getByRole('button', { name: '读取此范围的游戏执行状态' }).click(); await expect(page.getByText('此范围已记录的游戏执行指令均有回执', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(reads).toBe(1)
})
