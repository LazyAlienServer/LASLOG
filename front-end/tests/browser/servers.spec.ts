import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { assignmentId, managedFixture, principalId, roleFixture, serverFixture, serverId } from '../fixtures/servers'
async function identity(page: Page, platform = true) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(platform) } }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
}
async function inspect(page: Page) { await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByLabel('选择受管服务器').selectOption(serverId); await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await expect(page.getByText('已保存名称：Managed', { exact: true })).toBeVisible() }
test('ordinary edit uses exact checked server ETag and changed drafts clear confirmation', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}`, route => {
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: '"v0"' }, json: serverFixture() })
    commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ name: 'Edited', summary: null, confirmed: true })
    return route.fulfill({ headers: { ETag: '"v1"' }, json: { ...serverFixture('1'), name: 'Edited' } })
  })
  await page.goto('/manage/servers'); expect(commands).toBe(0); await inspect(page)
  await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByLabel('服务器名称（1–64字符）', { exact: true }).fill('Edited'); await expect(page.getByRole('checkbox', { name: /确认将所选操作/ })).not.toBeChecked()
  await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByRole('button', { name: '明确保存服务器配置' }).click(); await expect(page.getByText('服务器配置已保存', { exact: false })).toBeVisible(); expect(commands).toBe(1)
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('published rules are escaped text and safe links never embed or fetch remote content', async ({ page }) => {
  await identity(page); const literal = '<img src=x onerror="window.__serverExecuted=true">'; let commands = 0
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v5"' }, json: { ...serverFixture('5'), rulesVersion: '2', rules: literal, links: [{ label: '<Documentation>', url: 'https://example.org/docs' }] } }))
  await page.route(`**/api/v1/servers/${serverId}/rules`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v5"'); expect(route.request().postDataJSON()).toEqual({ text: 'new plain rules', confirmed: true }); return route.fulfill({ headers: { ETag: '"v6"' }, json: { ...serverFixture('6'), rulesVersion: '3', rules: 'new plain rules' } }) })
  await page.goto('/manage/servers'); await inspect(page); await page.getByText('已发布纯文本规则（版本 2）').click(); await expect(page.getByText(literal, { exact: true })).toBeVisible(); expect(await page.evaluate(() => Object.hasOwn(window, '__serverExecuted'))).toBe(false)
  await expect(page.getByRole('link', { name: '<Documentation>（外部 HTTPS 链接）' })).toHaveAttribute('rel', 'noopener noreferrer'); await expect(page.locator('.server-management iframe, .server-management img')).toHaveCount(0)
  await page.getByLabel('服务器配置操作').selectOption('RULES'); await page.getByLabel('新规则正文（纯文本，10000字符）').fill('new plain rules'); await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByRole('button', { name: '明确保存服务器配置' }).click(); await expect(page.getByText('已发布纯文本规则（版本 3）')).toBeVisible(); expect(commands).toBe(1)
})
test('unsafe resource links cannot be submitted and empty replacement explicitly clears them', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: { ...serverFixture('1'), links: [{ label: 'Docs', url: 'https://example.org/docs' }] } }))
  await page.route(`**/api/v1/servers/${serverId}/resources`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v1"'); expect(route.request().postDataJSON()).toEqual({ links: [], confirmed: true }); return route.fulfill({ headers: { ETag: '"v2"' }, json: serverFixture('2') }) })
  await page.goto('/manage/servers'); await inspect(page); await page.getByLabel('服务器配置操作').selectOption('LINKS'); await page.getByLabel('HTTPS链接地址').fill('http://example.org'); await expect(page.getByRole('checkbox', { name: /确认将所选操作/ })).toBeDisabled(); expect(commands).toBe(0)
  await page.getByRole('button', { name: '移除链接 1' }).click(); await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByRole('button', { name: '明确保存服务器配置' }).click(); await expect(page.getByText('服务器配置已保存', { exact: false })).toBeVisible(); expect(commands).toBe(1)
})
test('server conflict preserves unsaved text and requires explicit fresh inspection without retry', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route(`**/api/v1/servers/${serverId}`, route => route.request().method() === 'GET' ? route.fulfill({ headers: { ETag: '"v0"' }, json: serverFixture() }) : (commands++, route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } })))
  await page.goto('/manage/servers'); await inspect(page); await page.getByLabel('服务器名称（1–64字符）', { exact: true }).fill('保留草稿'); await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByRole('button', { name: '明确保存服务器配置' }).click(); await expect(page.getByText('服务器或权限已变化', { exact: false })).toBeVisible(); await expect(page.getByLabel('服务器名称（1–64字符）', { exact: true })).toHaveValue('保留草稿'); await expect(page.getByRole('button', { name: '明确保存服务器配置' })).toBeDisabled(); expect(commands).toBe(1)
})
test('explicit create handles password gate and reuses the same uncertain command key', async ({ page }) => {
  await identity(page); let commands = 0; let key = ''
  await page.route('**/api/v1/servers', route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: { data: managedFixture() } })
    commands++; expect(route.request().postDataJSON()).toEqual({ name: 'New server', summary: null, confirmed: true })
    const sent = route.request().headers()['idempotency-key']!; if (!key) key = sent; else expect(sent).toBe(key)
    return commands === 1 ? route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } }) : route.fulfill({ json: { data: { serverId, repeated: false } } })
  })
  await page.goto('/manage/servers'); await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByText('创建服务器配置', { exact: true }).click(); await page.getByLabel('新服务器名称（1–64字符）').fill('New server'); await page.getByRole('checkbox', { name: '确认创建这项服务器配置。' }).check(); await page.getByRole('button', { name: '明确创建服务器' }).click(); await expect(page.getByText('当前登录会话需要近期密码确认', { exact: false })).toBeVisible(); expect(commands).toBe(1)
  await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByText('创建服务器配置', { exact: true }).click(); await page.getByRole('checkbox', { name: '确认创建这项服务器配置。' }).check(); await page.getByRole('button', { name: '明确创建服务器' }).click(); await expect(page.getByText('服务器配置已创建', { exact: false })).toBeVisible(); expect(commands).toBe(2)
})
test('platform role grant and revoke use inspected target and server versions with fresh confirmation', async ({ page }) => {
  await identity(page); let commands = 0; let revision = '0'; let assigned = false
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: `"v${revision}"` }, json: serverFixture(revision) }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => {
    if (route.request().method() === 'GET') return route.fulfill({ json: { data: assigned ? [roleFixture()] : [] } })
    commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ principalId, expiresAt: null, reason: 'appointment', confirmed: true }); revision = '1'; assigned = true; return route.fulfill({ json: { data: roleFixture() } })
  })
  await page.route(`**/api/v1/servers/${serverId}/administrators/${assignmentId}/revoke`, route => { commands++; expect(route.request().headers()['if-match']).toBe('"v1"'); expect(route.request().postDataJSON()).toEqual({ reason: 'remove', confirmed: true }); return route.fulfill({ json: { data: roleFixture('REVOKED') } }) })
  await page.goto('/manage/servers'); await inspect(page); await page.getByLabel('服务器配置操作').selectOption('ASSIGN'); await page.getByLabel('目标 LAS LOG 主体引用', { exact: true }).fill(principalId); await page.getByLabel('管理员任免原因（最多512字符）').fill('appointment'); await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByRole('button', { name: '明确提交服务器管理员变更' }).click(); await expect(page.getByText('服务器管理员变更已提交', { exact: false })).toBeVisible(); expect(commands).toBe(1)
  await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await page.getByLabel('服务器配置操作').selectOption('REVOKE'); await page.getByLabel('撤销的当前管理员记录').selectOption(assignmentId); await page.getByLabel('管理员任免原因（最多512字符）').fill('remove'); await page.getByRole('checkbox', { name: /确认将所选操作/ }).check(); await page.getByRole('button', { name: '明确提交服务器管理员变更' }).click(); await expect(page.getByText('服务器管理员变更已提交', { exact: false })).toBeVisible(); expect(commands).toBe(2)
})
test('scoped management is keyboard usable on mobile large text and landscape without platform controls', async ({ page }) => {
  await identity(page, false); await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: serverFixture() }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/manage/servers'); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await inspect(page)
  await expect(page.getByText('创建服务器配置', { exact: true })).toHaveCount(0); await expect(page.locator('#server-operation option[value="ASSIGN"]')).toHaveCount(0)
  await page.getByLabel('服务器配置操作').focus(); await page.keyboard.press('ArrowDown'); await page.keyboard.press('Enter'); await expect(page.getByLabel('新规则正文（纯文本，10000字符）')).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true); await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('mismatched ETag and unavailable detail never become a checked editor', async ({ page }) => {
  await identity(page); await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: serverFixture() }))
  await page.goto('/manage/servers'); await page.getByRole('button', { name: '读取服务器管理列表' }).click(); await page.getByLabel('选择受管服务器').selectOption(serverId); await page.getByRole('button', { name: '明确读取服务器详情' }).click(); await expect(page.getByText('服务器管理状态暂时无法确认', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确保存服务器配置' })).toBeDisabled()
})
test('password confirmation keeps a fixed local server return path and never executes a pending command', async ({ page }) => {
  await identity(page); let confirmations = 0; let commands = 0
  await page.route('**/api/auth/reauthenticate', route => { confirmations++; expect(route.request().postData()).toBe('_csrf=fixture-proof-123456789012345678901234567890&returnTo=%2Fmanage%2Fservers'); return route.fulfill({ contentType: 'text/html', body: '<p>Fixture password confirmation</p>' }) })
  await page.route('**/api/v1/servers', route => { if (route.request().method() !== 'GET') commands++; return route.fulfill({ json: { data: managedFixture() } }) })
  await page.goto('/manage/servers'); await page.getByRole('button', { name: '前往 SSO 验证密码' }).click(); await expect(page.getByText('Fixture password confirmation', { exact: true })).toBeVisible(); expect(confirmations).toBe(1); expect(commands).toBe(0)
})

test('server settings keep an unsaved edit across tabs until an explicit detail reread', async ({ page }) => {
  await identity(page)
  let reads = 0
  await page.route(`**/api/v1/servers/${serverId}`, route => {
    expect(route.request().method()).toBe('GET')
    const revision = String(reads++)
    return route.fulfill({ headers: { ETag: `"v${revision}"` }, json: serverFixture(revision) })
  })
  await page.goto('/manage/servers')
  await inspect(page)
  const name = page.getByLabel('服务器名称（1–64字符）', { exact: true })
  await name.fill('未保存的编辑')
  await page.getByRole('button', { name: '申请审核', exact: true }).click()
  await expect(name).toBeHidden()
  await page.getByRole('button', { name: '配置与管理员', exact: true }).click()
  await expect(name).toHaveValue('未保存的编辑')
  expect(reads).toBe(1)
  await page.getByRole('checkbox', { name: /确认将所选操作/ }).check()
  await page.getByRole('button', { name: '明确读取服务器详情' }).click()
  await expect(page.getByText(/服务器引用：.*已检查版本 1/)).toBeVisible()
  await expect(name).toHaveValue('Managed')
  await expect(page.getByRole('button', { name: '明确保存服务器配置' })).toBeDisabled()
  expect(reads).toBe(2)
})
