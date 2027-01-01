import { expect, test } from '@playwright/test'
import type { Page, Request } from '@playwright/test'
import type { ActionGroup } from '../../app/utils/action-items'
import { browserLoginFixture } from '../fixtures/browser-login'
import { applicationFixture, applicationId, applicationsFixture, checkedApplicationRules } from '../fixtures/whitelist-applications'
import { renewalOverview } from '../fixtures/renewal'
import { banFixture, banId, ownAppealsFixture } from '../fixtures/bans'
import { principalId, serverId } from '../fixtures/servers'
import { acceptanceFixture, accessFixture, availableFixture, previewFixture } from '../fixtures/server-rules'

const actionKinds = ['PROJECT_INVITATION', 'OWNER_PROPOSAL', 'WORK_CREDIT', 'BUNDLE_CONSENT', 'ANNOUNCEMENT_ACK', 'POLL_VOTE'] as const
const noActions: ActionGroup[] = actionKinds.map(kind => ({ kind, status: 'EMPTY', items: [], nextCursor: null }))
const at = '2026-10-01T00:00:00Z'
const data = <T>(value: T) => ({ status: 'DATA', data: value })
const restricted = { status: 'RESTRICTED', data: null }
const managementApi = '**/api/v1/overview/management'
const foregroundVisit = '/api/v1/me/foreground-visit'
const businessWrite = (request: Request) => request.method() !== 'GET' && new URL(request.url()).pathname !== foregroundVisit
const platformOverview = { data: {
  scope: 'PLATFORM',
  sections: {
    TOTALS: data({ managedServers: 6, members: 341, visitors: 27, projects: 19 }),
    PENDING: data({ applications: 9, appeals: 2 }),
    OPERATIONS: data({
      application: { state: 'CURRENT', observedAt: at, evidence: 'ACCEPTING_TRAFFIC' },
      gateway: { state: 'DEGRADED', observedAt: at, evidence: 'REPORTER_COVERAGE_GAP' },
      delivery: { state: 'UNKNOWN', observedAt: null, evidence: 'NO_DELIVERY_RUN' },
    }),
    STORAGE: data({ observedAt: at, aged: true, files: '47', bytes: '123456', usableBytes: '987654321' }),
    GOVERNANCE: data({ items: [{ id: serverId, occurredAt: at, module: 'PROJECT', action: 'PROJECT_ARCHIVED', outcome: 'SUCCEEDED' }], limited: false }),
    ACTIONS: data(['MEMBERS', 'INVITATIONS', 'PROJECTS', 'SERVERS', 'APPLICATIONS', 'APPEALS', 'ENTITLEMENTS']),
  },
} }
const scopedOverview = { data: {
  scope: 'SERVER',
  sections: {
    TOTALS: data({ managedServers: 1 }),
    PENDING: data({ applications: 3, appeals: 1 }),
    OPERATIONS: restricted, STORAGE: restricted, GOVERNANCE: restricted,
    ACTIONS: data(['SERVERS', 'APPLICATIONS', 'APPEALS', 'ENTITLEMENTS']),
  },
} }

async function identity(page: Page, administrator = false, scopes: ('SERVER' | 'PROJECT')[] = [], readGroups = () => noActions) {
  const login = await browserLoginFixture(page)
  await page.route(`**${foregroundVisit}`, route => {
    expect(route.request().method()).toBe('POST')
    return route.fulfill({ status: 204 })
  })
  const grants = administrator ? ['PLATFORM'] : scopes
  const entry = { relationship: 'MEMBER', principalId, administrator, revision: '0', initialization: { state: 'READY', missing: [] } }
  const empty = { status: 'EMPTY', items: [] }
  const sections = {
    PROFILE: { status: 'DATA', items: [{ id: principalId, title: 'Fixture', detail: 'builder', at: '2026-10-01T00:00:00Z' }] },
    SERVERS: { status: 'DATA', items: [{ id: serverId, title: 'Managed', detail: 'OPEN' }] },
    MANAGEMENT: grants.length ? { status: 'DATA', items: grants.map(title => ({ id: principalId, title })) } : empty,
    PROJECTS: empty, WORKS: empty, IDENTITIES: empty, ANNOUNCEMENTS: empty,
  }
  await page.route('**/api/v1/overview/home*', (route) => {
    const requested = new URL(route.request().url()).searchParams.get('sections')
    const actions = requested?.split(',').includes('ACTIONS') ? {
      business: { principalId, groups: readGroups() }, taskStatus: 'EMPTY',
      tasks: { total: 0, dueSoon: 0, overdue: 0, items: [] },
      checkedAt: at, validUntil: null,
    } : undefined
    return route.fulfill({ json: { data: { entry, sections: requested === 'ACTIONS' ? {} : sections, actions } } })
  })
  await page.route('**/api/v1/me/action-items?*', route => route.fulfill({ json: { data: { principalId, groups: noActions } } }))
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({ headers: { 'X-Inbox-Login': login.reference }, json: { data: '102' } }))
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture', businessPermissions: { admin: true } } } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId, administrator, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}
test('a targeted invitation opens without answering and only the checked command changes the workbench', async ({ page }, testInfo) => {
  let commands = 0
  const createdAt = '2027-10-01T00:00:00Z', expiresAt = '2027-10-08T00:00:00Z'
  await page.clock.setFixedTime(new Date(createdAt))
  const id = '13254809-8807-48df-b3be-8b849d233bc2'
  await identity(page, false, [], () => noActions.map(group => {
    if (group.kind === 'PROJECT_INVITATION' && !commands) return { ...group, status: 'DATA', items: [{ resourceId: id, contextId: serverId, title: null, createdAt, expiresAt }] }
    if (group.kind === 'OWNER_PROPOSAL') return { ...group, status: 'DATA', items: [{ resourceId: id, contextId: serverId, title: '主城扩建', createdAt, expiresAt: null }] }
    if (group.kind === 'POLL_VOTE') return { ...group, status: 'DATA', items: [{ resourceId: id, contextId: null, title: '下次活动', createdAt, expiresAt: null }] }
    return group
  }))
  await page.route('**/api/v1/me/project-invitations/' + id, route => route.fulfill({ json: { data: {
    invitationId: id, projectId: serverId, principalId, issuerId: serverId, issuedAt: createdAt, expiresAt, revision: '3', state: 'PENDING', endedAt: null,
  } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/me/project-invitations/' + id + '/response', route => {
    commands++
    expect(route.request().headers()['idempotency-key']).toBeTruthy()
    expect(route.request().postDataJSON()).toEqual({ confirmed: true, response: 'DECLINE', expectedInvitationVersion: '3' })
    return route.fulfill({ json: { data: { operationId: serverId, projectId: serverId, targetId: id, action: 'INVITATION_DECLINED', outcome: 'SUCCEEDED', acceptedAt: createdAt, repeated: false, notificationStatus: 'INTENT_RECORDED' } } })
  })
  await page.goto('/workspace')
  await expect(page.getByRole('button', { name: '待处理 2' })).toBeVisible()
  await expect(page.getByRole('link', { name: '查看提案' })).toHaveAttribute('href', '/projects/' + serverId + '?proposal=' + id)
  await page.screenshot({ path: testInfo.outputPath('personal-actions.png'), fullPage: true })
  await page.getByRole('button', { name: '回应邀请' }).click()
  const modal = page.getByRole('dialog', { name: '项目邀请' })
  await expect(modal.getByText(/已检查邀请/)).toContainText(id)
  await expect(modal.getByRole('button', { name: '明确提交本人回应' })).toBeDisabled()
  expect(commands).toBe(0)
  await modal.getByRole('combobox').selectOption('DECLINE')
  await modal.getByRole('checkbox').check()
  await modal.getByRole('button', { name: '明确提交本人回应' }).click()
  await expect(modal.getByText(/原操作回执/)).toContainText('INVITATION_DECLINED')
  await modal.getByRole('button', { name: '关闭弹窗' }).click()
  await expect(page.getByRole('button', { name: '待处理 1' })).toBeVisible()
  await expect(page.getByRole('button', { name: '回应邀请' })).toHaveCount(0)
  await page.getByRole('button', { name: '待参与 1' }).click()
  await expect(page.getByRole('link', { name: '参与投票' })).toHaveAttribute('href', '/polls?poll=' + id)
  expect(commands).toBe(1)
})

test('empty visible windows advance and a different principal can never replace the current actions', async ({ page }, testInfo) => {
  await identity(page)
  await page.setViewportSize({ width: 375, height: 812 })
  let changed = false
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [] } }))
  await page.route('**/api/v1/me/action-items?*', route => {
    const query = new URL(route.request().url()).searchParams
    if (query.has('cursor')) {
      expect(query.get('kind')).toBe('ANNOUNCEMENT_ACK')
      expect(query.get('cursor')).toBe('original-cursor')
      expect(query.get('limit')).toBe('5')
      return route.fulfill({ json: { data: { principalId, groups: [{ kind: 'ANNOUNCEMENT_ACK', status: 'DATA', items: [{ resourceId: serverId, contextId: principalId, createdAt: '2026-10-01T00:00:00Z', title: '本周更新' }] }] } } })
    }
    const groups = noActions.map(group => group.kind === 'ANNOUNCEMENT_ACK' ? { ...group, status: 'DATA', nextCursor: 'original-cursor' } : group)
    return route.fulfill({ json: { data: { principalId: changed ? serverId : principalId, groups } } })
  })
  await page.goto('/notifications')
  await expect(page.getByRole('button', { name: '待处理 —' })).toBeVisible()
  await expect(page.getByText('暂无需要处理的事项。')).toHaveCount(0)
  await page.getByRole('button', { name: '继续读取公告确认' }).click()
  await expect(page.getByRole('link', { name: '查看公告' })).toHaveAttribute('href', '/announcements?id=' + serverId)
  await expect(page.getByRole('button', { name: '待处理 1' })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('actions-375.png'), fullPage: true })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  changed = true
  await page.getByRole('button', { name: '刷新待办' }).click()
  await expect(page.getByText('暂时无法确认待办。', { exact: false })).toBeVisible()
  await expect(page.getByText('本周更新')).toHaveCount(0)
})
test('workspace exposes people and activity without adding an activity tab or business forms', async ({ page }) => {
  await identity(page)
  await page.goto('/workspace')
  const navigation = page.getByRole('navigation', { name: '主要导航', exact: true })
  await expect(page.getByRole('link', { name: /人员目录/ })).toHaveAttribute('href', '/people')
  await expect(navigation.getByRole('link', { name: '活动', exact: true })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '我的', exact: true })).toHaveAttribute('href', '/me/profile')
  await expect(navigation.getByRole('link', { name: '管理', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '明确提交平台治理' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '读取服务器管理列表' })).toHaveCount(0)
  await page.getByRole('link', { name: /Minecraft 活动/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Minecraft 活动' })).toBeVisible()
  await navigation.getByRole('link', { name: '我的', exact: true }).click()
  await expect(page).toHaveURL(/\/me\/profile$/)
  await expect(page.getByRole('navigation', { name: '个人空间导航' })).toBeVisible()
})
test('workspace polls server status and actions independently, and never retries denied server reads', async ({ page }, testInfo) => {
  await identity(page)
  await page.clock.install()
  let homeReads = 0, actionReads = 0, statusReads = 0, rosterReads = 0
  page.on('request', (request) => {
    const url = new URL(request.url())
    if (url.pathname !== '/api/v1/overview/home') return
    if (url.searchParams.get('sections') === 'ACTIONS') actionReads++
    else homeReads++
  })
  await page.route('**/api/v1/minecraft/activity/overview?limit=6', route => {
    const reading = ++statusReads
    if (reading === 5) return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
    return route.fulfill({ json: { data: {
      overall: { status: 'COMPLETE', count: reading, roleCount: reading + 1, observedAt: '2026-10-01T00:00:00Z' },
      servers: [{ serverId, name: '未配置服务器', population: { status: 'NOT_CONFIGURED', count: null, observedAt: null } }],
    } } })
  })
  await page.route('**/api/v1/minecraft/activity/online', route => {
    rosterReads++
    return route.fulfill({ json: { data: { status: 'COMPLETE', observedAt: '2026-10-01T00:00:00Z', items: [], nextCursor: null } } })
  })
  await page.goto('/workspace')
  const card = page.getByRole('heading', { name: '服务器状态' }).locator('xpath=../..')
  const toggleVisibility = (visible: boolean) => page.evaluate((visible) => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, value: visible ? 'visible' : 'hidden' })
    Object.defineProperty(document, 'hidden', { configurable: true, value: !visible })
    document.dispatchEvent(new Event('visibilitychange'))
  }, visible)

  await expect(card.getByText('1 人 · 2 个角色')).toBeVisible()
  await expect(card.getByText('未配置采集')).toBeVisible()
  await expect(card.getByRole('link', { name: '查看活动详情' })).toHaveAttribute('href', '/activity')
  await page.screenshot({ path: testInfo.outputPath('workspace-server-status.png'), fullPage: true })
  expect(rosterReads).toBe(0)
  await card.getByRole('button', { name: /全部服务器 · 查看在线名单/ }).click()
  const dialog = page.getByRole('dialog', { name: '全部服务器 · 在线名单' })
  await expect(dialog.getByText('本次观测没有在线角色。')).toBeVisible()
  await dialog.getByRole('button', { name: '关闭弹窗' }).click()
  expect(rosterReads).toBe(1)

  const before = homeReads
  const actionsBefore = actionReads
  await card.getByRole('button', { name: '刷新状态' }).click()
  await expect(card.getByText('2 人 · 3 个角色')).toBeVisible()
  expect(homeReads).toBe(before)
  expect(actionReads).toBe(actionsBefore)
  await page.clock.fastForward(60_001)
  await expect(card.getByText('3 人 · 4 个角色')).toBeVisible()
  await expect.poll(() => actionReads).toBe(actionsBefore + 1)
  expect(homeReads).toBe(before)

  await toggleVisibility(false)
  await page.clock.fastForward(10_000)
  await toggleVisibility(true)
  await expect.poll(() => homeReads).toBeGreaterThan(before)
  await expect(card.getByText('3 人 · 4 个角色')).toBeVisible()
  expect(statusReads).toBe(3)
  await toggleVisibility(false)
  await page.clock.fastForward(60_001)
  expect(statusReads).toBe(3)
  await toggleVisibility(true)
  await expect(card.getByText('4 人 · 5 个角色')).toBeVisible()

  await card.getByRole('button', { name: '刷新状态' }).click()
  await expect(card.getByRole('alert')).toContainText('当前账号无权查看当前在线人数')
  await expect(card.getByText('4 人 · 5 个角色')).toHaveCount(0)
  await expect(card.getByRole('button', { name: /刷新|重新读取/ })).toHaveCount(0)
  await page.clock.fastForward(65_000)
  await toggleVisibility(false)
  await toggleVisibility(true)
  await expect(card.getByRole('alert')).toBeVisible()
  expect(statusReads).toBe(5)
})

test('a late server status cannot repopulate the card after the authenticated account changes', async ({ page }) => {
  await identity(page)
  const late = Promise.withResolvers<undefined>()
  let reads = 0
  await page.route('**/api/v1/minecraft/activity/overview?limit=6', async (route) => {
    const first = ++reads === 1
    if (first) await late.promise
    await route.fulfill({ json: { data: {
      overall: { status: 'COMPLETE', count: first ? 88 : 1, roleCount: first ? 99 : 2, observedAt: null }, servers: [],
    } } })
  })
  try {
    await page.goto('/workspace')
    await expect(page.getByText('正在读取当前在线人数…')).toBeVisible()
    await expect.poll(() => reads).toBe(1)
    await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: serverId, username: '新的用户' } } }))
    const sections = Object.fromEntries(['PROFILE', 'SERVERS', 'MANAGEMENT', 'PROJECTS', 'WORKS', 'IDENTITIES', 'ANNOUNCEMENTS']
      .map(section => [section, { status: 'EMPTY', items: [] }]))
    await page.route('**/api/v1/overview/home*', route => route.fulfill({ json: { data: {
      entry: { relationship: 'MEMBER', principalId: serverId, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } },
      sections,
    } } }))
    const interrupted = page.waitForEvent('requestfailed', request => request.url().endsWith('/activity/overview?limit=6'))
    await page.getByRole('button', { name: '重新检查会话' }).click()
    await interrupted
    await expect(page.getByText('欢迎，新的用户')).toBeVisible()
    await expect(page.getByText('1 人 · 2 个角色')).toBeVisible()
    late.resolve(undefined)
    await expect(page.getByText('88 人 · 99 个角色')).toHaveCount(0)
  } finally {
    late.resolve(undefined)
  }
})

test('reminders are on demand, excluded from counters and respect pending renewal and failure', async ({ page }, testInfo) => {
  await identity(page)
  const requests: string[] = []
  page.on('request', request => { if (businessWrite(request)) requests.push(request.url()) })
  let reads = 0
  await page.route('**/api/v1/me/server-access', route => {
    reads++
    const access = accessFixture()
    if (reads > 2) return route.fulfill({ status: 503, json: {} })
    if (reads === 2) return route.fulfill({ json: { data: { ...access, items: access.items.map(row => ({ ...row, status: 'RENEWING', renewal: true, pendingApplicationId: applicationId })) } } })
    return route.fulfill({ json: { data: access } })
  })
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: checkedApplicationRules().preview }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: checkedApplicationRules().acceptance } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: renewalOverview() } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/workspace')
  const tab = page.getByRole('button', { name: '提醒', exact: true })
  await expect(page.getByRole('button', { name: '待处理 0' })).toBeVisible()
  expect(reads).toBe(0)
  await tab.click()
  await expect(page.getByText('Managed · 白名单剩余 7 天')).toBeVisible()
  await page.getByRole('button', { name: '申请续期', exact: true }).click()
  await expect(page.getByRole('dialog').getByRole('button', { name: '明确提交续期申请' })).toBeDisabled()
  await page.getByRole('button', { name: '关闭弹窗' }).click()
  await expect(page.getByText('续期待审，原到期日不变')).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('reminders-375.png'), fullPage: true })
  await page.getByRole('button', { name: '待处理 0' }).click()
  await tab.click()
  await expect(page.getByText(/暂时无法确认到期提醒/)).toBeVisible()
  await expect(page.getByText('续期待审，原到期日不变')).toHaveCount(0)
  expect(requests).toEqual([])
})

test('incomplete profile reminder avoids a server lookup and never masquerades as a counted item', async ({ page }) => {
  await identity(page)
  let calls = 0
  await page.route('**/api/v1/me/server-access', route => { calls++; return route.abort() })
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId, administrator: false, revision: '0', initialization: { state: 'PENDING_INITIALIZATION', missing: ['HANDLE'] } } } }))
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [] } }))
  await page.goto('/notifications')
  await page.getByRole('button', { name: '提醒', exact: true }).click()
  await expect(page.getByRole('link', { name: '完善资料', exact: true })).toHaveAttribute('href', '/me/profile')
  await expect(page.getByRole('button', { name: '待处理 0' })).toBeVisible()
  expect(calls).toBe(0)
})
test('application dialog follows the current source and refreshes to a pending withdrawal, without commands', async ({ page }, testInfo) => {
  await identity(page)
  const writes: string[] = []
  let pending = false
  page.on('request', req => { if (businessWrite(req)) writes.push(req.url()) })
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: checkedApplicationRules().preview }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: checkedApplicationRules().acceptance } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: pending ? applicationsFixture(true) : renewalOverview() } }))
  await page.route(`**/api/v1/servers/${serverId}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: applicationFixture() }))
  await page.route(`**/api/v1/servers/${serverId}/bans/me`, route => route.fulfill({ json: { data: [banFixture()] } }))
  await page.route(`**/api/v1/servers/${serverId}/bans/${banId}/appeals/me`, route => route.fulfill({ json: { data: ownAppealsFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/entitlements/me`, route => route.fulfill({ json: { data: [] } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/workspace')
  await page.getByRole('button', { name: /查看规则与申请/ }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByRole('button', { name: '明确提交续期申请' })).toBeDisabled()
  await expect(dialog.getByRole('button', { name: '明确提交初始申请' })).toHaveCount(0)
  await expect(dialog.getByLabel('本人申请的服务器引用')).toHaveCount(0)
  await dialog.getByLabel('申请说明（必填，最多2000字符）').fill('续期申请')
  await dialog.getByRole('checkbox', { name: /确认以本人账号/ }).check()
  await expect(dialog.getByRole('button', { name: '明确提交续期申请' })).toBeEnabled()
  pending = true
  await dialog.getByRole('button', { name: '刷新申请状态' }).click()
  await expect(dialog.getByText('申请加入服务器。', { exact: true })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '明确撤回本人申请' })).toBeDisabled()
  await expect(dialog.getByLabel(/申请说明/)).toHaveCount(0)
  await dialog.getByRole('button', { name: '白名单权益', exact: true }).click()
  await expect(dialog.getByText('本人没有此服务器的独立权益记录。')).toBeVisible()
  await dialog.getByRole('button', { name: '封禁与申诉', exact: true }).click()
  await expect(dialog.getByRole('button', { name: '明确提交本人申诉' })).toBeDisabled()
  await expect(dialog.getByText(/ban reason/)).toBeVisible()
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('server-appeals.png') })
  expect(writes).toEqual([])
})
test('home uses confirmed management scope and opens current rules without accepting them', async ({ page }, testInfo) => {
  await identity(page, true)
  await page.route(`**/api/v1/servers/${serverId}/applications/me`, route => route.fulfill({ json: { data: applicationsFixture() } }))
  const writes: string[] = []
  page.on('request', request => { if (businessWrite(request)) writes.push(new URL(request.url()).pathname) })
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: checkedApplicationRules().preview }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: acceptanceFixture() } }))
  await page.goto('/workspace')
  await expect(page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '管理' })).toHaveAttribute('href', '/manage')
  await expect(page.getByText('99+', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Managed · 查看规则与申请' })).toHaveText('申请白名单')
  await page.getByRole('button', { name: '查看规则与申请' }).click()
  await expect(page.getByRole('dialog').getByText(/禁止破坏他人建筑/)).toBeVisible()
  await expect(page.getByRole('dialog').getByRole('button', { name: '明确提交初始申请' })).toBeDisabled()
  await page.screenshot({ path: testInfo.outputPath('server-initial.png') })
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(writes).toEqual([])
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }))
  await page.getByRole('button', { name: '重新检查入站状态' }).click()
  await expect(page.getByText(/入站状态尚未确认/)).toBeVisible()
  await expect(page.getByText('Managed')).toHaveCount(0)
  await expect(page.getByRole('link', { name: '管理', exact: true })).toHaveCount(0)
})

test('project stewardship stays in the project area, not the administration menu', async ({ page }) => {
  await identity(page, false, ['PROJECT'])
  await page.goto('/projects')
  await expect(page.getByRole('link', { name: '项目管理', exact: true })).toHaveCount(0)
  await expect(page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '管理', exact: true })).toHaveCount(0)
  await page.getByRole('navigation', { name: '项目目录视图' }).getByRole('link', { name: '项目广场' }).click()
  await expect(page.getByLabel('项目关系').getByRole('option', { name: '可管理' })).toHaveCount(1)
  await expect(page.getByRole('complementary', { name: '管理空间导航' })).toHaveCount(0)
  const project = 'a6254809-8807-48df-b3be-8b849d233bca'
  const reads: string[] = []
  await page.route(url => url.pathname.startsWith('/api/v1/projects'), route => {
    reads.push(new URL(route.request().url()).pathname)
    return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.goto('/manage/projects')
  await expect(page.getByRole('alert')).toHaveText('此页面仅供当前有权的平台管理员使用。')
  expect(reads).toEqual([])
  await page.goto(`/manage/projects?project=${project}`)
  await expect(page.getByRole('heading', { name: '所选项目的治理状态' })).toBeVisible()
  await page.getByRole('button', { name: '检查所选项目治理与当前权限' }).click()
  await expect(page.getByText(/项目已不可访问/)).toBeVisible()
  expect(reads).toEqual([`/api/v1/projects/${project}/governance`])
})

test('server administrators see scoped navigation even when also managing projects', async ({ page }, testInfo) => {
  await identity(page, false, ['SERVER', 'PROJECT'])
  await page.route(managementApi, route => route.fulfill({ json: scopedOverview }))
  await page.goto('/servers')
  await page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '管理' }).click()
  await page.waitForURL('**/manage')
  const side = page.getByRole('complementary', { name: '管理空间导航' })
  await expect(page.getByText('仅限当前可管理的服务器')).toBeVisible()
  await expect(page.getByRole('heading', { name: '服务器概况' })).toBeVisible()
  await expect(page.getByText('正式成员')).toHaveCount(0)
  await expect(page.getByRole('heading', { name: /系统运行状态|文件与存储|近期治理记录/ })).toHaveCount(0)
  await expect(side.getByRole('button')).toHaveText(['游戏服务', '社区内容'])
  await side.getByRole('button', { name: '游戏服务' }).click()
  await expect(side.getByRole('navigation', { name: '游戏服务' }).getByRole('link')).toHaveText(['服务器管理', '白名单申请', '权益台账', '封禁与申诉'])
  await side.getByRole('button', { name: '社区内容' }).click()
  await expect(side.getByRole('link', { name: '公告管理' })).toHaveAttribute('href', '/manage/announcements')
  await expect(side.getByRole('link', { name: '投票管理' })).toHaveAttribute('href', '/manage/polls')
  await expect(side.getByRole('link', { name: '项目管理' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('server-administration.png') })
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }))
  await page.getByRole('link', { name: '返回工作台' }).click()
  await expect(page.getByText(/入站状态尚未确认/)).toBeVisible()
  await expect(page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '管理' })).toHaveCount(0)
})

test('platform administration exposes all assigned groups and the inbox stays outside the primary bar', async ({ page }) => {
  await identity(page, true)
  await page.goto('/manage/servers')
  const side = page.getByRole('complementary', { name: '管理空间导航' })
  await expect(side.getByRole('navigation', { name: '游戏服务' })).toBeVisible()
  await expect(side.getByRole('button', { name: '平台治理' })).toHaveAttribute('aria-expanded', 'false')
  await side.getByRole('button', { name: '系统管理' }).click()
  await expect(side.getByRole('navigation', { name: '系统管理' })).toBeVisible()
  const community = side.getByRole('button', { name: '社区内容' })
  await community.focus()
  await page.keyboard.press('Space')
  await expect(community).toHaveAttribute('aria-expanded', 'true')
  await page.keyboard.press('Tab')
  await expect(side.getByRole('link', { name: '项目管理' })).toBeFocused()
  await expect(page.getByRole('banner').getByRole('link', { name: '消息中心' })).toHaveAttribute('href', '/notifications')
  await expect(page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: /消息|通知/ })).toHaveCount(0)
})

test('content pages distinguish empty windows and render formatted text without loading remote images', async ({ page }) => {
  await identity(page)
  const empty = { data: { items: [], nextCursor: null } }
  for (const path of ['announcements/browse', 'polls/browse']) {
    await page.route(url => url.pathname === '/api/v1/' + path, route => route.fulfill({ json: { data: { items: [], total: 0 } } }))
  }
  for (const path of ['works/catalogue', 'me/pending-decisions']) {
    await page.route(url => url.pathname === '/api/v1/' + path, route => route.fulfill({ json: empty }))
  }
  await page.goto('/announcements')
  await expect(page.getByText('暂无符合条件的公告。')).toBeVisible()
  await page.goto('/polls')
  await expect(page.getByText('暂无符合条件的投票。')).toBeVisible()
  await page.getByRole('button', { name: '读取待决策' }).click()
  await expect(page.getByText('目前没有待决策。')).toBeVisible()
  await page.goto('/works')
  await expect(page.getByText('此范围暂无可查看的作品。')).toBeVisible()
  await page.getByRole('button', { name: '新建草稿' }).click()
  await page.getByRole('button', { name: '源码', exact: true }).click()
  await page.getByRole('textbox', { name: '正文' }).fill('**正文预览**\n\n![remote](https://example.org/track)\n\n<img src=x onerror=alert(1)> [外部](javascript:alert(1))')
  await page.getByRole('button', { name: '预览', exact: true }).click()
  await expect(page.locator('.content-markdown strong')).toHaveText('正文预览')
  await expect(page.locator('.content-markdown img, .content-markdown a')).toHaveCount(0)
  await expect(page.locator('.content-markdown')).toContainText('<img src=x onerror=alert(1)>')
})
test('identity token claims never open platform administration and entry outages remain unknown', async ({ page }) => {
  await identity(page)
  let commands = 0
  page.on('request', request => { if (businessWrite(request)) commands++ })
  await page.goto('/admin/members')
  await expect(page.getByRole('heading', { name: '此页面需要平台管理员权限' })).toBeVisible()
  await expect(page.getByLabel('治理目标的 LAS LOG 主体引用')).toHaveCount(0)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }))
  await page.reload()
  await expect(page.getByRole('heading', { name: '访问状态暂不可用' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '先完成平台入站' })).toHaveCount(0)
  expect(commands).toBe(0)
})
test('unentered identity sees onboarding instead of fabricated empty server results', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null, initialization: { state: 'NOT_APPLICABLE', missing: [] } } } }))
  await page.goto('/servers')
  await expect(page.getByRole('heading', { name: '先完成平台入站' })).toBeVisible()
  await expect(page.getByRole('link', { name: '前往入站', exact: true })).toHaveAttribute('href', '/onboarding')
  await expect(page.getByRole('button', { name: '刷新服务器列表' })).toHaveCount(0)
})
test('my server refresh removes withdrawn access and unavailable status is not treated as empty', async ({ page }, testInfo) => {
  await identity(page)
  await page.setViewportSize({ width: 375, height: 812 })
  let reads = 0
  const access = accessFixture()
  await page.route('**/api/v1/me/server-access', route => {
    reads++
    if (reads === 1) return route.fulfill({ json: { data: access } })
    if (reads === 2) return route.fulfill({ status: 503, json: {} })
    return route.fulfill({ json: { data: { ...access, items: [] } } })
  })
  await page.goto('/servers')
  await expect(page.getByText('剩余 7 天', { exact: true })).toBeVisible()
  await expect(page.getByText('2 份有效权益', { exact: false })).toBeVisible()
  await expect(page.getByText('Managed', { exact: true })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('own-server-access.png'), fullPage: true })
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375)
  await page.getByRole('button', { name: '刷新服务器列表' }).click()
  await expect(page.getByRole('alert').filter({ hasText: '暂时无法确认你的服务器资格' })).toBeVisible()
  await expect(page.getByText('Managed', { exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: '刷新服务器列表' }).click()
  await expect(page.getByText('目前没有你可以预览的服务器。')).toBeVisible()
  expect(reads).toBe(3)
})

test('participant tile opens checked dynamic details without accepting rules or submitting applications', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/me/server-access', route => route.fulfill({ json: { data: accessFixture() } }))
  let previews = 0; let commands = 0
  page.on('request', request => { if (businessWrite(request)) commands++ })
  await page.route(`**/api/v1/servers/${serverId}/presentation`, route => route.fulfill({ json: { data: {
    serverId, name: 'Managed', summary: null, intake: 'OPEN', links: [], connectionAddress: null, displayFields: [],
  } } }))
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => { previews++; return route.fulfill({ headers: { ETag: '"v3"' }, json: previewFixture() }) })
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: acceptanceFixture() } }))
  await page.goto('/servers')
  await expect(page.getByText('剩余 7 天', { exact: true })).toBeVisible()
  await page.locator('.server-tile').click()
  await expect(page).toHaveURL(new RegExp(`/servers/${serverId}$`))
  await expect(page.getByRole('heading', { name: 'Managed', level: 1 })).toBeVisible()
  expect(previews).toBe(0)
  await page.getByRole('navigation', { name: '服务器空间分区' }).getByRole('link', { name: '服务器规则' }).click()
  await expect(page.getByText('禁止破坏他人建筑。', { exact: false })).toBeVisible()
  expect(previews).toBe(1); expect(commands).toBe(0)
})
test('unknown or invalid detail selection never fetches arbitrary server private data', async ({ page }) => {
  await identity(page)
  let reads = 0
  await page.route(`**/api/v1/servers/${serverId}/presentation`, route => route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => { reads++; return route.abort() })
  await page.goto(`/servers/${serverId}?tab=rules`)
  await expect(page.getByRole('heading', { name: '服务器空间不可查看' })).toBeVisible()
  expect(reads).toBe(0)
  await page.goto('/servers/not-a-uuid')
  await expect(page.getByRole('heading', { name: '服务器引用无效' })).toBeVisible()
  expect(reads).toBe(0)
})
test('gateway and reconciliation pages show actual read-only results and outage is never healthy', async ({ page }) => {
  await identity(page, true)
  let reads = 0; let commands = 0
  page.on('request', request => { if (businessWrite(request)) commands++ })
  await page.route('**/api/v1/admin/gateways', route => { reads++; return route.fulfill({ json: { data: [{ gatewayId: serverId, name: '<script>gateway</script>', state: 'ACTIVE', revision: '3', serverIds: [serverId] }] } }) })
  await page.route('**/api/v1/admin/sso-reconciliation/status', route => route.fulfill({ json: { data: {
    active: '7', inactive: '2', dueActive: '1', dueInactive: '0', leased: '0', terminal: '0', stopped: '0',
    overdueActive: '0', overdueInactive: '0', unavailable: '0', budgetDeferred: '0', lastDiscoveredAt: null,
    capacityExceeded: false, epochBlocked: false, rateLimited: true, discoveryUnavailable: false,
  } } }))
  await page.goto('/admin/gateways')
  await page.getByRole('button', { name: '读取网关列表' }).click()
  await page.getByRole('button', { name: '检查 <script>gateway</script>', exact: true }).click()
  await expect(page.getByText('已读版本 3', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '读取此范围的游戏执行状态' })).toBeVisible()
  expect(reads).toBe(1)
  await page.goto('/admin/operations')
  await page.getByText('SSO 对账详细检查', { exact: true }).click()
  await page.getByRole('button', { name: '检查 SSO 对账状态' }).click()
  await expect(page.getByText('最近发现时间：尚未确认')).toBeVisible()
  await expect(page.getByRole('status').filter({ hasText: '存在容量、epoch、限流或发现异常' })).toBeVisible()
  await page.route('**/api/v1/admin/sso-reconciliation/status', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }))
  await page.getByRole('button', { name: '检查 SSO 对账状态' }).click()
  await expect(page.getByText('SSO 对账状态暂不可用', { exact: false })).toBeVisible()
  await expect(page.getByText('本次读取未报告上述异常', { exact: false })).toHaveCount(0)
  await expect(page.getByRole('status').filter({ hasText: '存在容量、epoch、限流或发现异常' })).toHaveCount(0)
  expect(commands).toBe(0)
})
test('the administration shortcut fits next to five touch targets, with keyboard labels', async ({ page }, testInfo) => {
  await identity(page, true)
  await page.route(managementApi, route => route.fulfill({ json: platformOverview }))
  await page.setViewportSize({ width: 320, height: 580 })
  await page.goto('/workspace')
  const dock = page.getByRole('navigation', { name: '主要导航' })
  await expect(dock.getByRole('link')).toHaveCount(6)
  const admin = dock.getByRole('link', { name: '管理' })
  await admin.hover()
  await expect(admin.getByText('管理')).toHaveCSS('opacity', '1')
  await page.mouse.move(2, 2)
  await admin.focus()
  await page.keyboard.press('Shift+Tab')
  const profile = dock.getByRole('link', { name: '我的' })
  await expect(profile).toBeFocused()
  await expect(profile.getByText('我的')).toHaveCSS('opacity', '1')
  const rects = await dock.getByRole('link').evaluateAll(links => links.map(link => link.getBoundingClientRect().toJSON()))
  expect(rects.every(r => r.width >= 44 && r.height >= 44 && r.left >= 0 && r.right <= 320)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('mobile-dock.png') })
  await admin.click()
  await expect(page.getByRole('complementary', { name: '管理空间导航' })).toBeVisible()
  await expect(dock).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('management-overview-mobile.png'), fullPage: true })
})

test('management overview reads once, shows actual evidence and remembers its navigation group', async ({ page }, testInfo) => {
  await identity(page, true)
  const reads: string[] = []
  page.on('request', (request) => {
    const url = new URL(request.url())
    if (url.pathname.startsWith('/api/v1/overview') || url.pathname === '/api/v1/entry-state') reads.push(url.pathname + url.search)
  })
  await page.route(managementApi, route => route.fulfill({ json: platformOverview }))
  await page.goto('/manage')
  for (const title of ['平台概况', '待处理事项', '系统运行状态', '文件与存储', '近期治理记录', '常用操作'])
    await expect(page.getByRole('heading', { name: title })).toBeVisible()
  await expect(page.getByText('341', { exact: true })).toBeVisible()
  await expect(page.getByText('REPORTER_COVERAGE_GAP', { exact: false })).toBeVisible()
  await expect(page.getByText('样本已过时', { exact: false })).toBeVisible()
  await expect(page.getByText('PROJECT_ARCHIVED', { exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: '查阅封禁申诉' })).toHaveAttribute('href', '/manage/server-moderation?tab=appeals')
  expect(reads).toEqual(['/api/v1/overview/management'])
  const side = page.getByRole('complementary', { name: '管理空间导航' })
  await side.getByRole('button', { name: '系统管理' }).click()
  const counts = page.locator('.surface-card').filter({ has: page.getByRole('heading', { name: '平台概况', exact: true }) }).locator('dt')
  const values = page.locator('.surface-card').filter({ has: page.getByRole('heading', { name: '文件与存储', exact: true }) }).locator('dd')
  for (const width of [1440, 375]) {
    await page.setViewportSize({ width, height: 920 })
    await expect(counts).toHaveCount(4)
    const [first, second, third, fourth] = await counts.evaluateAll(rows => rows.map(row => row.getBoundingClientRect().top))
    expect(second).toBe(first)
    expect(third!).toBeGreaterThan(first!)
    expect(fourth).toBe(third)
    const capacity = values.getByText('987,654,321', { exact: true })
    await expect(capacity).toBeVisible()
    expect(await capacity.evaluate(node => {
      const range = document.createRange()
      range.selectNodeContents(node)
      return range.getClientRects().length === 1 && node.scrollWidth <= node.clientWidth
    })).toBe(true)
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await page.screenshot({ path: testInfo.outputPath(width === 1440 ? 'management-overview-desktop.png' : 'management-overview-mobile.png'), fullPage: true })
  }
  await page.setViewportSize({ width: 1440, height: 920 })
  await page.reload()
  await expect(side.getByRole('button', { name: '系统管理' })).toHaveAttribute('aria-expanded', 'true')
  await page.getByRole('link', { name: '管理服务器', exact: true }).click()
  const breadcrumbs = page.getByRole('navigation', { name: '管理位置' })
  await expect(breadcrumbs.getByText('游戏服务')).toBeVisible()
  await expect(side.getByRole('button', { name: '游戏服务' })).toHaveAttribute('aria-expanded', 'true')
  await breadcrumbs.getByRole('link', { name: '管理概览' }).click()
  await expect(side.getByRole('button', { name: '游戏服务' })).toHaveAttribute('aria-expanded', 'false')
  await expect(side.getByRole('button', { name: '系统管理' })).toHaveAttribute('aria-expanded', 'true')
})

test('management overview discards a late result once the resumed authority is denied', async ({ page }) => {
  await identity(page, true)
  const late = Promise.withResolvers<undefined>()
  let reads = 0
  await page.route(managementApi, async (route) => {
    const read = ++reads
    if (read === 2) await late.promise
    if (read > 2) return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
    return route.fulfill({ json: platformOverview })
  })
  await page.goto('/manage')
  await expect(page.getByText('PROJECT_ARCHIVED')).toBeVisible()
  await page.getByRole('button', { name: '刷新概览' }).click()
  await expect.poll(() => reads).toBe(2)
  await expect(page.getByText('PROJECT_ARCHIVED')).toHaveCount(0)
  await page.evaluate(() => window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true })))
  await expect(page.getByRole('heading', { name: '当前不具备后台访问权限' })).toBeVisible()
  const old = page.waitForResponse(response => response.url().endsWith('/api/v1/overview/management') && response.ok())
  late.resolve(undefined)
  await (await old).finished()
  await expect(page.getByText('PROJECT_ARCHIVED')).toHaveCount(0)
  await expect(page.getByRole('complementary', { name: '管理空间导航' })).toHaveCount(0)
})

test('reading scroll hides and restores the dock, short workspace scrolls keep it visible', async ({ page }) => {
  await identity(page)
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.setViewportSize({ width: 390, height: 300 })
  await page.goto('/workspace')
  const dock = page.getByRole('navigation', { name: '主要导航' })
  await expect(dock).toBeInViewport()
  await page.mouse.wheel(0, 220)
  await expect.poll(() => page.evaluate(() => window.scrollY)).toBeGreaterThan(120)
  await expect(dock).toBeInViewport()
  await page.goto('/works')
  await expect(page.getByRole('heading', { name: '作品', level: 1, exact: true })).toBeVisible()
  await page.mouse.wheel(0, 250)
  await expect(dock).not.toBeInViewport()
  await page.mouse.wheel(0, -200)
  await expect(dock).toBeInViewport()
})
test.describe('touch navigation', () => {
  test.use({ hasTouch: true })
  test('a long press reveals a destination without navigating, a tap follows it', async ({ page }) => {
    await identity(page)
    await page.setViewportSize({ width: 340, height: 680 })
    await page.goto('/workspace')
    const profile = page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '我的' })
    const box = (await profile.boundingBox())!
    const cdp = await page.context().newCDPSession(page)
    try {
      await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: box.x + 15, y: box.y + 15 }] })
      await expect(profile.getByText('我的')).toHaveCSS('opacity', '1')
      await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
      await expect(profile.getByText('我的')).toHaveCSS('opacity', '0')
      await expect(page).toHaveURL(/\/workspace$/)
      await profile.tap()
      await expect(page).toHaveURL(/\/me\/profile$/)
    } finally {
      await cdp.detach()
    }
  })
})
test('split workspace remains readable on mobile and desktop with keyboard and reduced motion', async ({ page }, testInfo) => {
  await identity(page)
  await page.emulateMedia({ reducedMotion: 'reduce' })
  for (const [width, height] of [[1440, 1000], [375, 812], [812, 375]]) {
    await page.setViewportSize({ width: width!, height: height! })
    await page.goto('/workspace')
    await expect(page.getByRole('heading', { name: '欢迎，Fixture' })).toBeVisible()
    await expect(page.getByRole('link', { name: /Minecraft 活动/ })).toBeVisible()
    await page.screenshot({ path: testInfo.outputPath(`workspace-${width}.png`), fullPage: true })
    await page.addStyleTag({ content: ':root { font-size: 24px; }' })
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  }
})
