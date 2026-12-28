import { expect, test } from '@playwright/test'
import type { Locator, Page, Route } from '@playwright/test'
import type { OwnApplications } from '../../app/utils/whitelist-applications'
import { loginRef, newLoginRef } from '../fixtures/browser-login'
import { appealId, banFixture, banId, ownAppealsFixture } from '../fixtures/bans'
import { renewalOverview } from '../fixtures/renewal'
import { accessFixture, availableFixture } from '../fixtures/server-rules'
import { principalId, serverId } from '../fixtures/servers'
import { applicationFixture, applicationId, applicationsFixture, checkedApplicationRules } from '../fixtures/whitelist-applications'
import { entitlementId } from '../fixtures/whitelist-review'

const base = `/api/v1/servers/${serverId}`
const empty = { status: 'EMPTY', items: [] }
const emptyGroups = ['PROJECT_INVITATION', 'OWNER_PROPOSAL', 'WORK_CREDIT', 'BUNDLE_CONSENT', 'ANNOUNCEMENT_ACK', 'POLL_VOTE']
  .map(kind => ({ kind, ...empty, nextCursor: null }))
const workspaceActions = (principal: string) => ({
  business: { principalId: principal, groups: emptyGroups }, taskStatus: 'EMPTY',
  tasks: { total: 0, dueSoon: 0, overdue: 0, items: [] },
  checkedAt: '2026-12-23T03:00:00Z', validUntil: null,
})
const otherPrincipal = 'c4308734-41d5-43a6-aab0-1833736c547f'
const server = (detail: string, title = '建造服', at: string | null = null) => ({ status: 'DATA', items: [{ id: serverId, title, detail, at }] })
const data = (route: Route, value: unknown) => route.fulfill({ json: { data: value } })

async function setup(page: Page, opening = server('OPEN'), relationship: 'MEMBER' | 'VISITOR' = 'MEMBER', projectTitle = '保留的项目') {
  const scopeReads: string[] = []
  let principal = principalId
  let scoped = (route: Route) => data(route, { entry: entry(), sections: { SERVERS: server('PENDING') } })
  let ownApplications: () => OwnApplications = applicationsFixture
  const entry = () => ({ principalId: principal, relationship, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } })
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principal, username: principal === principalId ? 'Builder' : 'Second' } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'workspace-fixture-12345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => data(route, entry()))
  await page.route('**/api/v1/overview/home*', (route) => {
    const selection = new URL(route.request().url()).searchParams.get('sections')
    const home = selection?.split(',').includes('PROFILE') === true
    scopeReads.push(home ? 'HOME' : selection ?? 'UNSELECTED')
    if (selection === 'SERVERS') return scoped(route)
    if (selection === 'MANAGEMENT') return data(route, { entry: entry(), sections: { MANAGEMENT: empty } })
    const actions = workspaceActions(principal)
    if (selection === 'ACTIONS') return data(route, { entry: entry(), sections: {}, actions })
    return data(route, { entry: entry(), actions, sections: {
      PROFILE: { status: 'DATA', items: [{ id: principal, title: principal === principalId ? '建造者' : '另一位成员', detail: 'builder' }] },
      PROJECTS: { status: 'DATA', items: [{ id: serverId, title: projectTitle, detail: 'ACTIVE' }] },
      SERVERS: principal === principalId ? opening : server('PAUSED', '新账号的服务器'),
      IDENTITIES: empty, MANAGEMENT: empty, WORKS: empty, ANNOUNCEMENTS: empty,
    } })
  })
  await page.route('**/api/v1/me/action-items?*', route => data(route, { principalId: principal, groups: emptyGroups }))
  await page.route('**/api/v1/me/server-access', route => data(route, accessFixture()))
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({
    headers: { 'X-Inbox-Login': principal === principalId ? loginRef : newLoginRef }, json: { data: '3' },
  }))
  await page.route('**/api/v1/minecraft/activity/overview?*', route => data(route, { overall: { status: 'NOT_CONFIGURED', count: null, roleCount: null, observedAt: null }, servers: [] }))
  await page.route('**/api/v1/servers/available', route => data(route, availableFixture()))
  const { preview, acceptance } = checkedApplicationRules()
  await page.route(`**${base}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: preview }))
  await page.route(`**${base}/rule-acceptance`, route => data(route, acceptance))
  await page.route(`**${base}/applications/me`, route => data(route, ownApplications()))
  await page.route(`**${base}/applications/${applicationId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: applicationFixture() }))
  return {
    scopeReads, entry,
    switchAccount: () => { principal = otherPrincipal },
    applyScoped: (respond: typeof scoped) => { scoped = respond },
    applicationState: (state: typeof ownApplications) => { ownApplications = state },
  }
}

test('keeps a long project link within the 375px workspace and shows keyboard focus', async ({ page }) => {
  const title = 'CommunityProjectWithoutSpaces'.repeat(8)
  await page.setViewportSize({ width: 375, height: 812 })
  await setup(page, undefined, undefined, title)
  await page.goto('/workspace')
  const project = page.getByRole('link', { name: title })
  await expect(project).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  const more = page.getByRole('heading', { name: '我的项目' }).locator('..').getByRole('link', { name: '查看全部' })
  await more.focus()
  await page.keyboard.press('Tab')
  await expect(project).toBeFocused()
  await expect(project).toHaveCSS('outline-style', 'solid')
})

const badge = (page: Page) => page.getByRole('button', { name: '建造服 · 查看规则与申请' })
async function confirmApplication(form: Locator, renewal = false) {
  await form.getByLabel('申请说明（必填，最多2000字符）').fill('申请参与建设。')
  await form.getByRole('checkbox', { name: /确认以本人账号/ }).check()
  await form.getByRole('button', { name: renewal ? '明确提交续期申请' : '明确提交初始申请' }).click()
}

for (const renewal of [false, true]) {
  test(`confirmed ${renewal ? 'renewal' : 'initial application'} closes only the workspace dialog and refreshes the authorized summary`, async ({ page }, testInfo) => {
    const expiry = renewalOverview().renewalCandidates[0]!.expiresAt
    const fixture = await setup(page, renewal ? server('EXPIRING', '建造服', expiry) : undefined)
    if (renewal) fixture.applicationState(renewalOverview)
    const refreshed = Promise.withResolvers<undefined>()
    const release = Promise.withResolvers<undefined>()
    fixture.applyScoped(async (route) => {
      refreshed.resolve(undefined)
      await release.promise
      return data(route, { entry: fixture.entry(), sections: { SERVERS: renewal ? server('RENEWING', '建造服', expiry) : server('PENDING') } })
    })
    let writes = 0
    await page.route(`**${renewal ? `${base}/entitlements/${entitlementId}/renewals` : `${base}/applications`}`, (route) => {
      const request = route.request()
      expect(request.method()).toBe('POST')
      expect(request.postDataJSON()).toMatchObject({ confirmed: true, statement: '申请参与建设。', ...(renewal ? { expectedEntitlementRevision: '0' } : {}) })
      writes++
      return data(route, { applicationId, repeated: false })
    })
    await page.setViewportSize({ width: 375, height: 812 })
    await page.goto('/workspace')
    const dialog = page.getByRole('dialog')
    if (!renewal) {
      await badge(page).click()
      await expect(dialog.getByLabel(/申请说明/)).toBeVisible()
      await page.keyboard.press('Escape')
      await expect(dialog).toHaveCount(0)
      await expect(badge(page)).toBeFocused()
      expect(fixture.scopeReads).toEqual(['HOME'])
    }
    await badge(page).click()
    await confirmApplication(dialog, renewal)
    try {
      await refreshed.promise
      await expect(dialog).toHaveCount(0)
      await expect(badge(page)).toBeFocused()
      await expect(page.getByRole('status').filter({ hasText: renewal ? '续期申请已提交' : '白名单申请已提交' })).toContainText('不授予白名单或入服许可')
      await expect(page.getByRole('link', { name: '保留的项目' })).toBeVisible()
      await expect(badge(page)).toHaveText(renewal ? '剩余 7 天' : '申请白名单')
    } finally { release.resolve(undefined) }
    await expect(badge(page)).toHaveText(renewal ? '续期中' : '审核中')
    expect(fixture.scopeReads).toEqual(['HOME', 'SERVERS'])
    expect(writes).toBe(1)
    await page.screenshot({ path: testInfo.outputPath(renewal ? 'workspace-renewal-confirmed.png' : 'workspace-application-confirmed.png') })
  })
}

test('lost application response keeps the statement and allows a read, not an automatic second submission', async ({ page }) => {
  const fixture = await setup(page)
  let writes = 0
  await page.route(`**${base}/applications`, (route) => {
    writes++
    return route.abort('failed')
  })
  await page.goto('/workspace')
  await badge(page).click()
  const dialog = page.getByRole('dialog')
  await confirmApplication(dialog)
  await expect(dialog.getByText(/不会自动重试/)).toBeVisible()
  await expect(dialog.getByLabel(/申请说明/)).toHaveCount(0)
  await dialog.getByRole('button', { name: '刷新申请状态' }).click()
  await expect(dialog.getByLabel(/申请说明/)).toHaveValue('申请参与建设。')
  await expect(dialog.getByRole('button', { name: '明确提交初始申请' })).toBeDisabled()
  fixture.applicationState(() => applicationsFixture(true))
  await dialog.getByRole('button', { name: '刷新申请状态' }).click()
  await expect(dialog.getByText('申请加入服务器。', { exact: true })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '明确提交初始申请' })).toHaveCount(0)
  await dialog.getByRole('button', { name: '关闭弹窗' }).click()
  await expect(badge(page)).toHaveText('申请白名单')
  expect(writes).toBe(1)
  expect(fixture.scopeReads).toEqual(['HOME'])
})

test('confirmed appeal refreshes the summary and keeps its dialog open until manual close', async ({ page }) => {
  const fixture = await setup(page, server('BANNED'))
  fixture.applyScoped(route => data(route, { entry: fixture.entry(), sections: { SERVERS: server('BANNED') } }))
  await page.route(`**${base}/bans/me`, route => data(route, [banFixture()]))
  await page.route(`**${base}/bans/${banId}/appeals/me`, route => data(route, ownAppealsFixture()))
  await page.route(`**${base}/bans/${banId}/appeals`, route => data(route, { id: appealId, repeated: false }))
  await page.goto('/workspace')
  await badge(page).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel(/申诉说明/).fill('请复核封禁。')
  await dialog.getByRole('checkbox', { name: /确认以本人账号/ }).check()
  const read = page.waitForResponse('**/api/v1/overview/home?sections=SERVERS')
  await dialog.getByRole('button', { name: '明确提交本人申诉' }).click()
  await expect(dialog.getByText(/申诉已提交.*不解除封禁/)).toBeVisible()
  await read
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  await expect(badge(page)).toHaveText('封禁中')
  expect(fixture.scopeReads).toEqual(['HOME', 'SERVERS'])
})

test('denial discards the previous server summary without invalidating other cards or retrying', async ({ page }) => {
  const fixture = await setup(page)
  fixture.applyScoped(route => route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } }))
  await page.route(`**${base}/applications`, route => data(route, { applicationId, repeated: false }))
  await page.goto('/workspace')
  await badge(page).click()
  await confirmApplication(page.getByRole('dialog'))
  await expect(page.getByText('当前账号无权查看。', { exact: true })).toBeVisible()
  await expect(badge(page)).toHaveCount(0)
  await expect(page.getByText(/白名单申请已提交/)).toHaveCount(0)
  await expect(page.getByRole('button', { name: '重读服务器资格' })).toHaveCount(0)
  await expect(page.getByRole('link', { name: '保留的项目' })).toBeVisible()
  expect(fixture.scopeReads).toEqual(['HOME', 'SERVERS'])
})

test('a previous account’s late server summary cannot overwrite the new account', async ({ page }) => {
  const fixture = await setup(page)
  const refreshed = Promise.withResolvers<undefined>()
  const release = Promise.withResolvers<undefined>()
  const sent = Promise.withResolvers<undefined>()
  fixture.applyScoped(async (route) => {
    const originalEntry = fixture.entry()
    refreshed.resolve(undefined)
    await release.promise
    await data(route, { entry: originalEntry, sections: { SERVERS: server('PENDING', '旧账号服务器') } })
    sent.resolve(undefined)
  })
  await page.route(`**${base}/applications`, route => data(route, { applicationId, repeated: false }))
  await page.goto('/workspace')
  await badge(page).click()
  await confirmApplication(page.getByRole('dialog'))
  try {
    await refreshed.promise
    fixture.switchAccount()
    await page.getByRole('button', { name: '重新检查会话' }).click()
    await expect(page.getByRole('heading', { name: '欢迎，另一位成员' })).toBeVisible()
    await expect(page.getByRole('link', { name: '新账号的服务器' })).toBeVisible()
  } finally { release.resolve(undefined) }
  await sent.promise
  await expect(page.getByRole('link', { name: '新账号的服务器' })).toBeVisible()
  await expect(page.getByText(/白名单申请已提交|旧账号服务器/)).toHaveCount(0)
})

for (const relationship of ['MEMBER', 'VISITOR'] as const) {
  test(`${relationship} sees own workspace avatar and verified game names without UUID labels`, async ({ page }, testInfo) => {
    const fixture = await setup(page, undefined, relationship)
    const saved = '3c176f72-fa64-4207-927a-0edcf33c422b'
    const newest = 'ac8a598b-e6aa-4e1d-b29e-ed3d960bfe05'
    const unnamed = 'dbbc56ff-ca8f-4802-8b45-263ec2e345b7'
    const card = (id: string, title: string, at: string) => ({ id, title, at })
    await page.route(url => url.pathname === '/api/v1/overview/home' && url.searchParams.get('sections')?.split(',').includes('PROFILE') === true, route => data(route, { entry: fixture.entry(), actions: workspaceActions(principalId), sections: {
      PROFILE: { status: 'DATA', items: [{ id: principalId, title: '工坊成员', hasAvatar: true }] },
      IDENTITIES: { status: 'DATA', items: [
        { ...card(saved, 'PREMIUM', '2026-01-02T00:00:00Z'), gameName: 'SavedOld', defaultDisplay: true },
        { ...card(newest, 'PREMIUM', '2026-11-03T00:00:00Z'), gameName: 'Newest', defaultDisplay: false },
        { ...card(unnamed, 'OFFLINE', '2026-11-02T00:00:00Z'), defaultDisplay: false },
      ] },
      SERVERS: empty, PROJECTS: empty, WORKS: empty, ANNOUNCEMENTS: empty, MANAGEMENT: empty,
    } }))
    const avatarReads: string[] = []
    page.on('request', request => {
      const path = new URL(request.url()).pathname
      if (path.endsWith('/avatar')) avatarReads.push(path)
    })
    await page.route('**/api/v1/me/profile/avatar', route => route.fulfill({
      contentType: 'image/png',
      body: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=', 'base64'),
    }))
    await page.setViewportSize({ width: 375, height: 812 })
    await page.goto('/workspace')
    const profileLink = page.getByRole('link', { name: '个人主页', exact: true })
    const destination = relationship === 'VISITOR' ? '/me/profile' : `/profiles/${principalId}`
    await expect(profileLink.locator('img')).toHaveJSProperty('naturalWidth', 1)
    await expect(profileLink).toHaveAttribute('href', destination)
    const accounts = page.getByRole('link', { name: /SavedOld|Newest|未记录游戏名称/ })
    await expect(accounts).toHaveText([/SavedOld.*正版身份/, /Newest.*正版身份/, /未记录游戏名称.*离线身份/])
    await expect(accounts.first().locator('..').getByText('默认', { exact: true })).toBeVisible()
    await expect(page.getByText(new RegExp(`${saved}|${newest}|${unnamed}`))).toHaveCount(0)
    expect(avatarReads).toEqual(['/api/v1/me/profile/avatar'])
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
    await page.screenshot({ path: testInfo.outputPath('workspace-identities-mobile.png') })
    await profileLink.click()
    await expect(page).toHaveURL(new RegExp(`${destination}$`))
  })
}

test('standalone server access keeps the receipt inline, without refreshing a home summary', async ({ page }) => {
  const fixture = await setup(page)
  await page.route(`**${base}/presentation`, route => data(route, { serverId, name: '建造服', summary: null, intake: 'OPEN', links: [], connectionAddress: null, displayFields: [] }))
  await page.route(`**${base}/applications`, route => data(route, { applicationId, repeated: false }))
  await page.goto(`/servers/${serverId}?tab=access`)
  const form = page.getByRole('region', { name: '本人白名单申请与续期' })
  await confirmApplication(form)
  await expect(form.getByText(/申请已提交.*不延长权益/)).toBeVisible()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(fixture.scopeReads).not.toContain('SERVERS')
})
