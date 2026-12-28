import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { applicationFixture, applicationId, applicationsFixture, checkedApplicationRules } from '../fixtures/whitelist-applications'
import { availableFixture, rulesId } from '../fixtures/server-rules'
import { managedFixture, principalId, serverFixture, serverId } from '../fixtures/servers'
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: checkedApplicationRules().preview }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: checkedApplicationRules().acceptance } }))
}
async function inspect(page: Page) { await page.goto('/server-rules'); await page.getByRole('button', { name: '读取可预览服务器' }).click(); await page.getByLabel('预览服务器', { exact: true }).selectOption(serverId); await page.getByRole('button', { name: '明确读取当前规则' }).click(); await expect(page.getByText('当前规则版本 1', { exact: true })).toBeVisible(); await page.getByRole('button', { name: '读取本人申请状态' }).click() }
test('expired historical statement is explicit with stable facts and no command on mobile', async ({ page }) => {
  await identity(page); const row = { ...applicationFixture('WITHDRAWN'), statement: null, expiredTextFields: ['statement'] }; let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), items: [row] } } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v1-text1"' }, json: row }))
  await page.route('**/api/v1/**/withdraw', route => { commands++; return route.fulfill({ status: 500 }) }); await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/server-rules'); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText('文字已按保留规则清理', { exact: true })).toBeVisible(); await expect(page.getByText('结束时间', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确撤回本人申请' })).toHaveCount(0); expect(commands).toBe(0); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0'); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})
test('old body ETag cannot confirm an expired detail and no automatic refetch occurs', async ({ page }) => {
  await identity(page); let reads = 0; const row = { ...applicationFixture('WITHDRAWN'), statement: null, expiredTextFields: ['statement'] }
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), items: [row] } } })); await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => { reads++; return route.fulfill({ headers: { ETag: '"v1"' }, json: row }) }); await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText('本人申请状态暂时无法确认', { exact: false })).toBeVisible(); expect(reads).toBe(1); await expect(page.getByText('文字已按保留规则清理', { exact: true })).toHaveCount(0)
})
test('initial submit is explicit, exact current-version and never grants game access', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: applicationsFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/applications`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v3"'); expect(route.request().postDataJSON()).toEqual({ statement: '加入理由', rulesId, rulesVersion: '1', confirmed: true }); return route.fulfill({ json: { data: { applicationId, repeated: false } } }) })
  await inspect(page); expect(commands).toBe(0); await page.getByLabel('申请说明（必填，最多2000字符）').fill('加入理由'); await expect(page.getByRole('button', { name: '明确提交初始申请' })).toBeDisabled(); await page.getByRole('checkbox', { name: /确认以本人账号/ }).check(); await page.getByRole('button', { name: '明确提交初始申请' }).click(); await expect(page.getByText('申请已提交', { exact: false })).toBeVisible(); expect(commands).toBe(1); expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('paused or cooldown state disables new submission and is clearly visible', async ({ page }) => {
  await identity(page); let paused = true
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), intake: paused ? 'PAUSED' : 'OPEN', cooldownUntil: paused ? null : '2027-01-01T00:00:00Z' } } }))
  await inspect(page); await expect(page.getByText('当前申请入口：暂停新申请', { exact: false })).toBeVisible(); await page.getByLabel('申请说明（必填，最多2000字符）').fill('reason'); await expect(page.getByRole('checkbox', { name: /确认以本人账号/ })).toBeDisabled()
  paused = false; await page.getByRole('button', { name: '读取本人申请状态' }).click(); await expect(page.getByText('同服务器重新申请冷却至', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确提交初始申请' })).toBeDisabled()
})
test('owned detail renders escaped immutable statement and withdraw uses application ETag even while paused', async ({ page }) => {
  await identity(page); let commands = 0; const statement = '<img src=x onerror="window.__applicationExecuted=true">'
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(true), intake: 'PAUSED' } } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: { ...applicationFixture(), statement } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}/withdraw`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ confirmed: true }); return route.fulfill({ json: { data: applicationFixture('WITHDRAWN') } }) })
  await inspect(page); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText(statement, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__applicationExecuted'))).toBe(false)
  await expect(page.getByRole('button', { name: '明确撤回本人申请' })).toBeDisabled(); await page.getByRole('checkbox', { name: /确认撤回这份本人待处理申请/ }).check(); await page.getByRole('button', { name: '明确撤回本人申请' }).click(); await expect(page.getByText('申请已撤回', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('conflicting submission keeps statement draft but discards checked eligibility and never retries', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: applicationsFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/applications`, route => { commands++; return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await inspect(page); await page.getByLabel('申请说明（必填，最多2000字符）').fill('保留的说明'); await page.getByRole('checkbox', { name: /确认以本人账号/ }).check(); await page.getByRole('button', { name: '明确提交初始申请' }).click(); await expect(page.getByText('服务器或申请版本已变化', { exact: false })).toBeVisible(); expect(commands).toBe(1)
  await page.getByRole('button', { name: '读取本人申请状态' }).click(); await expect(page.getByLabel('申请说明（必填，最多2000字符）')).toHaveValue('保留的说明'); await expect(page.getByRole('checkbox', { name: /确认以本人账号/ })).not.toBeChecked()
})
test('member-demotion terminal history is own readable without preview or a withdrawal button', async ({ page }) => {
  await identity(page); await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: { qualificationOwnerAvailable: false, items: [] } } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), items: [applicationFixture('CLOSED')] } } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: applicationFixture('CLOSED') }))
  await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText('MEMBERSHIP_REMOVAL', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确撤回本人申请' })).toHaveCount(0); await expect(page.getByRole('button', { name: '明确提交初始申请' })).toBeDisabled()
})
test('statement codepoint bound and explicit confirmation remain usable on mobile large text and keyboard', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: applicationsFixture() } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await inspect(page); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByLabel('申请说明（必填，最多2000字符）').fill('😀'.repeat(2001)); await expect(page.getByText('请检查说明的长度和纯文本格式。')).toBeVisible(); await expect(page.getByRole('checkbox', { name: /确认以本人账号/ })).toBeDisabled()
  await page.getByLabel('申请说明（必填，最多2000字符）').fill('reason'); await page.getByRole('checkbox', { name: /确认以本人账号/ }).focus(); await page.keyboard.press('Space'); await expect(page.getByRole('checkbox', { name: /确认以本人账号/ })).toBeChecked(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('scoped intake management requires inspected rules, reason, confirmation and exact version', async ({ page }) => {
  await identity(page)
  let commands = 0
  const managed = { ...serverFixture('3'), ...checkedApplicationRules().preview, intake: 'PAUSED' }
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(false) } }))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: managed }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**/api/v1/servers/${serverId}/intake`, route => {
    commands++
    expect(route.request().method()).toBe('PUT')
    expect(route.request().headers()['if-match']).toBe('"v3"')
    expect(route.request().postDataJSON()).toEqual({ intake: 'OPEN', reason: 'ready', confirmed: true })
    return route.fulfill({ headers: { ETag: '"v4"' }, json: { ...managed, intake: 'OPEN', revision: '4' } })
  })
  await page.goto('/manage/servers')
  await page.getByRole('button', { name: '读取服务器管理列表' }).click()
  await page.getByLabel('选择受管服务器').selectOption(serverId)
  await page.getByRole('button', { name: '明确读取服务器详情' }).click()
  await page.getByLabel('服务器配置操作').selectOption('INTAKE')
  await page.getByLabel('新的申请入口').selectOption('OPEN')
  const confirm = page.getByRole('checkbox', { name: /确认将所选操作/ })
  const save = page.getByRole('button', { name: '明确保存服务器配置' })
  await expect(confirm).toBeDisabled()
  await page.getByLabel('申请入口切换原因').fill('ready')
  await expect(save).toBeDisabled()
  await confirm.check()
  expect(commands).toBe(0)
  await save.click()
  await expect(page.getByText('申请入口已确认', { exact: false })).toBeVisible()
  expect(commands).toBe(1)
})
test('last visitor support closure is readable history with no withdrawal or invented cooldown', async ({ page }) => {
  await identity(page); const row = { ...applicationFixture('CLOSED'), source: 'VISITOR_SELF', endReason: 'VISITOR_ACCESS_ENDED' }
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: { ...applicationsFixture(), items: [row] } } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: row }))
  await page.goto('/server-rules'); await page.getByLabel('本人申请的服务器引用').fill(serverId); await page.getByRole('button', { name: '读取本人申请状态' }).click(); await page.getByLabel('本人申请记录', { exact: true }).selectOption(applicationId); await page.getByRole('button', { name: '明确读取本人申请详情' }).click(); await expect(page.getByText('最后访客支持已结束，旧申请不会重开', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确撤回本人申请' })).toHaveCount(0); await expect(page.getByText('同服务器重新申请冷却至', { exact: false })).toHaveCount(0)
})
