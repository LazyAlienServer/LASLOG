import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'

const principal = 'a3f13133-b3cf-4550-8f2a-a2a57bf2366a'
const member = 'aa79fc60-8460-4caf-9e32-332168f45362'
const eventId = 'b6bfa844-d7e0-47be-b6cd-39439da549f7'
const instant = '2026-12-24T10:30:00Z'
const current = (evidence: string) => ({ state: 'CURRENT', observedAt: instant, evidence })
const snapshot = {
  asOf: instant,
  application: current('ACCEPTING_TRAFFIC'), database: current('QUALIFIED_DATABASE_READ'), storage: current('PRIVATE_STORE_READY'),
  transfer: { check: current('PROCESS_TRANSFER_SLOTS'), uploads: 1, uploadLimit: 4, downloads: 3, downloadLimit: 32, ordinary: 2, ordinaryLimit: 24, derivatives: 1, uploadRejected: '0', downloadRejected: '4' },
  process: { startedAt: instant, uptimeMillis: '3600000', buildVersion: '0.1.0-rc.4' },
  databasePool: { active: 1, idle: 3, waiting: 0, limit: 10 },
  storageVolume: null,
  execution: { check: current('GAME_EXECUTION_PENDING'), pending: 1001, lowerBound: true },
  gateway: { check: { state: 'UNKNOWN', observedAt: null, evidence: 'REPORTING_NOT_CONFIGURED' }, expected: null, fresh: null },
  delivery: { check: { state: 'DEGRADED', observedAt: instant, evidence: 'DELIVERY_RETRY_PENDING' }, delivered: 2, failed: 1 },
  reconciliation: { state: 'DISABLED', observedAt: null, evidence: 'RECONCILIATION_DISABLED' },
}
const auditEvent = { id: eventId, occurredAt: instant, actorKind: 'HUMAN', actorId: principal,
  module: 'PLATFORM', action: 'PLATFORM_SUSPEND', outcome: 'SUCCEEDED', target: { kind: 'MEMBER', id: member } }
const cursor = 'sample_next_cursor_fixture_12345678'

async function signIn(page: Page, administrator: boolean) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principal, username: 'Operations fixture' } } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: principal, administrator, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}

test('current status marks distinct evidence states, staleness and revocation', async ({ page }) => {
  await signIn(page, true)
  let mode: 'ok' | 'temporary' | 'denied' = 'ok', requests = 0
  await page.route('**/api/v1/admin/operations/status', (route) => {
    requests++
    if (mode === 'ok') return route.fulfill({ json: { data: snapshot } })
    if (mode === 'temporary') return route.fulfill({ status: 503, json: { error: { code: 'TEMPORARY_FAILURE' } } })
    return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
  })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/admin/operations')
  await expect(page.getByText('未配置当前进程的活动上报证据', { exact: false })).toBeVisible()
  await expect(page.getByText('上传 1/4 · 下载 3/32', { exact: false })).toBeVisible()
  await expect(page.getByText('版本 0.1.0-rc.4', { exact: false })).toBeVisible()
  await expect(page.getByText('连接池使用 1/10 · 空闲 3 · 等待 0')).toBeVisible()
  await expect(page.getByText('文件数量、字节与可用空间未采样')).toBeVisible()
  await expect(page.getByText('本进程启动以来限流拒绝：上传 0 · 下载 4')).toBeVisible()
  await expect(page.getByText('待确认 至少 1001')).toBeVisible()
  await expect(page.getByText('最近批次有待重试条目。')).toBeVisible()
  await expect(page.getByText('本应用未启用 SSO 定时对账。')).toBeVisible()
  await expect(page.getByRole('link', { name: '查看存储', exact: true })).toHaveAttribute('href', '/admin/storage')
  await expect(page.getByRole('link', { name: '查看投递诊断' })).toHaveAttribute('href', '/admin/delivery')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  mode = 'temporary'
  const refresh = page.getByRole('button', { name: '刷新状态' })
  for (const expected of [2, 3]) {
    await refresh.click()
    await expect.poll(() => requests).toBe(expected)
    await expect(refresh).toBeEnabled()
  }
  await expect(page.getByText('暂未更新，仍显示上次读到的数据。', { exact: false })).toBeVisible()
  mode = 'denied'
  await refresh.click()
  await expect(page.getByText('当前资格未通过，已隐藏运行数据。')).toBeVisible()
  await expect(page.getByText('上传 1/4 · 下载 3/32', { exact: false })).toHaveCount(0)
})

test('managed member deep link filters target, follows sparse cursor, and rechecks details', async ({ page }) => {
  await signIn(page, true)
  let requests = 0, denied = false
  await page.route(url => url.pathname === '/api/v1/admin/audit/events', (route) => {
    const query = new URL(route.request().url()).searchParams
    expect(query.get('targetKind')).toBe('MEMBER')
    expect(query.get('targetId')).toBe(member)
    expect(query.has('actorId')).toBe(false)
    const from = Date.parse(query.get('fromAt')!), until = Date.parse(query.get('untilAt')!)
    expect(until - from).toBe(7 * 86400000)
    requests++
    if (query.get('cursor') === cursor) return route.fulfill({ json: { data: { items: [auditEvent], nextCursor: null } } })
    return route.fulfill({ json: { data: { items: [], nextCursor: cursor } } })
  })
  await page.route(`**/api/v1/admin/audit/events/${eventId}`, route => denied
    ? route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
    : route.fulfill({ json: { data: { event: auditEvent, requestId: null } } }))
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto(`/admin/audit?targetKind=MEMBER&targetId=${member}`)
  await expect(page.getByText('本批没有匹配记录；仍可查看更早的记录。')).toBeVisible()
  await expect(page.getByLabel('目标标识')).toHaveValue(member)
  await expect(page.getByLabel('执行人标识')).toHaveValue('')
  await page.getByRole('button', { name: '查看更早记录' }).click()
  await expect(page.getByText('第 2 批 · 1 条')).toBeVisible()
  const open = page.getByRole('button', { name: /查看详情 PLATFORM_SUSPEND/ })
  await open.click()
  const drawer = page.getByRole('dialog', { name: '普通审计详情' })
  await expect(drawer.getByText(eventId)).toBeVisible()
  await expect(drawer.getByText('原因、内容或独立调查资料', { exact: false })).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(drawer).toHaveCount(0)
  await expect(open).toBeFocused()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.setViewportSize({ width: 1440, height: 900 })
  denied = true
  await open.click()
  await expect(page.getByText('当前资格未通过，已隐藏日志。')).toBeVisible()
  await expect(open).toHaveCount(0)
  expect(requests).toBe(2)
})

test('direct management navigation does not read sensitive projections for an ordinary member', async ({ page }) => {
  await signIn(page, false)
  let requests = 0
  await page.route(/\/api\/v1\/admin\/(audit\/events|operations\/status)/, (route) => { requests++; return route.abort() })
  await page.goto('/admin/operations')
  await expect(page.getByRole('heading', { level: 1, name: '执行与运行状态' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '当前运行证据' })).toHaveCount(0)
  await page.goto(`/admin/audit?targetKind=MEMBER&targetId=${member}`)
  await expect(page.getByRole('heading', { level: 1, name: '审计与保留' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '在线查询普通操作日志' })).toHaveCount(0)
  expect(requests).toBe(0)
})
