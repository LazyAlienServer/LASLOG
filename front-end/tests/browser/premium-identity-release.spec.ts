import { expect, test } from '@playwright/test'
import type { Page, Route } from '@playwright/test'
import { browserLoginFixture, captureCommand, holdReply, newLoginRef, newSubject, pauseTabRecheck } from '../fixtures/browser-login'
import type { CapturedCommand } from '../fixtures/browser-login'

const identityUuid = '019a0000-0000-7000-8000-000000000021'
const linkRef = '019a0000-0000-7000-8000-000000000022'
const operationRef = '019a0000-0000-7000-8000-000000000023'
const offlineUuid = '019a0000-0000-7000-8000-000000000024'
const offlineLink = '019a0000-0000-7000-8000-000000000025'
const detailPath = `/api/v1/me/minecraft/premium-identities/${identityUuid}`
const releasePath = `/api/v1/me/minecraft/premium-identities/${linkRef}/release`
const statusPath = `/api/v1/me/minecraft/premium-unlink-operations/${operationRef}`
const keyPath = '/api/v1/me/minecraft/premium-unlink-operations/by-key'
const linkedAt = '2026-11-12T09:00:00.123456Z'
const observedAt = '2026-11-14T12:00:00Z'
const revision = '9007199254740993'
const released = { operationRef, linkRef, identityUuid, mode: 'PREMIUM', state: 'RELEASED', revision: '9007199254740994', releasedAt: observedAt }
const scope = (page: Page) => page.getByRole('region', { name: '本人正版绑定解绑' })
const data = (route: Route, value: unknown) => route.fulfill({ json: { data: value } })

async function fixture(page: Page) {
  const login = await browserLoginFixture(page)
  const requests = { list: 0, detail: 0, newestLink: linkRef, recent: true }
  await page.route('**/api/auth/recent-password', (route) => {
    expect(route.request().method()).toBe('GET')
    const auth = Math.floor(Date.now() / 1000) * 1000 - 60_000
    const stamp = (milliseconds: number) => new Date(milliseconds).toISOString().replace('.000Z', 'Z')
    return route.fulfill({ json: requests.recent
      ? { recent: true, authTime: stamp(auth), expiresAt: stamp(auth + 900_000) }
      : { recent: false, authTime: null, expiresAt: null } })
  })
  await page.route('**/api/v1/me/minecraft-identities?*', (route) => {
    requests.list++
    return data(route, { observedAt, account: { serviceAccess: 'ALLOWED', relationship: 'MEMBER', platformAccess: 'ACTIVE' }, items: [
      { mode: 'PREMIUM', linkRef, identityUuid, linkedAt, defaultDisplay: true, gameName: 'VerifiedBuilder' },
      { mode: 'OFFLINE', linkRef: offlineLink, identityUuid: offlineUuid, linkedAt, defaultDisplay: false },
    ], nextCursor: null })
  })
  await page.route(`**${detailPath}`, (route) => {
    requests.detail++
    return data(route, { mode: 'PREMIUM', linkRef: requests.newestLink, identityUuid, linkedAt, state: 'ACTIVE', revision })
  })
  return { login, requests }
}

async function inspect(page: Page) {
  await page.goto('/me/security')
  await page.getByRole('button', { name: '读取本人Minecraft绑定与账号状态' }).click()
  await page.getByRole('button', { name: '解绑正版身份 VerifiedBuilder', exact: true }).click()
  await scope(page).getByRole('button', { name: '读取本人正版绑定管理详情' }).click()
}

async function confirmRelease(page: Page) {
  const panel = scope(page)
  await panel.getByRole('checkbox', { name: /确认仅解除这条已检查/ }).check()
  await panel.getByRole('button', { name: '明确解绑本人正版账号' }).click()
}

test('mobile owner checks the default and risk, requires recent proof, and distinguishes release from physical closure', async ({ page }, testInfo) => {
  const { requests } = await fixture(page)
  requests.recent = false
  const writes: CapturedCommand[] = []
  await page.route(`**${releasePath}`, (route) => {
    writes.push(captureCommand(route))
    expect(route.request().headers()['x-csrf-token']).toBeTruthy()
    expect(route.request().headers()['if-match']).toBeUndefined()
    return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: { ...released, repeated: false } } })
  })
  let physicallyClosed = false
  await page.route(`**${statusPath}`, route => data(route, { ...released,
    execution: { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' },
    physical: { state: physicallyClosed ? 'PHYSICAL_CLOSED' : 'UNKNOWN' },
  }))
  await page.setViewportSize({ width: 375, height: 812 })
  await inspect(page)
  const panel = scope(page)
  await expect(panel.getByText(/已核对绑定/)).toBeFocused()
  await expect(panel.locator(`time[datetime="${linkedAt}"]`)).toContainText(/:00:00\.123456/)
  await expect(panel.getByText('VerifiedBuilder', { exact: false }).first()).toBeVisible()
  await expect(panel.getByText(/读取清单时为默认展示/)).toBeVisible()
  await expect(panel.getByText(/不会删除或迁移游戏存档/)).toBeVisible()
  await expect(panel.getByRole('checkbox')).toHaveCount(1)
  await expect(panel.getByRole('button', { name: '明确解绑本人正版账号' })).toBeDisabled()
  const selectOffline = page.getByRole('button', { name: '选择管理离线身份', exact: true })
  await expect(selectOffline).toBeVisible()
  await expect(selectOffline).toHaveAccessibleDescription(`Minecraft UUID：${offlineUuid}`)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await panel.scrollIntoViewIfNeeded()
  await page.screenshot({ path: testInfo.outputPath('premium-release-mobile.png') })
  await confirmRelease(page)
  await expect(panel.getByRole('alert')).toContainText('近期密码认证')
  expect(writes).toEqual([])
  requests.recent = true
  await confirmRelease(page)
  await expect(panel.getByText(/解绑已记录/)).toBeVisible()
  await expect(panel.getByText(/尚未确认连接已实际关闭/)).toBeVisible()
  expect(writes).toEqual([{ path: releasePath, key: expect.stringMatching(/^[0-9a-f-]{36}$/), body: { confirmed: true, expectedRevision: revision } }])
  expect(requests.list).toBe(1)
  await panel.getByRole('button', { name: '读取本次正版解绑执行状态' }).click()
  await expect(panel.getByText(/尚无实际关闭证据/)).toBeVisible()
  physicallyClosed = true
  await panel.getByRole('button', { name: '读取本次正版解绑执行状态' }).click()
  await expect(panel.getByText(/本次涉及的连接均有实际关闭证据/)).toBeVisible()
})

test('identical unnamed actions identify the selected offline row without putting UUIDs in action names', async ({ page }) => {
  await browserLoginFixture(page)
  const otherUuid = '019a0000-0000-7000-8000-000000000026'
  const otherLink = '019a0000-0000-7000-8000-000000000027'
  await page.route('**/api/v1/me/minecraft-identities?*', route => data(route, {
    observedAt, account: { serviceAccess: 'ALLOWED', relationship: 'MEMBER', platformAccess: 'ACTIVE' },
    items: [
      { mode: 'OFFLINE', linkRef: offlineLink, identityUuid: offlineUuid, linkedAt, defaultDisplay: false },
      { mode: 'OFFLINE', linkRef: otherLink, identityUuid: otherUuid, linkedAt, defaultDisplay: false },
    ],
    nextCursor: null,
  }))
  await page.goto('/me/security')
  await page.getByRole('button', { name: '读取本人Minecraft绑定与账号状态' }).click()
  for (const uuid of [offlineUuid, otherUuid]) {
    const row = page.getByRole('article').filter({ hasText: uuid })
    await expect(row.getByText(`Minecraft UUID：${uuid}`)).toBeVisible()
    await expect(row.getByRole('button', { name: '设为默认展示', exact: true })).toHaveAccessibleDescription(`Minecraft UUID：${uuid}`)
    const select = row.getByRole('button', { name: '选择管理离线身份', exact: true })
    await expect(select).toHaveAccessibleDescription(`Minecraft UUID：${uuid}`)
    await select.click()
    await expect(page.getByRole('region', { name: '仅本人OFFLINE身份解绑' })).toContainText(`待检查离线角色UUID：${uuid}`)
  }
})

test('desktop recovers by key first, then allows only one explicitly confirmed identical retry', async ({ page }, testInfo) => {
  const { requests } = await fixture(page)
  const writes: CapturedCommand[] = []
  const lookups: (string | undefined)[] = []
  await page.route(`**${releasePath}`, (route) => {
    writes.push(captureCommand(route))
    return route.abort('failed')
  })
  let lookupResult: 'unavailable' | 'missing' | 'found' = 'unavailable'
  await page.route(`**${keyPath}`, (route) => {
    const request = route.request()
    expect(request.method()).toBe('GET')
    expect(new URL(request.url()).search).toBe('')
    lookups.push(request.headers()['idempotency-key'])
    if (lookupResult === 'found') return data(route, { ...released, execution: { state: 'NOT_REQUIRED', pendingCommands: '0', appliedCommands: '0' }, physical: { state: 'NOT_REQUIRED' } })
    return lookupResult === 'missing'
      ? route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
      : route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } })
  })
  await page.setViewportSize({ width: 1280, height: 900 })
  await inspect(page)
  await confirmRelease(page)
  const panel = scope(page)
  const lookup = panel.getByRole('button', { name: '按原操作键查询解绑回执' })
  await expect(lookup).toBeVisible()
  const retry = panel.getByRole('button', { name: '明确重试一次原解绑命令' })
  await expect(retry).toHaveCount(0)
  expect(lookups).toEqual([])
  await lookup.click()
  await expect(panel.getByRole('alert')).toContainText('暂时无法确认')
  await expect(retry).toHaveCount(0)
  lookupResult = 'missing'
  await lookup.click()
  await expect(panel.getByRole('alert')).toContainText('不能据此判断原操作未提交')
  await expect(retry).toBeDisabled()
  await panel.getByRole('checkbox', { name: /确认只重试一次同一条原解绑命令/ }).check()
  await retry.click()
  await expect(panel.getByRole('alert')).toHaveText('原解绑结果仍未知，仍可查询原回执；不会再重试。')
  await expect(panel.getByText('已使用本页唯一一次重试；仍可查询原回执。', { exact: true })).toBeVisible()
  await expect(retry).toHaveCount(0)
  expect(writes).toHaveLength(2)
  expect(writes[1]).toEqual(writes[0])
  requests.recent = false
  lookupResult = 'found'
  await lookup.click()
  await expect(panel.getByText(/本次没有需要关闭的连接/)).toBeVisible()
  expect(lookups).toEqual([writes[0]?.key, writes[0]?.key, writes[0]?.key])
  await panel.scrollIntoViewIfNeeded()
  await page.screenshot({ path: testInfo.outputPath('premium-release-desktop.png') })
})

test('an exact-login change for the same account cannot send the previously checked release', async ({ page }) => {
  const { login, requests } = await fixture(page)
  const writes: CapturedCommand[] = []
  await page.route(`**${releasePath}`, (route) => {
    writes.push(captureCommand(route))
    return route.abort()
  })
  await inspect(page)
  await expect(scope(page).getByRole('checkbox')).toBeVisible()
  login.reference = newLoginRef
  await confirmRelease(page)
  await expect(scope(page).getByRole('alert')).toContainText('浏览器登录已变化')
  await expect(scope(page).getByRole('checkbox')).toHaveCount(0)
  expect(writes).toEqual([])
  expect(requests.list).toBe(1)
})

test('server refusal for stale SSO evidence does not retry or carry confirmation to a new check', async ({ page }) => {
  const { requests } = await fixture(page)
  const writes: CapturedCommand[] = []
  await page.route(`**${releasePath}`, (route) => {
    writes.push(captureCommand(route))
    return route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } })
  })
  await inspect(page)
  await confirmRelease(page)
  const panel = scope(page)
  await expect(panel.getByRole('alert')).toContainText('近期密码认证已无效')
  await expect(panel.getByRole('checkbox')).toHaveCount(0)
  await expect(panel.getByRole('button', { name: '按原操作键查询解绑回执' })).toHaveCount(0)
  expect(writes).toHaveLength(1)
  expect(requests.list).toBe(1)
  const read = page.getByRole('button', { name: '读取本人Minecraft绑定与账号状态' })
  await panel.getByRole('button', { name: '关闭正版解绑' }).click()
  await expect(read).toBeFocused()
  await read.click()
  await page.getByRole('button', { name: /选择管理离线身份/ }).click()
  const offline = page.getByRole('region', { name: '仅本人OFFLINE身份解绑' })
  await expect(offline.getByText('存档交接风险：')).toBeVisible()
  await expect(panel).toHaveCount(0)
})

test('a replacement binding returned by the detail endpoint cannot be confirmed using the old row', async ({ page }) => {
  const { requests } = await fixture(page)
  requests.newestLink = newLoginRef
  await inspect(page)
  await expect(scope(page).getByRole('alert')).toContainText('重新读取本人绑定清单')
  await expect(scope(page).getByRole('checkbox')).toHaveCount(0)
  await expect(page.getByText(newLoginRef, { exact: false })).toHaveCount(0)
})

test('a late Premium receipt is discarded after changing accounts without reloading the old list', async ({ page }) => {
  const { login, requests } = await fixture(page)
  const held = holdReply()
  const dispatched = holdReply()
  await page.route(`**${releasePath}`, async (route) => {
    dispatched.release()
    await held.wait
    return route.fulfill({ status: 200, headers: { 'X-Game-Execution': 'NOT_REQUIRED' }, json: { data: { ...released, repeated: false } } })
  })
  await inspect(page)
  await confirmRelease(page)
  await dispatched.wait
  try {
    login.subject = newSubject
    login.reference = newLoginRef
    const resume = await pauseTabRecheck(page, login)
    resume()
    await expect(page.getByText(newSubject, { exact: true })).toBeVisible()
    await page.getByRole('button', { name: '读取本人浏览器登录' }).click()
    await expect(page.getByText(newLoginRef, { exact: true })).toBeVisible()
    const delivered = page.waitForResponse(response => new URL(response.url()).pathname === releasePath && response.status() === 200)
    held.release()
    expect(await (await delivered).finished()).toBeNull()
    await expect(scope(page)).toHaveCount(0)
    await expect(page.getByText(operationRef, { exact: false })).toHaveCount(0)
    await expect(page.getByText(newLoginRef, { exact: true })).toBeVisible()
    expect(requests.list).toBe(1)
  } finally {
    held.release()
  }
})
