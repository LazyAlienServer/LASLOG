import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture } from '../fixtures/browser-login'
import { accessFixture, acceptanceFixture, availableFixture, previewFixture } from '../fixtures/server-rules'
import { managedFixture, principalId, serverFixture, serverId } from '../fixtures/servers'

const host = `http://127.0.0.1:${process.env.LASLOG_STATIC_TEST_PORT ?? process.env.LASLOG_BROWSER_TEST_STATIC_PORT ?? '18091'}`
const space = `${host}/servers/${serverId}`
const otherId = '3e254809-8807-48df-b3be-8b849d233bc8'
const contentId = '31254809-8807-48df-b3be-8b849d233bc7'
const at = '2026-11-14T00:00:00Z'
const name = '琉璃生存服'
const literal = '<img src=x onerror=alert(1)>'
const presentation = {
  serverId, name, summary: '面向社区成员的长期生存与工程建设服务器。', intake: 'OPEN',
  links: [{ label: '建设文档', url: 'https://docs.example.net/' }],
  connectionAddress: 'play.example.net:25566',
  displayFields: [{ label: '游戏版本', value: '1.21.4' }, { label: '服务端', value: 'Fabric' }, { label: '纯文本示例', value: literal }],
}
const population = { status: 'COMPLETE', count: 4, roleCount: 6, observedAt: at }

async function entrance(page: Page, relationship: 'MEMBER' | 'VISITOR', administrator = false) {
  await browserLoginFixture(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId, relationship, administrator, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route('**/api/v1/me/server-access', route => route.fulfill({ json: { data: accessFixture() } }))
}

async function readPresentation(page: Page, address: string | null = presentation.connectionAddress) {
  await page.route(`**/api/v1/servers/${serverId}/presentation`, route => route.fulfill({ json: { data: { ...presentation, connectionAddress: address } } }))
  await page.route('**/api/v1/minecraft/activity/overview', route => route.fulfill({ json: { data: {
    overall: { ...population, count: 100 },
    servers: [{ serverId, name, population }, { serverId: otherId, name: '不要显示的另一台服务器', population }],
  } } }))
  await page.route('**/api/v1/me/playtime?*', route => route.fulfill({ json: { data: { totalSeconds: 7200, servers: [{ serverId, name, seconds: 3600 }], accounts: [] } } }))
}

async function scopedContent(page: Page) {
  for (const [domain, title] of [['announcements', '本服公告详情入口'], ['polls', '本服投票历史入口']] as const) {
    await page.route(`**/api/v1/${domain}/browse?*`, (route) => {
      const query = new URL(route.request().url()).searchParams
      expect(query.get('scopeKind')).toBe('SERVER')
      expect(query.get('scopeId')).toBe(serverId)
      const fields = domain === 'polls' ? { state: 'CLOSED', archived: false }
        : { state: 'PUBLISHED', priority: 'NORMAL', pinPosition: 1, confirmation: null }
      return route.fulfill({ json: { data: { items: [{ id: contentId, scopeKind: 'SERVER', scopeId: serverId, scopeName: name, title, updatedAt: at, ...fields }], total: 1 } } })
    })
  }
  await page.route('**/api/v1/announcements?*', route => {
    const query = new URL(route.request().url()).searchParams
    expect(query.get('scopeKind')).toBe('SERVER')
    expect(query.get('scopeId')).toBe(serverId)
    expect(query.get('view')).toBe('SERVER_OVERVIEW')
    return route.fulfill({ json: { data: { items: [{ announcementId: contentId, scopeKind: 'SERVER', scopeId: serverId, title: '工程建设规范更新', body: 'Preview fixture', version: '3', revisionId: contentId, updatedAt: at, withdrawnAt: null, withdrawalExplanation: null, expiresAt: null, state: 'PUBLISHED', pinPosition: 1, priority: 'NORMAL', requiresAck: false, visitorAdmission: false }], nextCursor: null } } })
  })
  await page.route('**/api/v1/polls?*', route => {
    const query = new URL(route.request().url()).searchParams
    expect(query.get('scopeKind')).toBe('SERVER')
    expect(query.get('scopeId')).toBe(serverId)
    expect(query.get('view')).toBe('SERVER_OVERVIEW')
    return route.fulfill({ json: { data: { items: [{ poll: { pollId: contentId, scopeKind: 'SERVER', serverId, projectId: null, title: '主城风格征集', description: '', state: 'OPEN', archived: false, version: 3, privacy: 'PROTECTED', selectionMode: 'SINGLE_CHOICE', maxSelections: 1, abstention: false, resultVisibility: 'LIVE', outcomeType: 'SURVEY', quorum: null, ratioNumerator: null, ratioDenominator: null, visitorAdmission: false, visitorVoting: false, deadline: null, notifyEligible: false, cancellationReason: null, cancelledAt: null, cancelledBy: null }, effectiveState: 'OPEN', options: [{ optionId: otherId, label: '木构风格', position: 1 }] }], nextCursor: null } } })
  })
}

test('member opens a generated server space with scoped content, copy and on-demand detail panels', async ({ page, context }, testInfo) => {
  await entrance(page, 'MEMBER')
  await readPresentation(page)
  await scopedContent(page)
  await context.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: host })
  const deferred: string[] = []
  const observed = /\/api\/v1\/minecraft\/(?:activity\/(online|history|participation)|playtime\/(leaderboard))(?:\?|$)/
  await page.route(observed, (route) => {
    const url = new URL(route.request().url())
    const endpoint = url.pathname.split('/').at(-1)!
    deferred.push(endpoint)
    expect(url.searchParams.get('serverId')).toBe(serverId)
    const data = endpoint === 'online' ? { status: 'COMPLETE', observedAt: at, items: [{ gameName: 'GuildBuilder', displayName: '工坊成员', profileId: principalId, relationship: 'MEMBER', hasAvatar: false }], nextCursor: null }
      : endpoint === 'history' ? { points: [] }
        : endpoint === 'participation' ? { today: 2, week: 5, month: 9, participants: 20, seconds: 36000 }
          : { items: [{ rank: 1, displayName: '榜首玩家', seconds: 36000 }], nextCursor: null }
    return route.fulfill({ json: { data } })
  })
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: previewFixture() }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: acceptanceFixture() } }))

  await page.setViewportSize({ width: 1440, height: 1000 })
  expect((await page.goto(space))?.status()).toBe(200)
  await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible()
  await expect(page.getByText(literal, { exact: true })).toBeVisible()
  await expect(page.locator('img[src=x]')).toHaveCount(0)
  await expect(page.getByRole('link', { name: '工程建设规范更新' })).toHaveAttribute('href', `/announcements?id=${contentId}`)
  await expect(page.getByRole('link', { name: '主城风格征集' })).toHaveAttribute('href', `/polls?poll=${contentId}`)
  await expect(page.getByText('本服务器已记录时长').locator('..')).toContainText('1 小时')
  await expect(page.getByText('不要显示的另一台服务器')).toHaveCount(0)
  const online = page.getByRole('button', { name: /查看在线名单（4 人 · 6 个角色）/ })
  await expect(online).toBeVisible()
  expect(deferred).toEqual([])
  await page.getByRole('button', { name: '复制地址' }).click()
  await expect(page.getByText('连接地址已复制。')).toBeVisible()
  expect(await page.evaluate(() => navigator.clipboard.readText())).toBe(presentation.connectionAddress)
  await page.screenshot({ path: testInfo.outputPath('server-space-desktop.png'), fullPage: true })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('server-space-mobile.png'), fullPage: true })

  await online.focus()
  await page.keyboard.press('Enter')
  const dialog = page.getByRole('dialog', { name: /在线名单/ })
  await expect(dialog.getByRole('link', { name: '工坊成员' })).toHaveAttribute('href', `/profiles/${principalId}`)
  await expect(dialog.getByText('游戏角色：GuildBuilder')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(online).toBeFocused()
  const tabs = page.getByRole('navigation', { name: '服务器空间分区' })
  await tabs.getByRole('link', { name: '公告', exact: true }).click()
  await expect(page.getByRole('link', { name: '本服公告详情入口' })).toHaveAttribute('href', `/servers/${serverId}?tab=announcements&id=${contentId}`)
  await tabs.getByRole('link', { name: '投票', exact: true }).click()
  await expect(page.getByRole('link', { name: '本服投票历史入口' })).toHaveAttribute('href', `/servers/${serverId}?tab=polls&poll=${contentId}`)
  await tabs.getByRole('link', { name: '活动统计' }).click()
  await expect(page.getByText('今日参与').locator('..')).toContainText('2 人')
  await expect(page.getByRole('heading', { name: '在线历史' })).toBeVisible()
  await tabs.getByRole('link', { name: '排行榜' }).click()
  await expect(page.getByRole('cell', { name: '榜首玩家' })).toBeVisible()
  await tabs.getByRole('link', { name: '服务器规则' }).click()
  await expect(page.getByText('禁止破坏他人建筑。', { exact: false })).toBeVisible()
  expect(deferred).toEqual(expect.arrayContaining(['online', 'history', 'participation', 'leaderboard']))
})

test('fixed server poll detail ignores a readable poll from another server before loading its child resources', async ({ page }) => {
  await entrance(page, 'MEMBER')
  await readPresentation(page)
  await scopedContent(page)
  let childReads = 0
  const poll = `**/api/v1/polls/${contentId}`
  await page.route(`${poll}/**`, route => {
    childReads++
    return route.abort()
  })
  await page.route(poll, route => route.fulfill({ headers: { ETag: `"${'a'.repeat(64)}"` }, json: { data: {
    poll: { pollId: contentId, scopeKind: 'SERVER', serverId: otherId, projectId: null, title: '另一服的投票', description: '', state: 'OPEN', archived: false, version: 3,
      privacy: 'PROTECTED', selectionMode: 'SINGLE_CHOICE', maxSelections: 1, abstention: false, resultVisibility: 'LIVE', outcomeType: 'SURVEY', quorum: null,
      ratioNumerator: null, ratioDenominator: null, visitorAdmission: false, visitorVoting: false, deadline: null, notifyEligible: false,
      cancellationReason: null, cancelledAt: null, cancelledBy: null, updatedAt: at },
    effectiveState: 'OPEN', options: [{ optionId: otherId, label: '木构风格', position: 1 }],
  } } }))
  await page.goto(`${space}?tab=polls`)
  await page.getByRole('link', { name: '本服投票历史入口' }).click()
  await expect(page).toHaveURL(`${space}?tab=polls&poll=${contentId}`)
  await expect(page.getByText('记录不存在或当前账号不可读取。', { exact: true })).toBeVisible()
  await expect(page.getByText('另一服的投票')).toHaveCount(0)
  expect(childReads).toBe(0)
  await page.getByRole('link', { name: '关闭详情' }).click()
  await expect(page).toHaveURL(`${space}?tab=polls`)
})

test('a qualified visitor sees only permitted people counts and cannot ask for roster, participation or ranking', async ({ page }) => {
  await entrance(page, 'VISITOR')
  await readPresentation(page, null)
  await scopedContent(page)
  await page.route('**/api/v1/minecraft/activity/history?*', route => {
    expect(new URL(route.request().url()).searchParams.get('serverId')).toBe(serverId)
    return route.fulfill({ json: { data: { points: [] } } })
  })
  const forbidden: string[] = []
  page.on('request', request => {
    if (/\/(?:online|participation|leaderboard)(?:\?|$)/.test(request.url())) forbidden.push(request.url())
  })
  await page.goto(`${space}?tab=ranking`)
  await expect(page.getByText('4 人', { exact: true })).toBeVisible()
  await expect(page.getByText('暂未配置玩家连接地址')).toBeVisible()
  await expect(page.getByRole('link', { name: '排行榜' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: /查看在线名单/ })).toHaveCount(0)
  await expect(page.getByText(/6 个角色|100 人/)).toHaveCount(0)
  await page.getByRole('link', { name: '活动统计' }).click()
  await expect(page.getByText('所选范围内没有可显示的采样记录。')).toBeVisible()
  expect(forbidden).toEqual([])
})

test('server space keeps online refresh manual and polls only the selected server history', async ({ page }) => {
  await entrance(page, 'VISITOR')
  await readPresentation(page)
  await page.clock.install()
  let overviewReads = 0
  const histories: (string | null)[] = []
  page.on('request', (request) => {
    const url = new URL(request.url())
    if (url.pathname.endsWith('/activity/overview')) overviewReads++
    if (url.pathname.endsWith('/activity/history')) histories.push(url.searchParams.get('serverId'))
  })
  await page.route('**/api/v1/minecraft/activity/history?*', route => route.fulfill({ json: { data: { points: [] } } }))
  await page.goto(`${space}?tab=activity`)
  await expect(page.getByText('4 人', { exact: true })).toBeVisible()
  await expect(page.getByText('所选范围内没有可显示的采样记录。')).toBeVisible()
  expect(histories).toEqual([serverId])
  const startingReads = overviewReads
  await page.clock.fastForward(15_000)
  expect(overviewReads).toBe(startingReads)
  const nextHistory = page.waitForResponse(response => new URL(response.url()).pathname.endsWith('/activity/history'))
  await page.clock.fastForward(285_000)
  await nextHistory
  expect(histories).toEqual([serverId, serverId])
  expect(overviewReads).toBe(startingReads)

  const nextOverview = page.waitForResponse(response => new URL(response.url()).pathname.endsWith('/activity/overview'))
  await page.getByRole('button', { name: '刷新当前在线', exact: true }).click()
  await nextOverview
  expect(overviewReads).toBe(startingReads + 1)
  await expect(page.getByText('不要显示的另一台服务器')).toHaveCount(0)
  await expect(page.getByRole('button', { name: /查看在线名单/ })).toHaveCount(0)
})

test('management requires fresh confirmation after field changes and submits explicit inheritance in order', async ({ page }) => {
  await entrance(page, 'MEMBER', true)
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: serverFixture() }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => route.fulfill({ json: { data: [] } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-server-presentation' } }))
  await page.route(`**/api/v1/servers/${serverId}/presentation`, route => {
    const request = route.request()
    expect(request.headers()['if-match']).toBe('"v0"')
    const expected = { connectionAddressOverride: null, displayFields: [{ label: '服务端', value: 'Fabric' }, { label: '版本', value: '1.21' }] }
    expect(request.postDataJSON()).toEqual({ ...expected, confirmed: true })
    return route.fulfill({ headers: { ETag: '"v1"' }, json: { ...serverFixture('1'), presentation: expected } })
  })
  await page.goto(`${host}/manage/servers`)
  await page.getByRole('button', { name: '读取服务器管理列表' }).click()
  await page.getByLabel('选择受管服务器').selectOption(serverId)
  await page.getByRole('button', { name: '明确读取服务器详情' }).click()
  await page.getByLabel('服务器配置操作').selectOption('PRESENTATION')
  const confirm = page.getByRole('checkbox', { name: /确认将所选操作/ })
  const override = page.getByRole('checkbox', { name: /指定独立的公开连接地址/ })
  await override.check()
  await expect(confirm).toBeDisabled()
  await page.getByLabel('玩家连接地址', { exact: true }).fill('https://private.example.net')
  await expect(confirm).toBeDisabled()
  await override.uncheck()
  for (const [index, field] of [{ label: '版本', value: '1.21' }, { label: '服务端', value: 'Fabric' }].entries()) {
    await page.getByRole('button', { name: '添加展示字段' }).click()
    const group = page.getByRole('group', { name: `展示字段 ${index + 1}` })
    await group.getByLabel('字段名称').fill(field.label)
    await group.getByLabel('字段内容').fill(field.value)
  }
  await confirm.check()
  await page.getByRole('button', { name: '上移展示字段 2' }).click()
  await expect(confirm).not.toBeChecked()
  await confirm.check()
  await page.getByRole('button', { name: '明确保存服务器配置' }).click()
  await expect(page.getByText(/服务器展示设置已保存/)).toBeVisible()
})
