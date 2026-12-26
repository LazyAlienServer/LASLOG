import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const occurredAt = '2026-10-12T00:00:00Z'
const occurrence = `time[datetime="${occurredAt}"]`
test.use({ timezoneId: 'Asia/Shanghai' })

async function identity(page: Page, admin = false) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: admin, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}
test('notification query never marks read until explicit owner acknowledgement', async ({ page }) => {
  await identity(page)
  let read = false
  let commands = 0
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [{ id, eventId: id, kind: 'PLATFORM_ADMINISTRATOR_CHANGED', createdAt: occurredAt, readAt: read ? '2026-10-12T00:01:00Z' : null, reason: 'hidden reason' }] } }))
  await page.route(`**/api/v1/me/notifications/${id}/read`, route => { commands++; expect(route.request().postDataJSON()).toEqual({ confirmed: true }); read = true; return route.fulfill({ status: 204 }) })
  await page.goto('/notifications')
  await page.getByRole('button', { name: '检查我的通知' }).click()
  const unreadNotice = page.getByRole('button', { name: /发生时间：.* · 未读$/ })
  await expect(unreadNotice.locator(occurrence)).toHaveText(/2026年10月12日.*08:00:00/)
  expect(commands).toBe(0)
  await expect(page.getByText('hidden reason')).toHaveCount(0)
  await page.getByRole('button', { name: '明确标记已读' }).click()
  await expect(page.getByRole('button', { name: '明确标记已读' })).toHaveCount(0)
  expect(commands).toBe(1)
})
test('message activation marks just that notification and refreshes the shared badge once', async ({ page }) => {
  await identity(page)
  const entry = { relationship: 'MEMBER', principalId: id, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } }
  const empty = { status: 'EMPTY', items: [] }
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ json: { data: { entry, sections: { MANAGEMENT: empty } } } }))
  let read = false
  let counts = 0
  let writes = 0
  await page.route('**/api/v1/me/notifications/unread-count', route => {
    counts++
    return route.fulfill({ json: { data: read ? '0' : '6' } })
  })
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [
    { id, eventId: id, kind: 'INVITATION_ISSUED', createdAt: occurredAt, readAt: read ? '2026-10-12T00:01:00Z' : null },
  ] } }))
  await page.route('**/api/v1/me/notifications/' + id + '/read', route => {
    expect(route.request().headers()['x-csrf-token']).toBeTruthy()
    expect(route.request().postDataJSON()).toEqual({ confirmed: true })
    writes++
    read = true
    return route.fulfill({ status: 204 })
  })
  await page.goto('/projects')
  const badge = page.getByRole('banner').getByRole('link', { name: '消息中心' })
  await expect(badge).toContainText('6')
  await badge.click()
  const message = page.getByRole('button', { name: /项目定向成员邀请已签发/ })
  await expect(message).toBeVisible()
  await expect(badge).toContainText('6')
  expect(counts).toBe(1)
  expect(writes).toBe(0)
  await message.focus()
  await page.keyboard.press('Enter')
  const acknowledged = page.locator('p').filter({ hasText: /^发生时间：.* · 已读$/ })
  await expect(acknowledged.locator(occurrence)).toHaveText(/2026年10月12日.*08:00:00/)
  await expect(badge).not.toContainText('6')
  await expect(page).toHaveURL(/\/notifications$/)
  expect(writes).toBe(1)
  expect(counts).toBe(2)
})

test('a different login does not inherit the prior unread count on a protected transition', async ({ page }) => {
  await identity(page)
  const other = 'f3411327-4a62-41ff-8277-c160586ea560'
  let active = id
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: active, username: 'Fixture' } } }))
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ json: { data: {
    entry: { relationship: 'MEMBER', principalId: active, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } },
    sections: { MANAGEMENT: { status: 'EMPTY', items: [] } },
  } } }))
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({ json: { data: active === id ? '74' : '3' } }))
  await page.goto('/projects')
  const badge = page.getByRole('banner').getByRole('link', { name: '消息中心' })
  await expect(badge).toContainText('74')
  active = other
  await page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '我的' }).click()
  await expect(badge).toContainText('3')
  await expect(badge).not.toContainText('74')
})
test('reading every category requires confirmation and refreshes the filtered inbox', async ({ page }) => {
  await identity(page)
  let marked = 0
  const item = { id, eventId: id, kind: 'SERVER_ARCHIVED', createdAt: '2026-10-12T00:00:00Z', readAt: null }
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: marked ? [] : [item] } }))
  await page.route('**/api/v1/me/notifications/read-all', route => {
    expect(route.request().headers()['x-csrf-token']).toBeTruthy()
    expect(route.request().postDataJSON()).toEqual({ confirmed: true })
    marked++
    return route.fulfill({ status: 204 })
  })
  await page.goto('/notifications')
  await page.getByLabel('只看未读').check()
  await page.getByRole('button', { name: '全部已读', exact: true }).click()
  expect(marked).toBe(0)
  await page.getByRole('button', { name: '确认全部已读' }).click()
  await expect(page.getByText('本页没有符合条件的通知。')).toBeVisible()
  expect(marked).toBe(1)
})
test('notification dependency failure never becomes a successful empty inbox', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ status: 503, json: { error: { code: 'SSO_STATE_UNAVAILABLE' } } }))
  await page.goto('/notifications')
  await page.getByRole('button', { name: '检查我的通知' }).click()
  await expect(page.getByText('通知尚未确认。')).toBeVisible()
  await expect(page.getByText('当前没有已投递的通知。')).toHaveCount(0)
})
test('delivery administration distinguishes job failure, backlog and revoked access without requesting a personal inbox', async ({ page }, testInfo) => {
  await identity(page, true)
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ json: { data: {
    entry: { relationship: 'MEMBER', principalId: id, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } },
    sections: { MANAGEMENT: { status: 'DATA', items: [{ id, title: 'PLATFORM' }] } },
  } } }))
  let calls = 0
  let inboxReads = 0
  await page.route('**/api/v1/me/notifications?*', route => { inboxReads++; return route.abort() })
  const now = '2026-12-23T03:00:00Z'
  await page.route('**/api/v1/admin/notifications/diagnostics', route => {
    calls++
    const failed = { source: 'ANNOUNCEMENT', pending: '2', attempts: '4', delayed: '1', failureCode: 'INBOX_CONFLICT', oldestAt: now, lastFailureAt: now, nextRetryAt: '2026-12-23T03:00:30Z', recipient: 'not-public' }
    const ready = { source: 'SERVER', pending: '9007199254740993', attempts: '0', delayed: '0', failureCode: null, oldestAt: now, lastFailureAt: null, nextRetryAt: null }
    if (calls === 1) return route.fulfill({ json: { data: { observedAt: now, lastRun: { finishedAt: now, delivered: 1, failed: 1, outcome: 'RETRY_PENDING' }, groups: [failed, ready] } } })
    if (calls === 2) return route.fulfill({ json: { data: { observedAt: now, lastRun: { finishedAt: now, delivered: 0, failed: 0, outcome: 'UNAVAILABLE' }, groups: [] } } })
    return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
  })
  await page.goto('/admin/operations')
  await page.getByRole('link', { name: '查看投递诊断' }).click()
  await expect(page.getByText('已有信箱记录冲突')).toBeVisible()
  await expect(page.getByText('9007199254740995', { exact: true })).toBeVisible()
  await expect(page.getByText('not-public')).toHaveCount(0)
  await expect(page.getByText(/延迟 1 条/)).toBeVisible()
  await expect(page.getByRole('complementary', { name: '管理空间导航' }).getByRole('link', { name: '消息投递' })).toHaveAttribute('href', '/admin/delivery')
  await page.screenshot({ path: testInfo.outputPath('delivery.png'), fullPage: true })
  await page.setViewportSize({ width: 375, height: 812 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  const refresh = page.getByRole('button', { name: '刷新投递状态' })
  await refresh.click()
  await expect(page.getByText('当前没有待投递消息。')).toBeVisible()
  await expect(page.getByText('本轮投递不可用')).toBeVisible()
  await expect(page.getByText('已有信箱记录冲突')).toHaveCount(0)
  await refresh.click()
  await expect(page.getByRole('alert')).toContainText('无法确认投递状态')
  await expect(page.getByText('当前没有待投递消息。')).toHaveCount(0)
  expect(inboxReads).toBe(0)
})

test('non-administrators cannot request diagnostic data from the page', async ({ page }) => {
  await identity(page)
  const requested: string[] = []
  page.on('request', req => { if (req.url().includes('/admin/notifications/')) requested.push(req.url()) })
  await page.goto('/admin/delivery')
  await expect(page.getByRole('heading', { name: '此页面需要平台管理员权限' })).toBeVisible()
  expect(requested).toEqual([])
})
test('administrator backlog is aggregate and stays usable on small screen with large text', async ({ page }) => {
  await identity(page, true)
  await page.route('**/api/v1/admin/notifications/status', route => route.fulfill({ json: { data: { pending: '2', delivered: '9007199254740993', oldestPendingAt: '2026-10-12T00:00:00Z' } } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/admin/delivery')
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  await page.getByRole('button', { name: '检查通知投递积压' }).click()
  await expect(page.getByText('已投递到站内信箱：9007199254740993', { exact: false })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('global reminder preference loads explicitly and saves only confirmed inspected version', async ({ page }) => {
  await identity(page)
  let reads = 0; let commands = 0; let muted = false
  await page.route('**/api/v1/me/notification-preferences', route => {
    if (route.request().method() === 'PUT') {
      commands++; expect(route.request().postDataJSON()).toEqual({ whitelistRemindersEnabled: false, confirmed: true }); expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().headers()['x-csrf-token']).toBeTruthy(); muted = true
    }
    else reads++
    return route.fulfill({ headers: { ETag: muted ? '"v1"' : '"v0"' }, json: { data: { whitelistRemindersEnabled: !muted, revision: muted ? '1' : '0', updatedAt: muted ? '2026-10-20T00:00:00Z' : null } } })
  })
  await page.goto('/notifications')
  const save = page.getByRole('button', { name: '明确保存提醒偏好' }); const enabled = page.getByRole('checkbox', { name: '开启全局白名单普通到期提醒' }); const confirm = page.getByRole('checkbox', { name: '确认保存此全局普通提醒开关', exact: false })
  await expect(save).toBeDisabled(); expect(reads).toBe(0); expect(commands).toBe(0)
  await page.getByRole('button', { name: '明确读取提醒偏好' }).click(); await expect(enabled).toBeChecked(); await confirm.check(); await enabled.uncheck(); await expect(confirm).not.toBeChecked(); await expect(save).toBeDisabled()
  await confirm.check(); await save.click(); await expect(page.getByText('全局普通提醒偏好已保存；安全和生命周期通知仍照常。')).toBeVisible(); expect(commands).toBe(1)
  await page.reload(); await expect(save).toBeDisabled(); expect(commands).toBe(1)
  await page.getByRole('button', { name: '明确读取提醒偏好' }).click(); await expect(enabled).not.toBeChecked(); await expect(page.getByText('已保存：静音', { exact: false })).toBeVisible()
})
test('preference conflict invalidates confirmation and never retries or resumes a command', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route('**/api/v1/me/notification-preferences', route => {
    if (route.request().method() === 'PUT') { commands++; return route.fulfill({ status: 412, json: { error: { code: 'PRECONDITION_FAILED' } } }) }
    return route.fulfill({ headers: { ETag: '"v0"' }, json: { data: { whitelistRemindersEnabled: true, revision: '0', updatedAt: null } } })
  })
  await page.goto('/notifications'); await page.getByRole('button', { name: '明确读取提醒偏好' }).click(); await page.getByRole('checkbox', { name: '开启全局白名单普通到期提醒' }).uncheck(); await page.getByRole('checkbox', { name: '确认保存此全局普通提醒开关', exact: false }).check(); await page.getByRole('button', { name: '明确保存提醒偏好' }).click()
  await expect(page.getByText('提醒偏好已变化，本次未保存。', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确保存提醒偏好' })).toBeDisabled(); expect(commands).toBe(1)
  await page.getByRole('button', { name: '明确读取提醒偏好' }).click(); await expect(page.getByRole('checkbox', { name: '开启全局白名单普通到期提醒' })).toBeChecked(); expect(commands).toBe(1)
})
test('invalid preference response is unknown rather than a synthetic enabled default', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/me/notification-preferences', route => route.fulfill({ headers: { ETag: '"v0"' }, json: { data: { whitelistRemindersEnabled: 'true', revision: '0', updatedAt: null } } }))
  await page.goto('/notifications'); await page.getByRole('button', { name: '明确读取提醒偏好' }).click(); await expect(page.getByText('提醒偏好尚未确认。', { exact: false })).toBeVisible(); await expect(page.getByRole('button', { name: '明确保存提醒偏好' })).toBeDisabled(); await expect(page.getByText('已保存：开启', { exact: false })).toHaveCount(0)
})
test('historical reminder is escaped nonauthoritative and accessible on small and landscape screens', async ({ page }) => {
  await identity(page); let commands = 0
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [{ id, eventId: id, kind: 'WHITELIST_SUPPORT_EXPIRING_7D', createdAt: '2026-10-20T00:00:00Z', readAt: null, reminder: { serverId: id, effectiveUntil: '2026-10-22T00:00:00Z', stageDays: 7, rules: 'protected server material' } }] } }))
  await page.route('**/api/v1/me/notifications/*/read', route => { commands++; return route.fulfill({ status: 204 }) })
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto('/notifications'); await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByRole('button', { name: '检查我的通知' }).click()
  await expect(page.getByText('历史汇总提醒', { exact: false })).toBeVisible(); await expect(page.getByText('此提示不是当前资格、续期条件或游戏许可。', { exact: false })).toBeVisible(); await expect(page.getByText('protected server material')).toHaveCount(0); expect(commands).toBe(0)
  const link = page.getByRole('link', { name: '前往明确检查当前资格' }); await expect(link).toHaveAttribute('href', '/server-rules'); await link.focus(); await expect(link).toBeFocused(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await link.click()
  await expect(page).toHaveURL(/\/server-rules$/)
  expect(commands).toBe(1)
})
