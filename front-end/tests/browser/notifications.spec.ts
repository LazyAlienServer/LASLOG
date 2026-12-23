import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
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
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [{ id, eventId: id, kind: 'PLATFORM_ADMINISTRATOR_CHANGED', createdAt: '2026-10-12T00:00:00Z', readAt: read ? '2026-10-12T00:01:00Z' : null, reason: 'hidden reason' }] } }))
  await page.route(`**/api/v1/me/notifications/${id}/read`, route => { commands++; expect(route.request().postDataJSON()).toEqual({ confirmed: true }); read = true; return route.fulfill({ status: 204 }) })
  await page.goto('/notifications')
  await page.getByRole('button', { name: '检查我的通知' }).click()
  await expect(page.getByText('发生时间：2026-10-12T00:00:00Z · 未读', { exact: true })).toBeVisible()
  expect(commands).toBe(0)
  await expect(page.getByText('hidden reason')).toHaveCount(0)
  await page.getByRole('button', { name: '明确标记已读' }).click()
  await expect(page.getByRole('button', { name: '明确标记已读' })).toHaveCount(0)
  expect(commands).toBe(1)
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
test('administrator backlog is aggregate and stays usable on small screen with large text', async ({ page }) => {
  await identity(page, true)
  await page.route('**/api/v1/admin/notifications/status', route => route.fulfill({ json: { data: { pending: '2', delivered: '9007199254740993', oldestPendingAt: '2026-10-12T00:00:00Z' } } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/admin/operations')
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
})
