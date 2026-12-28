import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, newLoginRef } from '../fixtures/browser-login'
import { managedFixture, principalId, serverId } from '../fixtures/servers'

const at = '2026-10-05T12:30:00Z'
const projectId = '363e7556-5b51-4a7b-b823-bd4ae1205ee0'
const revisionId = 'ab0b256e-bc50-4255-a862-66d544d64733'
const staticOrigin = `http://127.0.0.1:${process.env.LASLOG_STATIC_TEST_PORT ?? process.env.LASLOG_BROWSER_TEST_STATIC_PORT ?? '18091'}`
const id = (i: number) => `00000000-0000-4000-8000-${i.toString().padStart(12, '0')}`

async function entry(page: Page, administrator: boolean, managed: 'SERVER' | 'PROJECT' | null = null) {
  const current = { principalId, administrator, relationship: 'MEMBER', revision: '0', initialization: { state: 'READY', missing: [] } }
  const login = await browserLoginFixture(page)
  login.otherAvailable = false
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: current } }))
  const empty = { status: 'EMPTY', items: [] }
  const authority = administrator ? 'PLATFORM' : managed
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ json: { data: { entry: current, sections: {
    PROFILE: empty, SERVERS: empty, PROJECTS: empty, WORKS: empty, IDENTITIES: empty, ANNOUNCEMENTS: empty,
    MANAGEMENT: authority ? { status: 'DATA', items: [{ id: principalId, title: authority }] } : empty,
  } } } }))
  return login
}

function notice(i: number, scopeKind: 'PLATFORM' | 'SERVER' | 'PROJECT', title: string) {
  return {
    id: id(i), scopeKind, scopeId: scopeKind === 'PROJECT' ? projectId : scopeKind === 'SERVER' ? serverId : null,
    scopeName: scopeKind === 'PROJECT' ? '红石交通项目' : scopeKind === 'SERVER' ? '琉璃生存服' : null,
    title, state: 'PUBLISHED', updatedAt: at, priority: 'IMPORTANT', pinPosition: null, confirmation: null,
  }
}

test.describe('公告中心手机操作', () => {
  test.use({ viewport: { width: 375, height: 812 }, hasTouch: true, isMobile: true, reducedMotion: 'reduce' })

  test('browses mixed scopes by default, moves focus across numbered pages and renders batched progress only for management', async ({ page }, info) => {
    await entry(page, false)
    const platform = notice(1, 'PLATFORM', '社区活动排期')
    const server = notice(2, 'SERVER', '服务器例行维护')
    const project = notice(3, 'PROJECT', '红石交通初版验收')
    const remainder = Array.from({ length: 18 }, (_, i) => notice(i + 4, 'PROJECT', `公开讨论 ${i + 1}`))
    const loaded: string[] = []
    let individualCounts = 0
    page.on('request', request => { if (request.url().includes('/acknowledgements/summary')) individualCounts++ })
    await page.route('**/api/v1/announcements/browse?*', route => {
      const query = new URL(route.request().url()).searchParams
      loaded.push([query.get('scopeKind') ?? 'ALL', query.get('scopeId') ?? '', query.get('q') ?? '', query.get('page')].join('/'))
      if (query.get('scopeId') === projectId) {
        expect(query.get('state')).toBe('PUBLISHED')
        expect(query.get('priority')).toBe('IMPORTANT')
      }
      const data = query.get('scopeId') === projectId ? { items: [project], total: 1 }
        : query.get('page') === '2' ? { items: [remainder.at(-1)], total: 21 }
          : { items: [platform, server, project, ...remainder.slice(0, -1)], total: 21 }
      return route.fulfill({ json: { data } })
    })
    await page.route('**/api/v1/announcements/manageable?*', route => route.fulfill({ json: { data: { items: [{ ...project, confirmation: { revisionId, eligible: 12, confirmed: 8, pending: 4 } }], total: 1 } } }))

    expect((await page.goto(`${staticOrigin}/announcements`))?.status()).toBe(200)
    const center = page.locator('.surface-card').filter({ has: page.getByRole('heading', { name: '公告中心' }) })
    await expect(center.getByRole('link', { name: platform.title })).toBeVisible()
    await expect(center.getByRole('link', { name: server.title })).toBeVisible()
    await expect(center.getByRole('link', { name: project.title })).toBeVisible()
    await expect(center.getByText(/应确认/)).toHaveCount(0)
    expect(loaded).toEqual(['ALL///1'])
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
    await page.screenshot({ path: info.outputPath('announcements-center-mobile.png') })

    await center.getByRole('button', { name: '下一页' }).focus()
    await page.keyboard.press('Enter')
    await expect(center.getByRole('group', { name: '公告结果分页' })).toBeFocused()
    await expect(center.getByText('共 21 条 · 第 2 / 2 页')).toBeVisible()
    await expect(center.getByRole('link', { name: '公开讨论 18' })).toBeVisible()
    await center.getByRole('combobox', { name: '作用域', exact: true }).selectOption('PROJECT')
    await center.getByLabel('项目标识（可留空）').fill(projectId)
    await center.getByRole('searchbox', { name: '标题' }).fill('红石')
    await center.getByRole('combobox', { name: '状态', exact: true }).selectOption('PUBLISHED')
    await center.getByRole('combobox', { name: '优先级', exact: true }).selectOption('IMPORTANT')
    await center.getByRole('button', { name: '应用筛选' }).tap()
    await expect(center.getByRole('link', { name: project.title })).toBeVisible()
    await expect(center.getByRole('link', { name: platform.title })).toHaveCount(0)
    expect(loaded.at(-1)).toBe(`PROJECT/${projectId}/红石/1`)

    await center.getByRole('button', { name: '我可管理' }).tap()
    await expect(center.getByText('当前修订：应确认 12 · 已确认 8 · 待确认 4')).toBeVisible()
    expect(individualCounts).toBe(0)
    await expect(page.getByLabel('创建范围')).toHaveValue('')
    await expect(page.getByRole('option', { name: '平台', exact: true })).toHaveCount(1)
  })
})

test('server manager retains sidebar, filter and page only for the exact browser login', async ({ page }, info) => {
  const login = await entry(page, false, 'SERVER')
  await page.setViewportSize({ width: 1366, height: 900 })
  const rows = Array.from({ length: 40 }, (_, i) => notice(i + 100, 'SERVER', `琉璃维护公告 ${i + 1}`))
  const target = rows[39]!
  let publicPickerReads = 0
  let managedReads = 0
  await page.route('**/api/v1/servers/available', route => {
    publicPickerReads++
    return route.fulfill({ json: { data: { items: [] } } })
  })
  await page.route('**/api/v1/servers', route => route.fulfill({ json: { data: managedFixture(false) } }))
  await page.route('**/api/v1/announcements/manageable?*', route => {
    managedReads++
    const query = new URL(route.request().url()).searchParams
    const page = Number(query.get('page'))
    if (managedReads === 2 || managedReads === 3) {
      expect(query.get('scopeId')).toBe(serverId)
      expect(query.get('state')).toBe('PUBLISHED')
      expect(query.get('priority')).toBe('IMPORTANT')
      expect(query.get('sort')).toBe('OLDEST')
      expect(query.get('q')).toBe('维护')
    }
    return route.fulfill({ json: { data: { total: rows.length, items: rows.slice((page - 1) * 20, page * 20) } } })
  })
  const detail = `**/api/v1/announcements/${target.id}`
  await page.route(detail, route => route.fulfill({ headers: { etag: `"${'b'.repeat(64)}"` }, json: { data: {
    announcementId: target.id, scopeKind: 'SERVER', scopeId: serverId, title: target.title, state: 'PUBLISHED', priority: 'IMPORTANT', pinPosition: null,
    revisionId, version: '1', body: '已批准的服务说明', updatedAt: at, expiresAt: null, withdrawnAt: null, withdrawalExplanation: null,
    requiresAck: false, visitorAdmission: false,
  } } }))
  await page.route(`${detail}/authority`, route => route.fulfill({ json: { data: { canManage: false } } }))
  await page.route(`${detail}/files`, route => route.fulfill({ json: { data: [] } }))

  await page.goto(`${staticOrigin}/manage/announcements`)
  const side = page.getByRole('complementary', { name: '管理空间导航' })
  await expect(side.getByRole('link', { name: '投票管理' })).toHaveAttribute('href', '/manage/polls')
  const filters = page.getByRole('search', { name: '筛选公告' })
  await filters.getByRole('combobox', { name: '作用域' }).selectOption('SERVER')
  await filters.getByRole('button', { name: '查找可选范围' }).click()
  await filters.getByRole('combobox', { name: '按名称选择' }).selectOption(serverId)
  expect(publicPickerReads).toBe(0)
  await filters.getByRole('searchbox', { name: '标题' }).fill('维护')
  await filters.getByRole('combobox', { name: '状态' }).selectOption('PUBLISHED')
  await filters.getByRole('combobox', { name: '优先级' }).selectOption('IMPORTANT')
  await filters.getByRole('combobox', { name: '排序' }).selectOption('OLDEST')
  await filters.getByRole('button', { name: '应用筛选' }).click()
  await expect.poll(() => managedReads).toBe(2)
  await page.getByRole('button', { name: '下一页' }).click()
  await expect(page.getByText('共 40 条 · 第 2 / 2 页')).toBeVisible()
  const link = page.getByRole('link', { name: target.title })
  await link.scrollIntoViewIfNeeded()
  const top = await page.evaluate(() => window.scrollY)
  expect(top).toBeGreaterThan(0)
  await link.click()
  await expect(page).toHaveURL(/\/manage\/announcements\?.*id=/)
  await expect(page.getByText('已批准的服务说明')).toBeVisible()
  await expect(side).toBeVisible()
  expect(new URL(page.url()).searchParams.get('page')).toBe('2')
  expect(new URL(page.url()).searchParams.has('scopeId')).toBe(false)
  expect(new URL(page.url()).searchParams.has('q')).toBe(false)
  await page.getByRole('link', { name: '关闭详情' }).click()
  await expect(page.getByText('共 40 条 · 第 2 / 2 页')).toBeVisible()
  await expect(filters.getByRole('searchbox', { name: '标题' })).toHaveValue('维护')
  await expect(filters.getByRole('combobox', { name: '按名称选择' })).toHaveValue(serverId)
  await expect.poll(async () => Math.abs((await page.evaluate(() => window.scrollY)) - top)).toBeLessThan(10)
  expect(managedReads).toBe(3)
  await page.evaluate(() => window.scrollTo({ top: 0, behavior: 'instant' }))
  await page.screenshot({ path: info.outputPath('bulletin-console-desktop.png') })

  login.reference = newLoginRef
  await link.click()
  await expect(filters.getByRole('searchbox', { name: '标题' })).toHaveValue('')
  await expect(filters.getByRole('textbox', { name: '服务器标识（可留空）' })).toHaveValue('')
  await expect.poll(() => managedReads).toBe(4)
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: false, user: null } }))
  await page.getByRole('link', { name: '关闭详情' }).click()
  await expect(page).toHaveURL(/\/login\?returnTo=/)
  await expect(filters).toHaveCount(0)
  expect(managedReads).toBe(4)
})

test('project-only managers use the business page and cannot fetch from the console route', async ({ page }) => {
  await entry(page, false, 'PROJECT')
  let reads = 0
  await page.route('**/api/v1/polls/manageable?*', route => {
    reads++
    return route.fulfill({ json: { data: { total: 1, items: [{
      id: id(500), scopeKind: 'PROJECT', scopeId: projectId, scopeName: '红石交通项目',
      title: '仅项目管理员可维护的投票草稿', state: 'DRAFT', archived: false, updatedAt: at,
    }] } } })
  })
  await page.goto(`${staticOrigin}/manage/polls?poll=${id(500)}`)
  await expect(page.getByRole('heading', { name: '当前账号没有此管理空间权限' })).toBeVisible()
  expect(reads).toBe(0)
  await page.getByRole('link', { name: '去投票中心' }).click()
  await expect(page).toHaveURL(/\/polls\?view=manage$/)
  await expect(page.getByRole('link', { name: '仅项目管理员可维护的投票草稿' })).toBeVisible()
  await expect(page.getByRole('complementary', { name: '管理空间导航' })).toHaveCount(0)
  expect(reads).toBe(1)
})

test('shows actual people and times only after an authorized current-revision roster read', async ({ page }) => {
  await entry(page, true)
  const item = notice(700, 'PLATFORM', '工坊安全规程')
  const path = `**/api/v1/announcements/${item.id}`
  let canManage = false
  let rosterReads = 0
  let summaryReads = 0
  await page.route('**/api/v1/announcements/browse?*', route => route.fulfill({ json: { data: { items: [item], total: 1 } } }))
  await page.route(path, route => route.fulfill({ headers: { etag: `"${'c'.repeat(64)}"` }, json: { data: {
    announcementId: item.id, scopeKind: item.scopeKind, scopeId: null, state: 'PUBLISHED', priority: 'IMPORTANT',
    revisionId, version: '2', title: item.title, body: '最新工作说明', pinPosition: null, updatedAt: at, expiresAt: null,
    withdrawnAt: null, withdrawalExplanation: null, requiresAck: true, visitorAdmission: false,
  } } }))
  await page.route(`${path}/authority`, route => route.fulfill({ json: { data: { canManage } } }))
  await page.route(`${path}/files*`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`${path}/draft`, route => route.fulfill({ json: { data: {
    announcementId: item.id, baseRevision: revisionId, title: '修正工坊安全规程', body: '待发布的更正', updatedAt: at,
  } } }))
  await page.route(`${path}/acknowledgements/self`, route => route.fulfill({ json: { data: { principalId, acknowledged: false, acknowledgedAt: null } } }))
  await page.route(`${path}/acknowledgements/summary`, route => {
    summaryReads++
    return route.fulfill({ json: { data: { revisionId, eligible: 2, confirmed: 1, pending: 1 } } })
  })
  await page.route(`${path}/acknowledgements?*`, route => {
    rosterReads++
    return route.fulfill({ json: { data: { items: [{
      principalId: id(701), handle: 'workshop_builder', displayName: '工坊营造者', hasAvatar: false, kind: 'MEMBER',
      acknowledged: true, acknowledgedAt: at,
    }], nextCursor: null } } })
  })

  await page.goto(`${staticOrigin}/announcements?id=${item.id}`)
  await expect(page.getByText('尚未确认当前修订。', { exact: false })).toBeVisible()
  await expect(page.getByRole('heading', { name: '当前受众确认名单' })).toHaveCount(0)
  expect(summaryReads).toBe(0)
  expect(rosterReads).toBe(0)

  canManage = true
  await page.getByRole('button', { name: '重新读取详情' }).click()
  const roster = page.getByRole('region', { name: '当前受众确认名单' })
  await expect(roster.getByText('2 人', { exact: true })).toBeVisible()
  expect(summaryReads).toBe(1)
  expect(rosterReads).toBe(0)
  await roster.getByRole('button', { name: '读取当前确认名单' }).click()
  const person = roster.getByRole('listitem').filter({ hasText: '工坊营造者' })
  await expect(person.locator('time')).toHaveAttribute('datetime', at)
  expect(rosterReads).toBe(1)

  await page.getByRole('combobox', { name: '操作', exact: true }).selectOption('CORRECT')
  const confirmation = page.getByRole('group', { name: '发布前核对' })
  await expect(confirmation.getByText(/修正工坊安全规程.*重要/)).toBeVisible()
  await expect(confirmation.getByText(/需确认此修订/)).toBeVisible()
  const publish = page.getByRole('button', { name: '发布更正修订' })
  await expect(publish).toBeDisabled()
  await page.getByRole('checkbox', { name: '我确认发布更正修订' }).check()
  await expect(publish).toBeEnabled()
})

test('a failed poll detail receives visible keyboard focus and returns it to the opener', async ({ page }) => {
  await entry(page, false)
  await page.setViewportSize({ width: 375, height: 812 })
  const poll = id(58)
  await page.route('**/api/v1/polls/browse?*', route => route.fulfill({ json: { data: { items: [{
    id: poll, title: '暂无法读取的投票', scopeKind: 'PLATFORM', scopeId: null, scopeName: null,
    state: 'OPEN', archived: false, updatedAt: at,
  }], total: 1 } } }))
  await page.route(`**/api/v1/polls/${poll}`, route => route.fulfill({
    status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } },
  }))
  await page.goto(`${staticOrigin}/polls`)
  const opener = page.getByRole('link', { name: '暂无法读取的投票' })
  await opener.press('Enter')
  const detail = page.getByRole('region', { name: '投票详情' })
  await expect(detail.getByRole('alert')).toContainText('记录不存在或当前账号不可读取')
  await expect(detail).toBeFocused()
  await expect(detail).toHaveCSS('outline-style', 'solid')
  await page.keyboard.press('Tab')
  const close = detail.getByRole('link', { name: '关闭详情' })
  await expect(close).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(opener).toBeFocused()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
})

test('a successful ballot replaces an in-flight pending-decision page', async ({ page }) => {
  await entry(page, false)
  const pollId = id(60), option = id(61)
  const base = `/api/v1/polls/${pollId}`
  const record = { poll: {
    pollId, scopeKind: 'PLATFORM', serverId: null, projectId: null, title: '待投票的社区决策', description: '', state: 'OPEN',
    archived: false, version: 1, privacy: 'PROTECTED', selectionMode: 'SINGLE_CHOICE', maxSelections: 1,
    abstention: false, resultVisibility: 'AFTER_CLOSE', outcomeType: 'DECISION', quorum: null,
    ratioNumerator: null, ratioDenominator: null, visitorAdmission: false, visitorVoting: false, deadline: null, notifyEligible: false,
    cancellationReason: null, cancelledAt: null, cancelledBy: null, updatedAt: at,
  }, effectiveState: 'OPEN', options: [{ optionId: option, label: 'APPROVE', position: 1 }, { optionId: id(62), label: 'REJECT', position: 2 }] }
  const started = Promise.withResolvers<undefined>(), release = Promise.withResolvers<undefined>()
  let voted = false
  await page.route('**/api/v1/polls/browse?*', route => route.fulfill({ json: { data: { items: [], total: 0 } } }))
  await page.route('**/api/v1/me/pending-decisions?*', async (route) => {
    const query = new URL(route.request().url()).searchParams
    if (query.has('cursor')) {
      started.resolve(undefined)
      await release.promise
      await route.fulfill({ json: { data: { items: [record], nextCursor: null } } }).catch(() => {})
      return
    }
    return route.fulfill({ json: { data: { items: voted ? [] : [record], nextCursor: voted ? null : 'later' } } })
  })
  await page.route(`**${base}`, route => route.fulfill({ headers: { ETag: `"${'a'.repeat(64)}"` }, json: { data: record } }))
  await page.route(`**${base}/authority`, route => route.fulfill({ json: { data: { canManage: false, canIntervene: false } } }))
  await page.route(`**${base}/files`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**${base}/results`, route => route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } }))
  await page.route(`**${base}/ballots/self`, route => voted
    ? route.fulfill({ json: { data: { ballotId: id(63), optionIds: [option], abstention: false, acceptedAt: at } } })
    : route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } }))
  await page.route(`**${base}/ballots`, (route) => {
    voted = true
    return route.fulfill({ json: { data: { operationId: id(64), pollId: null, action: 'POLL_BALLOT_SUBMITTED', outcome: 'SUCCEEDED', version: '1', acceptedAt: at } } })
  })
  await page.goto(`${staticOrigin}/polls`)
  await page.getByRole('button', { name: '读取待决策', exact: true }).click()
  await page.getByRole('link', { name: record.poll.title }).click()
  await page.getByRole('button', { name: '更多待决策' }).click()
  try {
    await started.promise
    await page.getByRole('radio', { name: '赞成' }).check()
    await page.getByRole('checkbox', { name: '确认提交本次选票。' }).check()
    await page.getByRole('button', { name: '提交选票', exact: true }).click()
    await expect(page.getByText('目前没有待决策。')).toBeVisible()
  } finally { release.resolve(undefined) }
  await expect(page.getByText('当前选票：赞成', { exact: false })).toBeVisible()
  await expect(page.getByRole('link', { name: record.poll.title })).toHaveCount(0)
})

test('shows multichoice participation percentages, keeps undisclosed totals and individual ballots off the result panel', async ({ page }, info) => {
  await entry(page, true)
  const hidden = id(40), open = id(41), first = id(42), second = id(43), decision = id(44), draft = id(45)
  let namedRequests = 0
  page.on('request', request => { if (request.url().includes('/ballots/named')) namedRequests++ })
  await page.route('**/api/v1/polls/browse?*', route => {
    const q = new URL(route.request().url()).searchParams
    expect(q.get('scopeKind')).toBeNull()
    return route.fulfill({ json: { data: { total: 3, items: [
      { id: open, title: '工坊风格征集', scopeKind: 'PLATFORM', scopeId: null, scopeName: null, state: 'CLOSED', archived: false, updatedAt: at },
      { id: hidden, title: '未披露的决策', scopeKind: 'PLATFORM', scopeId: null, scopeName: null, state: 'OPEN', archived: false, updatedAt: at },
      { id: decision, title: '已结束的决策', scopeKind: 'PLATFORM', scopeId: null, scopeName: null, state: 'CLOSED', archived: false, updatedAt: at },
    ] } } })
  })
  for (const [pollId, title, state, survey] of [[open, '工坊风格征集', 'CLOSED', true], [hidden, '未披露的决策', 'OPEN', false], [decision, '已结束的决策', 'CLOSED', false], [draft, '待开放的决策', 'DRAFT', false]] as const) {
    await page.route(`**/api/v1/polls/${pollId}`, route => route.fulfill({ headers: { etag: `"${'a'.repeat(64)}"` }, json: { data: {
      poll: { pollId, scopeKind: 'PLATFORM', serverId: null, projectId: null, title, description: '', state,
        archived: false, version: 3, privacy: 'NAMED', selectionMode: survey ? 'MULTIPLE_CHOICE' : 'SINGLE_CHOICE', maxSelections: survey ? 2 : 1,
        abstention: true, resultVisibility: 'AFTER_CLOSE', outcomeType: survey ? 'SURVEY' : 'DECISION', quorum: survey ? null : 3,
        ratioNumerator: null, ratioDenominator: null, visitorAdmission: false, visitorVoting: false, deadline: null, notifyEligible: false,
        cancellationReason: null, cancelledAt: null, cancelledBy: null, updatedAt: at }, effectiveState: state,
      options: [{ optionId: first, label: survey ? '木构' : 'APPROVE', position: 1 }, { optionId: second, label: survey ? '玻璃' : 'REJECT', position: 2 }],
    } } }))
    await page.route(`**/api/v1/polls/${pollId}/authority`, route => route.fulfill({ json: { data: { canManage: true, canIntervene: false } } }))
    await page.route(`**/api/v1/polls/${pollId}/ballots/self`, route => route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } }))
    await page.route(`**/api/v1/polls/${pollId}/files`, route => route.fulfill({ json: { data: [] } }))
    await page.route(`**/api/v1/polls/${pollId}/results`, route => state === 'CLOSED'
      ? route.fulfill({ json: { data: { participation: 2, options: [{ optionId: first, total: survey ? 2 : 1 }, { optionId: second, total: 1 }], conclusion: survey ? null : 'NO_QUORUM' } } })
      : route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } }))
  }
  await page.setViewportSize({ width: 1280, height: 850 })
  expect((await page.goto(`${staticOrigin}/polls`))?.status()).toBe(200)
  await expect(page.getByLabel('创建范围')).toHaveValue('PLATFORM')
  await page.getByRole('link', { name: '工坊风格征集' }).click()
  const results = page.locator('.surface-card').filter({ has: page.getByRole('heading', { name: '结果披露' }) })
  await expect(results.getByText('2 人 · 100%')).toBeVisible()
  await expect(results.getByText('1 人 · 50%')).toBeVisible()
  await expect(results.getByText('最终署名选票')).toHaveCount(0)
  await results.screenshot({ path: info.outputPath('poll-participation-results.png') })
  await page.getByRole('link', { name: '未披露的决策' }).click()
  await expect(results.getByText('服务未披露汇总结果。', { exact: false })).toBeVisible()
  await expect(results.getByText(/有效参与|选项与参与比例|法定人数|决策结论/)).toHaveCount(0)
  await expect(page.getByText(/法定人数|通过比例/)).toHaveCount(0)
  await page.getByRole('link', { name: '已结束的决策' }).click()
  await expect(results.getByText(/2 \/ 3 · 未达到/)).toBeVisible()
  await expect(results.getByText('决策结论：未达法定人数')).toBeVisible()
  expect(namedRequests).toBe(0)

  await page.goto(`${staticOrigin}/polls?poll=${draft}`)
  await page.getByRole('button', { name: '编辑草稿' }).click()
  const advanced = page.locator('details').filter({ hasText: '高级设置' })
  await expect(advanced).not.toHaveAttribute('open', '')
  await expect(advanced.getByLabel('法定人数（留空不设）')).toBeHidden()
  await page.getByRole('combobox', { name: '管理动作' }).selectOption('OPEN')
  const preview = page.getByRole('group', { name: '开放前核对' })
  await expect(preview.getByText(/待开放的决策.*2 个选项/)).toBeVisible()
  await expect(preview.getByText(/法定人数：3/)).toBeVisible()
  const execute = page.getByRole('button', { name: '执行管理动作' })
  await expect(execute).toBeDisabled()
  await page.getByRole('checkbox', { name: '确认按以上配置开放投票。' }).check()
  await expect(execute).toBeEnabled()
})
