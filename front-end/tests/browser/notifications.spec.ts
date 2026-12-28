import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { newLoginRef } from '../fixtures/browser-login'
import { reviewPreviewFixture } from '../fixtures/whitelist-review'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const occurredAt = '2026-10-12T00:00:00Z'
const occurrence = `time[datetime="${occurredAt}"]`
test.use({ timezoneId: 'Asia/Shanghai' })
const login = '8969a1f2-12a8-48c7-82b3-f6f27c2d9126'
const project = '8caaf5cd-e479-454b-bb60-6f22078213b7'
const task = 'c22b75c1-ce70-4d8a-8a54-e83284ad10d7'
async function identity(page: Page, admin = false) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/v1/me/browser-sessions?*', route => route.fulfill({ json: {
    data: { observedAt: '2026-10-12T00:00:01Z', items: [], nextCursor: null,
      currentSession: { sessionRef: login, current: true, persistent: false, revision: '0',
        createdAt: '2026-10-12T00:00:00Z', idleExpiresAt: '2026-10-12T01:00:00Z', absoluteExpiresAt: '2026-10-13T00:00:00Z' } },
  } }))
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
  await expect(page.locator('.notification-list').getByText('未读', { exact: true })).toBeVisible()
  await expect(page.locator('.notification-list').locator(occurrence)).toHaveText(/2026年10月12日.*08:00:00/)
  expect(commands).toBe(0)
  await expect(page.getByText('hidden reason')).toHaveCount(0)
  await page.getByRole('button', { name: '标记已读' }).click()
  await expect(page.locator('.notification-list').getByText('已读', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '标记已读' })).toHaveCount(0)
  expect(commands).toBe(1)
})
test('like details distinguish live and period counts and clear them on current denial', async ({ page }, testInfo) => {
  await identity(page)
  const notification = { id, eventId: id, kind: 'WORK_LIKES', createdAt: '2026-10-12T00:00:00Z', readAt: '2026-10-12T00:01:00Z' }
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [notification] } }))
  let allowed = true
  let detailCalls = 0
  await page.route(`**/api/v1/me/work-like-notices/${id}`, route => {
    detailCalls++
    return allowed
      ? route.fulfill({ json: { data: { workId: id, summary: {
        currentCount: '12', windowCount: '2', recentLikers: [{ displayName: '共同建设者', handle: 'builder' }, { displayName: null, handle: 'engineer' }],
      } } } })
      : route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.goto('/notifications')
  await page.getByRole('button', { name: '有一组新点赞。详情取决于当前访问权限。' }).click()
  const open = page.getByRole('button', { name: '检查点赞汇总' })
  await expect(open).toBeVisible()
  expect(detailCalls).toBe(0)
  await expect(page.getByText('共同建设者')).toHaveCount(0)
  await open.press('Enter')
  await expect(page.getByText('当前点赞总数：12。该时段新增且仍有效的点赞：2。')).toBeVisible()
  const recent = page.getByRole('list', { name: '可见的最近点赞人员' })
  await expect(recent.getByRole('listitem')).toHaveText(['共同建设者', '@engineer'])
  await expect(page.getByRole('link', { name: '查看当前内容' })).toHaveAttribute('href', `/works?work=${id}`)
  await page.screenshot({ path: testInfo.outputPath('like-notice-desktop.png'), fullPage: true })
  allowed = false
  await open.click()
  await expect(page.getByText('关联内容当前不可用。')).toBeVisible()
  await expect(recent).toHaveCount(0)
  await expect(page.getByRole('link', { name: '查看当前内容' })).toHaveCount(0)
  await page.getByRole('dialog').getByRole('button', { name: '关闭' }).click()
  await expect(page.locator('.notification-list').getByText('已读', { exact: true })).toBeVisible()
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
    return route.fulfill({ headers: { 'X-Inbox-Login': login }, json: { data: read ? '5' : '6' } })
  })
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [
    { id, eventId: id, kind: 'INVITATION_ISSUED', createdAt: '2026-10-12T00:00:00Z', readAt: read ? '2026-10-12T00:01:00Z' : null,
      context: { state: 'ACCEPTED', destination: null, label: null, deadline: null } },
  ] } }))
  await page.route('**/api/v1/me/notifications/' + id + '/read', route => {
    expect(route.request().headers()['x-csrf-token']).toBeTruthy()
    expect(route.request().headers()['x-inbox-login']).toBe(login)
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
  const receipt = page.waitForResponse(response => response.request().method() === 'POST'
    && new URL(response.url()).pathname === `/api/v1/me/notifications/${id}/read` && response.status() === 204)
  const authoritativeCount = page.waitForResponse(async response => new URL(response.url()).pathname === '/api/v1/me/notifications/unread-count'
    && response.ok() && response.headers()['x-inbox-login'] === login && (await response.json()).data === '5')
  await message.focus()
  await page.keyboard.press('Enter')
  await Promise.all([receipt, authoritativeCount])
  await expect(page.locator('.notification-list').getByText('已读', { exact: true })).toBeVisible()
  await expect(page.getByText('已接受', { exact: true })).toBeVisible()
  await expect(page.locator('.notification-list').locator(occurrence)).toHaveText(/2026年10月12日.*08:00:00/)
  await expect(badge).toContainText('5')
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
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({
    headers: { 'X-Inbox-Login': active === id ? login : newLoginRef }, json: { data: active === id ? '74' : '3' },
  }))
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
  await page.getByLabel('已读状态').selectOption('UNREAD')
  await page.getByRole('button', { name: '全部已读', exact: true }).click()
  expect(marked).toBe(0)
  await page.getByRole('button', { name: '确认全部已读' }).click()
  await expect(page.getByText('本页没有符合条件的通知。')).toBeVisible()
  expect(marked).toBe(1)
})
test('opens the real task route without waiting for CSRF and never mutates the task when the receipt fails', async ({ page }) => {
  await identity(page)
  const { promise: csrf, resolve: release } = Promise.withResolvers<undefined>()
  let writes = 0
  let taskMutations = 0
  await page.route('**/api/auth/csrf', async route => {
    await csrf
    await route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } })
  })
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [
    { id, eventId: id, kind: 'PROJECT_TASK_ASSIGNED', createdAt: '2026-10-12T00:00:00Z', readAt: null,
      context: { state: 'PENDING', destination: { kind: 'PROJECT_TASK', id: task, parentId: project }, label: '原任务', deadline: null } },
  ] } }))
  await page.route('**/api/v1/me/notifications/*/read', route => {
    expect(route.request().headers()['x-inbox-login']).toBe(login)
    writes++
    return route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } })
  })
  page.on('request', value => { if (value.method() !== 'GET' && value.url().includes('/tasks')) taskMutations++ })
  await page.goto('/notifications')
  await expect(page.getByRole('link', { name: '查看原任务' })).toHaveAttribute('href', `/projects/${project}?tab=tasks&task=${task}`)
  const sentinel = await page.evaluate(() => {
    const value = crypto.randomUUID()
    Object.defineProperty(window, '__inboxTestDocument', { value })
    return value
  })
  try {
    await page.getByRole('link', { name: '查看原任务' }).click()
    await expect(page).toHaveURL(new RegExp(`/projects/${project}\\?tab=tasks&task=${task}$`))
    expect(await page.evaluate(() => Reflect.get(window, '__inboxTestDocument'))).toBe(sentinel)
    expect(writes).toBe(0)
  } finally { release(undefined) }
  await expect.poll(() => writes).toBe(1)
  expect(taskMutations).toBe(0)
})

test('review notification opens the exact canonical request and cannot reuse withdrawn authority', async ({ page }) => {
  await identity(page)
  const server = 'd32d3a38-f89a-47bb-8ec9-6047a43a04eb'
  const application = '772ce830-1f7b-4cf5-9f14-c2a1d81879af'
  const commands: string[] = []
  let checked = 0
  let queues = 0
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [{
    id, eventId: id, kind: 'WHITELIST_APPLICATION_SUBMITTED', createdAt: '2026-10-12T00:00:00Z', readAt: null,
    context: { state: 'PENDING', destination: { kind: 'WHITELIST_REVIEW', id: application, parentId: server }, label: null, deadline: null },
  }] } }))
  await page.route(`**/api/v1/servers/${server}/applications/${application}/review-preview`, route => {
    checked++
    return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.route('**/api/v1/manage/servers/applications?*', route => {
    queues++
    return route.fulfill({ json: { data: { items: [], nextCursor: null } } })
  })
  await page.route(`**/api/v1/me/notifications/${id}/read`, route => {
    expect(route.request().headers()['x-inbox-login']).toBe(login)
    return route.fulfill({ status: 204 })
  })
  page.on('request', request => {
    if (request.method() !== 'GET' && request.url().includes('/applications/')) commands.push(request.url())
  })
  await page.goto('/notifications')
  const review = page.getByRole('link', { name: '查看原审核事项' })
  await expect(review).toHaveAttribute('href', `/manage/whitelist?serverId=${server}&applicationId=${application}`)
  expect(checked).toBe(0)
  await review.click()
  await expect(page.getByRole('heading', { name: '查看原申请' })).toBeVisible()
  await expect.poll(() => checked).toBe(1)
  await expect(page.getByRole('alert')).toBeVisible()
  await expect(page.getByRole('button', { name: '明确提交审核决定' })).toHaveCount(0)
  expect(queues).toBe(0)
  expect(commands).toEqual([])
  await page.goto(`/manage/whitelist?serverId=${server}&applicationId=invalid`)
  await expect(page.getByRole('alert')).toHaveText('白名单申请链接无效。')
  expect(checked).toBe(1)
  expect(queues).toBe(0)
  const preview = reviewPreviewFixture()
  await page.route(`**/api/v1/servers/${server}/applications/${application}/review-preview`, route => {
    checked++
    return route.fulfill({ headers: { ETag: '"v0"' }, json: {
      ...preview, applicantPrincipalId: id, application: { ...preview.application, serverId: server, applicationId: application },
    } })
  })
  await page.goto(`/manage/whitelist?serverId=${server}&applicationId=${application}`)
  await expect(page.getByText('这是本人的申请，自审批准必须填写理由并记录完整审计。')).toBeVisible()
  const confirm = page.getByRole('checkbox', { name: /确认按当前预览/ })
  await expect(confirm).toBeDisabled()
  await page.getByRole('textbox', { name: /审核意见／理由/ }).fill('已核对本人提交的申请版本。')
  await confirm.check()
  await expect(page.getByRole('button', { name: '明确提交审核决定' })).toBeEnabled()
  expect(checked).toBe(2)
  expect(queues).toBe(0)
  expect(commands).toEqual([])
})

test('another tab reconciles read-all without marking later deliveries', async ({ page, context }) => {
  const late = '8e309fe0-8374-47aa-9caf-c4f160a51fa9'
  const opened = { id, eventId: id, kind: 'SERVER_ARCHIVED', createdAt: '2026-10-12T00:00:00Z', readAt: null as string | null }
  const rows = [opened]
  const second = await context.newPage()
  for (const tab of [page, second]) {
    await identity(tab)
    await tab.route('**/api/v1/me/notifications?*', route => {
      const filter = new URL(route.request().url()).searchParams.get('read')
      return route.fulfill({ json: { data: filter === 'UNREAD' ? rows.filter(row => !row.readAt) : rows } })
    })
  }
  let submissions = 0
  await page.route('**/api/v1/me/notifications/read-all', async route => {
    expect(route.request().headers()['x-inbox-login']).toBe(login)
    for (const row of rows) row.readAt = '2026-10-12T00:01:00Z'
    // A delayed older event is delivered after the persisted snapshot, before the response.
    rows.push({ id: late, eventId: late, kind: 'INVITATION_REDEEMED', createdAt: '2026-10-11T00:00:00Z', readAt: null })
    submissions++
    await route.fulfill({ status: 204 })
  })
  await page.goto('/notifications')
  await second.goto('/notifications')
  await second.getByLabel('已读状态').selectOption('UNREAD')
  await expect(second.getByText(/服务器已归档/)).toBeVisible()
  await page.getByRole('button', { name: '全部已读', exact: true }).click()
  await page.getByRole('button', { name: '确认全部已读' }).click()
  await expect(second.getByText(/邀请兑换已提交/)).toBeVisible()
  await expect(second.getByText(/服务器已归档/)).toHaveCount(0)
  expect(submissions).toBe(1)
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
  await page.goto('/admin/delivery')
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
  await expect(page.getByText('历史提醒', { exact: false })).toBeVisible(); await expect(page.getByText('不代表当前资格或游戏许可', { exact: false })).toBeVisible(); await expect(page.getByText('protected server material')).toHaveCount(0); expect(commands).toBe(0)
  const link = page.getByRole('link', { name: '前往明确检查当前资格' }); await expect(link).toHaveAttribute('href', '/server-rules'); await link.focus(); await expect(link).toBeFocused(); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await link.click()
  await expect(page).toHaveURL(/\/server-rules$/)
  expect(commands).toBe(1)
})
