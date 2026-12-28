import { expect, test } from '@playwright/test'
import type { BrowserContext, Page, Route } from '@playwright/test'

const alice = 'd3254809-8807-48df-b3be-8b849d233bc1'
const bob = 'f3411327-4a62-41ff-8277-c160586ea560'
const ref = '019a0000-0000-7000-8000-000000000010'
const nextRef = '019a0000-0000-7000-8000-000000000012'
const serverId = '41a91329-600b-4add-aeff-256b62dcc160'
const at = '2026-12-23T03:00:00Z'
const unread = '**/api/v1/me/notifications/unread-count'
const online = /\/api\/v1\/minecraft\/activity\/overview(?:\?|$)/
const history = '**/api/v1/minecraft/activity/history?*'
const sessionGet = '**/api/auth/session'
const homeRead = /\/api\/v1\/overview\/home\?sections=(?:[A-Z]+,)*PROFILE(?:,|$)/
const staleCopy = /暂未更新，仍显示上次读到的数据/
const retryUnread = /重试读取未读数/

function data(route: Route, value: unknown) {
  return route.fulfill({ json: { data: value } })
}

function inboxCount(route: Route, count: string, login = ref) {
  return route.fulfill({ headers: { 'X-Inbox-Login': login }, json: { data: count } })
}

function unavailable(route: Route, code = 'SERVICE_UNAVAILABLE', status = 503) {
  return route.fulfill({ status, json: { error: { code } } })
}

function population(count: number) {
  return { status: 'COMPLETE', count, roleCount: count, observedAt: at }
}

function observation(count: number) {
  const status = population(count)
  return { overall: status, servers: [{ serverId, name: '测试生存服', population: status }] }
}

async function fixtures(context: BrowserContext) {
  let subject = alice
  let revision = '0'
  let relationship = 'MEMBER'
  const account = () => ({ authenticated: true, user: { sub: subject, username: subject === alice ? 'Alice' : 'Bob' } })
  const entry = () => ({ principalId: subject, relationship, revision, administrator: false, initialization: { state: 'READY', missing: [] } })
  const empty = { status: 'EMPTY', items: [] }
  const sections = { PROFILE: empty, IDENTITIES: empty, SERVERS: empty, PROJECTS: empty, WORKS: empty, ANNOUNCEMENTS: empty, MANAGEMENT: empty }
  await context.route(sessionGet, route => route.fulfill({ json: account() }))
  await context.route('**/api/v1/entry-state', route => data(route, entry()))
  await context.route('**/api/v1/me/browser-sessions?*', route => data(route, {
    observedAt: at, items: [], nextCursor: null,
    currentSession: { sessionRef: subject === alice ? ref : nextRef, current: true, persistent: false, revision: '0',
      createdAt: '2026-12-23T02:00:00Z', idleExpiresAt: '2026-12-23T04:00:00Z', absoluteExpiresAt: '2026-12-23T08:00:00Z' },
  }))
  await context.route('**/api/v1/overview/home*', route => data(route, { entry: entry(), sections }))
  await context.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'isolated-fixture-proof-token-1234' } }))
  await context.route('**/api/v1/me/notifications?*', route => data(route, []))
  await context.route(unread, route => inboxCount(route, '0', subject === alice ? ref : nextRef))
  await context.route('**/api/v1/me/playtime?*', route => data(route, { totalSeconds: 0, servers: [], accounts: [] }))
  await context.route('**/api/v1/minecraft/playtime/leaderboard?*', route => data(route, { items: [], nextCursor: null }))
  await context.route(/\/api\/v1\/minecraft\/activity\/participation(?:\?|$)/, route => data(route, { today: 0, week: 0, month: 0, participants: 0, seconds: 0 }))
  await context.route(history, route => data(route, { points: [] }))
  return {
    account,
    setScope(next: string, version: string, role: 'MEMBER' | 'VISITOR') {
      subject = next
      revision = version
      relationship = role
    },
  }
}

// Chromium headless doesn't reliably background tabs. Drive the same visibility
// event in each tab without changing the application's session or clock state.
async function visibility(page: Page, visible: boolean) {
  await page.evaluate((show) => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, value: show ? 'visible' : 'hidden' })
    Object.defineProperty(document, 'hidden', { configurable: true, value: !show })
    document.dispatchEvent(new Event('visibilitychange'))
  }, visible)
}

async function tick(page: Page, ms: number, match?: string | RegExp) {
  const result = match ? page.waitForResponse(match) : null
  await page.clock.fastForward(ms)
  if (result) await (await result).finished()
}

const inbox = (page: Page) => page.getByRole('banner').getByRole('link', { name: '消息中心' })
const statusCard = (page: Page, name: string) => page.locator('.surface-card').filter({ has: page.getByRole('heading', { name, exact: true }) })
const onlineCount = (page: Page, count: number) => page.getByRole('button', { name: `测试生存服 · 查看在线名单（${count} 人 · ${count} 个角色）` })

test('read-all invalidates visible and hidden tabs without publishing unread data', async ({ context, page }, testInfo) => {
  await fixtures(context)
  let count = '126'
  let commands = 0
  await context.route(unread, route => inboxCount(route, count))
  await context.route('**/api/v1/me/notifications/read-all', (route) => {
    expect(route.request().method()).toBe('POST')
    expect(route.request().headers()['x-inbox-login']).toBe(ref)
    expect(route.request().postDataJSON()).toEqual({ confirmed: true })
    commands++
    count = '0'
    return route.fulfill({ status: 204 })
  })
  const receiver = await context.newPage()
  const sleeping = await context.newPage()
  await receiver.clock.install()
  let sleepingReads = 0
  await sleeping.route(unread, (route) => { sleepingReads++; return inboxCount(route, count) })
  await Promise.all([page.goto('/notifications'), receiver.goto('/activity'), sleeping.goto('/activity')])
  for (const tab of [page, receiver, sleeping]) await expect(inbox(tab)).toContainText('99+')
  await visibility(sleeping, false)
  // Hold a previously started poll until after the read-all completes.
  const oldReply = Promise.withResolvers<undefined>()
  let visibleReads = 0
  await receiver.route(unread, async (route) => {
    if (++visibleReads !== 1) return inboxCount(route, count)
    await oldReply.promise
    return inboxCount(route, '126')
  })
  const started = receiver.waitForRequest(unread)
  await tick(receiver, 60_100)
  await started
  const superseded = receiver.waitForEvent('requestfailed', request => request.url().includes('/unread-count'))
  await receiver.evaluate(() => {
    const messages: unknown[] = []
    Object.assign(window, { receivedInboxSignals: messages })
    const observer = new BroadcastChannel('laslog-inbox')
    observer.onmessage = ({ data }) => { messages.push(data); observer.close() }
  })
  try {
    await page.getByRole('button', { name: '全部已读', exact: true }).click()
    await page.getByRole('button', { name: '确认全部已读' }).click()
    await superseded
    await expect.poll(() => visibleReads).toBe(2)
    await expect(inbox(page)).not.toContainText('99+')
    await expect(inbox(receiver)).not.toContainText('99+')
    await expect.poll(() => receiver.evaluate(() => Reflect.get(window, 'receivedInboxSignals'))).toEqual(['unread-changed'])
    expect(sleepingReads).toBe(1)
  } finally {
    oldReply.resolve(undefined)
  }
  const refreshed = sleeping.waitForResponse(unread)
  await visibility(sleeping, true)
  await refreshed
  await expect(inbox(sleeping)).not.toContainText('99+')
  expect(sleepingReads).toBe(2)
  expect(commands).toBe(1)
  await page.screenshot({ path: testInfo.outputPath('inbox-read-all.png'), fullPage: true })
})

test('unread count retries the first failure and warns only after two transient misses', async ({ context, page }, testInfo) => {
  await fixtures(context)
  await page.clock.install()
  let mode: 'fail' | 'good' | 'doubt' = 'fail'
  let count = '6'
  let reads = 0
  await page.route(unread, (route) => {
    reads++
    if (mode === 'doubt') return unavailable(route, 'AUTHORIZATION_STATE_UNAVAILABLE')
    return mode === 'fail' ? unavailable(route) : inboxCount(route, count)
  })
  await page.goto('/notifications')
  const retry = page.getByRole('button', { name: retryUnread })
  await expect(retry).toBeVisible()
  await expect(inbox(page)).not.toContainText('6')
  mode = 'good'
  await retry.click()
  await expect(inbox(page)).toContainText('6')
  mode = 'fail'
  await tick(page, 60_100, unread)
  await expect(inbox(page)).toContainText('6')
  await expect(retry).toHaveCount(0)
  await tick(page, 60_100, unread)
  await expect(retry).toHaveAccessibleName(/上次更新于/)
  await expect(inbox(page)).toContainText('6')
  await page.setViewportSize({ width: 375, height: 812 })
  await page.screenshot({ path: testInfo.outputPath('unread-stale-mobile.png'), fullPage: true })
  mode = 'good'
  count = '4'
  await tick(page, 60_100)
  expect(reads).toBe(4)
  await tick(page, 60_100, unread)
  await expect(inbox(page)).toContainText('4')
  await expect(retry).toHaveCount(0)
  mode = 'doubt'
  await tick(page, 60_100, unread)
  await expect(inbox(page)).not.toContainText('4')
  await expect(retry).toHaveAccessibleName(/暂不可用/)
  await tick(page, 600_000)
  expect(reads).toBe(6)
})

test('online activity waits for three misses, then recovers; history is independently due at five minutes', async ({ context, page }, testInfo) => {
  await fixtures(context)
  await page.clock.install()
  let onlineReads = 0
  let historyReads = 0
  let rosterReads = 0
  let rankReads = 0
  let fail = false
  await page.route(online, (route) => { onlineReads++; return fail ? unavailable(route) : data(route, observation(onlineReads)) })
  await page.route(history, (route) => {
    historyReads++
    return data(route, { points: [{ at, status: 'COMPLETE', count: historyReads, peak: historyReads, completeSamples: 1, expectedSamples: 1 }] })
  })
  await page.route('**/api/v1/minecraft/playtime/leaderboard?*', (route) => {
    rankReads++
    return data(route, { items: [], nextCursor: null })
  })
  await page.route(/\/api\/v1\/minecraft\/activity\/online(?:\?|$)/, (route) => { rosterReads++; return route.abort() })
  await page.goto('/activity')
  const onlineCard = statusCard(page, '当前在线')
  await expect(onlineCount(page, 1)).toBeVisible()
  await expect.poll(() => historyReads).toBe(1)
  await expect.poll(() => rankReads).toBe(1)
  fail = true
  for (let i = 0; i < 2; i++) {
    await tick(page, 15_100, online)
    await expect(onlineCount(page, 1)).toBeVisible()
    await expect(onlineCard.getByText(staleCopy)).toHaveCount(0)
  }
  await tick(page, 15_100, online)
  await expect(onlineCard.getByText(staleCopy)).toBeVisible()
  await expect(onlineCard.locator('time').first()).toHaveAttribute('datetime', /T/)
  expect(onlineReads).toBe(4)
  expect(historyReads).toBe(1)
  await page.screenshot({ path: testInfo.outputPath('activity-stale-desktop.png'), fullPage: true })
  fail = false
  await onlineCard.getByRole('button', { name: '刷新当前在线' }).click()
  await expect(onlineCount(page, 5)).toBeVisible()
  await expect(onlineCard.getByText(staleCopy)).toHaveCount(0)
  await tick(page, 255_100, history)
  await page.getByText('查看各时段与采样覆盖').click()
  await expect(page.getByRole('row').filter({ hasText: /2026.*11:00/ }).getByRole('cell', { name: '2', exact: true })).toHaveCount(2)
  expect(historyReads).toBe(2)
  expect(rankReads).toBe(1)
  expect(rosterReads).toBe(0)
})

test('workspace status polls every minute, stops when hidden, and resumes only after fresh session and scope', async ({ context, page }) => {
  const fixture = await fixtures(context)
  await page.clock.install()
  let reads = 0
  let unreadReads = 0
  await page.route(unread, (route) => { unreadReads++; return inboxCount(route, '7') })
  await page.route(online, (route) => {
    expect(new URL(route.request().url()).searchParams.get('limit')).toBe('6')
    return data(route, observation(++reads))
  })
  await page.goto('/workspace')
  const card = statusCard(page, '服务器状态')
  await expect(onlineCount(page, 1)).toBeVisible()
  await tick(page, 15_100)
  expect(reads).toBe(1)
  await tick(page, 45_000, online)
  await expect(onlineCount(page, 2)).toBeVisible()
  await visibility(page, false)
  await tick(page, 600_000)
  expect(reads).toBe(2)

  const resume = Promise.withResolvers<undefined>()
  const scope = Promise.withResolvers<undefined>()
  await page.route(sessionGet, async (route) => {
    await resume.promise
    return route.fulfill({ json: fixture.account() })
  })
  await page.route(homeRead, async (route) => {
    await scope.promise
    await route.fallback()
  })
  const check = page.waitForRequest(sessionGet)
  const checkScope = page.waitForRequest(homeRead)
  await visibility(page, true)
  await check
  try {
    await expect(card.getByText('正在确认当前访问范围…')).toBeVisible()
    await expect(onlineCount(page, 2)).toHaveCount(0)
    expect(reads).toBe(2)
    resume.resolve(undefined)
    await checkScope
    await expect(card.getByText('正在确认当前访问范围…')).toBeVisible()
    expect(reads).toBe(2)
  } finally {
    resume.resolve(undefined)
    scope.resolve(undefined)
  }
  await expect(onlineCount(page, 3)).toBeVisible()
  await visibility(page, false)
  await tick(page, 10_000)
  const confirmed = page.waitForResponse(homeRead)
  await visibility(page, true)
  await confirmed
  await expect(onlineCount(page, 3)).toBeVisible()
  await expect(inbox(page)).toContainText('7')
  expect(reads).toBe(3)
  await page.getByRole('link', { name: 'LAS LOG 首页' }).click()
  await expect(page).toHaveURL(/\/$/)
  const totalUnread = unreadReads
  await tick(page, 600_000)
  expect(reads).toBe(3)
  expect(unreadReads).toBe(totalUnread)
})

test('scope and login switches clear stale rosters, counts and late replies', async ({ context, page }) => {
  const fixture = await fixtures(context)
  await page.clock.install()
  let mode: 'member' | 'visitor' | 'other' = 'member'
  let rosterReads = 0
  const held = Promise.withResolvers<undefined>()
  await page.route(unread, route => mode === 'other' ? inboxCount(route, '3', nextRef) : inboxCount(route, '74'))
  await page.route(online, route => data(route, mode === 'member' ? observation(74) : { overall: null, servers: [] }))
  await page.route(/\/api\/v1\/minecraft\/activity\/online(?:\?|$)/, async (route) => {
    if (++rosterReads > 1) await held.promise
    return data(route, { status: 'COMPLETE', observedAt: at, items: [{ gameName: 'PrivateRole', displayName: '不可遗留成员', profileId: null, relationship: 'MEMBER', hasAvatar: false }], nextCursor: null })
  })
  await page.goto('/activity')
  await expect(inbox(page)).toContainText('74')
  await page.getByRole('button', { name: /测试生存服 · 查看在线名单/ }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByText('不可遗留成员')).toBeVisible()
  await dialog.getByRole('button', { name: '刷新在线名单' }).click()
  await expect.poll(() => rosterReads).toBe(2)
  const abort = page.waitForEvent('requestfailed', request => request.url().includes('/activity/online'))
  try {
    mode = 'visitor'
    await tick(page, 15_100, online)
    await abort
    await expect(page.getByText('当前没有获准查看的服务器统计范围。')).toBeVisible()
    await expect(page.getByRole('button', { name: /查看在线名单/ })).toHaveCount(0)
    await visibility(page, false)
    fixture.setScope(alice, '1', 'VISITOR')
    const scoped = page.waitForResponse(online)
    await visibility(page, true)
    await scoped
  } finally {
    held.resolve(undefined)
  }
  await expect(page.getByText('不可遗留成员')).toHaveCount(0)
  await expect(dialog).toHaveCount(0)
  const previous = Promise.withResolvers<undefined>()
  const newLogin = Promise.withResolvers<undefined>()
  let sessionReads = 0
  await page.route(sessionGet, async (route) => {
    const reply = fixture.account()
    await (++sessionReads === 1 ? previous.promise : newLogin.promise)
    return route.fulfill({ json: reply })
  })
  await visibility(page, false)
  await visibility(page, true)
  await expect.poll(() => sessionReads).toBe(1)
  try {
    await visibility(page, false)
    mode = 'other'
    fixture.setScope(bob, '0', 'MEMBER')
    await visibility(page, true)
    previous.resolve(undefined)
    await expect.poll(() => sessionReads).toBe(2)
    await expect(inbox(page)).not.toContainText('74')
    await expect(statusCard(page, '当前在线').getByText('正在确认当前访问范围…')).toBeVisible()
  } finally {
    previous.resolve(undefined)
    newLogin.resolve(undefined)
  }
  await expect(page.getByRole('link', { name: '会话与安全：Bob' })).toBeVisible()
  await expect(inbox(page)).toContainText('3')
  await expect(inbox(page)).not.toContainText('74')
  await expect(page.getByText('74 人', { exact: true })).toHaveCount(0)
  await expect(dialog).toHaveCount(0)
  expect(rosterReads).toBe(2)
})
