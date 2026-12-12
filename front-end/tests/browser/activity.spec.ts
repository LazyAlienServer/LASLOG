import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { principalId, serverId } from '../fixtures/servers'

// Exercise the production client against controlled RP responses, not the Nuxt dev client.
const activity = `http://127.0.0.1:${process.env.LASLOG_STATIC_TEST_PORT ?? '18091'}/activity`
const leaderboard = '**/api/v1/minecraft/playtime/leaderboard?*'
const overview = '**/api/v1/minecraft/activity/overview'
const history = '**/api/v1/minecraft/activity/history?*'
const playtime = '**/api/v1/me/playtime?*'
const at = '2026-11-14T00:00:00Z'
const missingServer = { serverId, name: '活动测试服', population: { status: 'UNAVAILABLE', count: null, observedAt: null } }

async function enter(page: Page, relationship: 'MEMBER' | 'VISITOR' = 'MEMBER', ready = true) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Viewer' } } }))
  const initialization = ready ? { state: 'READY', missing: [] } : { state: 'PENDING_INITIALIZATION', missing: ['HANDLE'] }
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId, relationship, administrator: false, revision: '0', initialization } } }))
}

test('serves static activity with distinct observed zero, missing periods, names, and refused rank pages', async ({ page }, testInfo) => {
  await enter(page)
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.route(overview, route => route.fulfill({ json: { data: { overall: { status: 'COMPLETE', count: 0, observedAt: at }, servers: [missingServer] } } }))
  await page.route(history, route => route.fulfill({ json: { data: { points: [
    { at, status: 'COMPLETE', count: 0, peak: 0, completeSamples: 1, expectedSamples: 1 },
    { at: '2026-11-14T00:05:00Z', status: 'UNAVAILABLE', count: null, peak: null, completeSamples: 0, expectedSamples: 1 },
  ] } } }))
  await page.route(playtime, route => route.fulfill({ json: { data: { totalSeconds: 62, servers: [], accounts: [] } } }))
  await page.route(leaderboard, (route) => {
    const query = new URL(route.request().url()).searchParams
    if (query.has('cursor')) return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
    if (query.get('range') === 'today') return route.fulfill({ json: { data: { items: [], nextCursor: null } } })
    return route.fulfill({ json: { data: { items: [
      { rank: 1, displayName: '展示名', seconds: 66 },
      { rank: 2, displayName: '@shown-by-rp', seconds: 62 },
      { rank: 3, displayName: null, seconds: 60 },
    ], nextCursor: 'pagination_cursor' } } })
  })

  expect((await page.goto(activity))?.status()).toBe(200)
  const overall = page.getByRole('article').filter({ has: page.getByRole('heading', { name: '全部服务器' }) })
  await expect(overall.getByText('0 人', { exact: true })).toBeVisible()
  await expect(page.getByText('在线人数未知', { exact: true })).toBeVisible()
  await expect(page.getByText('1 个时段无完整观测，断线不表示 0 人。')).toBeVisible()
  await page.getByText('查看各时段与采样覆盖').click()
  const missing = page.getByRole('row').filter({ hasText: '暂无观测' })
  await expect(missing.getByRole('cell', { name: '未知', exact: true })).toHaveCount(2)
  await expect(page.getByText('1 分 2 秒', { exact: true }).first()).toBeVisible()

  const table = page.getByRole('table', { name: /游玩时长排行/ })
  await expect(table.getByRole('cell', { name: '展示名', exact: true })).toBeVisible()
  await expect(table.getByRole('cell', { name: '@shown-by-rp', exact: true })).toBeVisible()
  await expect(table.getByRole('cell', { name: '匿名玩家', exact: true })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('activity-mobile.png'), fullPage: true })
  await page.setViewportSize({ width: 1440, height: 1000 })
  await page.screenshot({ path: testInfo.outputPath('activity-desktop.png'), fullPage: true })

  await page.getByRole('button', { name: '下一页排行' }).click()
  await expect(page.getByRole('alert').filter({ hasText: '当前账号无权查看所选范围的排行' })).toBeVisible()
  await expect(table).toHaveCount(0)
  await page.getByLabel('排行时间范围').selectOption('today')
  await expect(page.getByText('此范围暂无可显示的排行记录。')).toBeVisible()
  await expect(page.getByText('本次排行 · 第 1 页')).toBeVisible()
})

test('visitor can read a scoped history but receives no member leaderboard', async ({ page }) => {
  await enter(page, 'VISITOR')
  let rankRequests = 0
  await page.route(leaderboard, route => { rankRequests++; return route.abort() })
  await page.route(overview, route => route.fulfill({ json: { data: { overall: null, servers: [missingServer] } } }))
  await page.route(history, (route) => {
    expect(new URL(route.request().url()).searchParams.get('serverId')).toBe(serverId)
    return route.fulfill({ json: { data: { points: [] } } })
  })
  await page.route(playtime, route => route.fulfill({ json: { data: { totalSeconds: 0, servers: [], accounts: [] } } }))
  await page.goto(activity)
  await expect(page.getByText('当前账号不能查看全服汇总。')).toBeVisible()
  await expect(page.getByText('所选范围内没有可显示的采样记录。')).toBeVisible()
  await expect(page.getByText('仅统计采集到的游玩时段，不代表过去从未游玩。')).toBeVisible()
  await expect(page.getByText('带显示名的排行仅向有权限的平台成员开放。')).toBeVisible()
  expect(rankRequests).toBe(0)
})

test('pending profile leads to setup without querying activity', async ({ page }) => {
  await enter(page, 'MEMBER', false)
  let activityRequests = 0
  for (const path of [overview, history, playtime, leaderboard]) {
    await page.route(path, route => { activityRequests++; return route.abort() })
  }
  await page.goto(activity)
  await expect(page.getByRole('link', { name: '前往本人资料初始化' })).toHaveAttribute('href', '/me/profile')
  await expect(page.getByRole('heading', { name: '当前在线' })).toHaveCount(0)
  expect(activityRequests).toBe(0)
})

test('closed activity endpoints show unavailability rather than empty or zero statistics', async ({ page }) => {
  await enter(page)
  await page.route(overview, route => route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } }))
  await page.route(playtime, route => route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } }))
  await page.goto(activity)
  await expect(page.getByRole('alert').filter({ hasText: '平台尚未开放活动统计' })).toHaveCount(2)
  await expect(page.getByText('已记录总时长')).toHaveCount(0)
  await expect(page.getByText('在线人数未知')).toHaveCount(0)
  await expect(page.getByLabel('历史统计范围')).toHaveCount(0)
})

test('RP profile gating after an earlier ready response still links to profile', async ({ page }) => {
  await enter(page)
  for (const path of [overview, playtime]) {
    await page.route(path, route => route.fulfill({ status: 403, json: { error: { code: 'PROFILE_INITIALIZATION_REQUIRED' } } }))
  }
  await page.goto(activity)
  await expect(page.getByRole('link', { name: '前往本人资料初始化' }).first()).toHaveAttribute('href', '/me/profile')
  await expect(page.getByText('已记录总时长')).toHaveCount(0)
})
