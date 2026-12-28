import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { principalId, serverId } from '../fixtures/servers'

// Exercise the production client against controlled RP responses, not the Nuxt dev client.
const activity = `http://127.0.0.1:${process.env.LASLOG_STATIC_TEST_PORT ?? '18091'}/activity`
const leaderboard = '**/api/v1/minecraft/playtime/leaderboard?*'
const overview = '**/api/v1/minecraft/activity/overview'
const online = /\/api\/v1\/minecraft\/activity\/online(?:\?|$)/
const participation = /\/api\/v1\/minecraft\/activity\/participation(?:\?|$)/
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
  const forbiddenReads: string[] = []
  for (const path of [leaderboard, online, participation]) {
    await page.route(path, route => { forbiddenReads.push(route.request().url()); return route.abort() })
  }
  const visible = { ...missingServer, population: { status: 'PARTIAL', count: 1, roleCount: 2, observedAt: at } }
  // Even if an older or misconfigured API includes member fields, the visitor UI never exposes them.
  await page.route(overview, route => route.fulfill({ json: { data: { overall: visible.population, servers: [visible] } } }))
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
  await expect(page.getByRole('heading', { name: '全部服务器' })).toHaveCount(0)
  await expect(page.getByText(/已观测到 1 人，非总数/)).toBeVisible()
  await expect(page.getByText(/2 个角色/)).toHaveCount(0)
  await expect(page.getByRole('button', { name: /查看在线名单/ })).toHaveCount(0)
  expect(forbiddenReads).toEqual([])
})

test('pending profile leads to setup without querying activity', async ({ page }) => {
  await enter(page, 'MEMBER', false)
  let activityRequests = 0
  for (const path of [overview, history, playtime, leaderboard, online, participation]) {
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

test('refreshing online observations preserves selected scopes and the current ranking page', async ({ page }) => {
  await enter(page)
  let overviewReads = 0, historyReads = 0, rankingReads = 0, participationReads = 0
  const staleParticipation = Promise.withResolvers<undefined>()
  const clock = { status: 'COMPLETE', count: 1, roleCount: 2, observedAt: at }
  await page.route(overview, route => {
    const count = ++overviewReads
    return route.fulfill({ json: { data: { overall: clock, servers: [{ ...missingServer, population: { ...clock, count } }] } } })
  })
  await page.route(history, route => {
    historyReads++
    return route.fulfill({ json: { data: { points: [] } } })
  })
  await page.route(participation, async (route) => {
    participationReads++
    const scoped = new URL(route.request().url()).searchParams.get('serverId') === serverId
    if (!scoped) await staleParticipation.promise
    await route.fulfill({ json: { data: { today: scoped ? 0 : 3, week: 5, month: 6, participants: 7, seconds: scoped ? 62 : 0 } } })
  })
  await page.route(playtime, route => route.fulfill({ json: { data: { totalSeconds: 0, servers: [], accounts: [] } } }))
  await page.route(leaderboard, route => {
    rankingReads++
    const query = new URL(route.request().url()).searchParams
    expect(query.get('range')).toBe('all')
    const nextPage = query.get('cursor') === 'scoped_second_page'
    if (nextPage) expect(query.get('serverId')).toBe(serverId)
    return route.fulfill({ json: { data: {
      items: [{ rank: nextPage ? 23 : 2, displayName: nextPage ? '同一排行第二页' : 'Silver', seconds: 13 }],
      nextCursor: query.get('serverId') === serverId && !nextPage ? 'scoped_second_page' : null,
    } } })
  })
  await page.goto(activity)
  await expect(page.getByRole('cell', { name: '2', exact: true })).toHaveClass('silver')
  await expect.poll(() => participationReads).toBe(1)
  const interrupted = page.waitForEvent('requestfailed', request => request.url().endsWith('/activity/participation'))
  try {
    for (const label of ['历史统计范围', '参与统计范围', '排行统计范围']) await page.getByLabel(label).selectOption(serverId)
    await interrupted
  } finally {
    staleParticipation.resolve(undefined)
  }
  await expect(page.getByText('累计游玩时长').locator('..')).toContainText('1 分 2 秒')
  await expect(page.getByText('今日参与').locator('..')).toContainText('0 人')
  await expect(page.getByText('所选范围内没有可显示的采样记录。')).toBeVisible()
  await page.getByRole('button', { name: '下一页排行' }).click()
  await expect(page.getByRole('cell', { name: '同一排行第二页' })).toBeVisible()
  await expect(page.getByRole('cell', { name: '23' })).not.toHaveClass(/gold|silver|bronze/)
  const readsBefore = [historyReads, rankingReads, participationReads]
  await page.getByRole('button', { name: '刷新当前在线' }).click()
  await expect(page.getByRole('button', { name: '活动测试服 · 查看在线名单（2 人 · 2 个角色）' })).toBeVisible()
  for (const label of ['历史统计范围', '参与统计范围', '排行统计范围']) await expect(page.getByLabel(label)).toHaveValue(serverId)
  await expect(page.getByText('本次排行 · 第 2 页')).toBeVisible()
  await expect(page.getByRole('cell', { name: '同一排行第二页' })).toBeVisible()
  expect([historyReads, rankingReads, participationReads]).toEqual(readsBefore)
})

test('member roster loads on demand, preserves both roles for one person, and pages manually', async ({ page }, testInfo) => {
  await enter(page)
  await page.setViewportSize({ width: 375, height: 812 })
  const population = { status: 'COMPLETE', count: 1, roleCount: 2, observedAt: at }
  await page.route(overview, route => route.fulfill({ json: { data: {
    overall: population, servers: [{ ...missingServer, population }],
  } } }))
  await page.route(history, route => route.fulfill({ json: { data: { points: [] } } }))
  await page.route(playtime, route => route.fulfill({ json: { data: { totalSeconds: 0, servers: [], accounts: [] } } }))
  await page.route(participation, route => route.fulfill({ json: { data: { today: 0, week: 0, month: 0, participants: 0, seconds: 0 } } }))
  await page.route(leaderboard, route => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  const cursors: (string | null)[] = []
  await page.route(online, route => {
    const query = new URL(route.request().url()).searchParams
    expect(query.get('serverId')).toBe(serverId)
    const cursor = query.get('cursor')
    cursors.push(cursor)
    if (cursor !== null) return route.fulfill({ json: { data: {
      status: 'PARTIAL', observedAt: at, items: [
        { gameName: null, displayName: '来访玩家', profileId: null, relationship: 'VISITOR', hasAvatar: false },
        { gameName: null, displayName: null, profileId: null, relationship: null, hasAvatar: false },
      ], nextCursor: null,
    } } })
    return route.fulfill({ json: { data: {
      status: 'COMPLETE', observedAt: at, items: [
        { gameName: 'Character_A', displayName: '同一玩家', profileId: principalId, relationship: 'MEMBER', hasAvatar: true },
        { gameName: 'Character_B', displayName: '同一玩家', profileId: principalId, relationship: 'MEMBER', hasAvatar: false },
      ], nextCursor: 'opaque:/+==',
    } } })
  })
  const avatars: string[] = []
  await page.route(`**/api/v1/profiles/${principalId}/avatar`, route => {
    avatars.push(route.request().url())
    return route.fulfill({ contentType: 'image/png', body: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a1FEAAAAASUVORK5CYII=', 'base64') })
  })
  await page.goto(activity)
  const trigger = page.getByRole('button', { name: '活动测试服 · 查看在线名单（1 人 · 2 个角色）' })
  await expect(trigger).toBeVisible()
  await expect(page.getByText(/正式成员.*2 人|已观测成员/)).toHaveCount(0)
  expect(cursors).toEqual([])
  await trigger.focus()
  await trigger.press('Enter')
  const dialog = page.getByRole('dialog', { name: '活动测试服 · 在线名单' })
  const memberGroup = dialog.getByRole('heading', { name: '成员', exact: true }).locator('..')
  await expect(memberGroup.getByRole('link', { name: '同一玩家' })).toHaveCount(2)
  await expect(memberGroup.getByRole('link', { name: '同一玩家' }).first()).toHaveAttribute('href', `/profiles/${principalId}`)
  await expect(memberGroup.getByText('游戏角色：Character_A')).toBeVisible()
  await expect(memberGroup.getByText('游戏角色：Character_B')).toBeVisible()
  const firstRole = memberGroup.getByRole('listitem').filter({ hasText: '游戏角色：Character_A' })
  const secondRole = memberGroup.getByRole('listitem').filter({ hasText: '游戏角色：Character_B' })
  await expect(firstRole.getByText('暂无游戏头像', { exact: true })).toBeVisible()
  await expect(firstRole.getByText('LASLOG 资料与站内头像', { exact: true })).toBeVisible()
  await expect(firstRole.locator('img')).toBeVisible()
  await expect(secondRole.getByText('暂无游戏头像', { exact: true })).toBeVisible()
  await expect(secondRole.locator('img')).toHaveCount(0)
  await expect.poll(() => avatars.length).toBe(1)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('online-roster-mobile.png') })
  await dialog.getByRole('button', { name: '下一页在线名单' }).click()
  await expect(dialog.getByText('在线名单 · 第 2 页')).toBeFocused()
  await expect(dialog.getByRole('heading', { name: '访客', exact: true })).toBeVisible()
  const anonymous = dialog.getByRole('listitem').filter({ hasText: '匿名玩家' })
  await expect(anonymous).toHaveText('匿名玩家')
  await expect(anonymous.locator('a, img')).toHaveCount(0)
  await expect(dialog.getByText(/部分观测.*非全部名单/)).toBeVisible()
  await dialog.getByRole('button', { name: '刷新在线名单' }).click()
  await expect(memberGroup.getByRole('link', { name: '同一玩家' })).toHaveCount(2)
  expect(cursors).toEqual([null, 'opaque:/+==', null])
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  await expect(trigger).toBeFocused()
})
