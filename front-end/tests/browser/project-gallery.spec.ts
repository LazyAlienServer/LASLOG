import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, holdReply, newLoginRef } from '../fixtures/browser-login'
import { principalId } from '../fixtures/servers'

const ids = [
  '019a0000-0000-7000-8000-000000000103',
  '019a0000-0000-7000-8000-000000000102',
  '019a0000-0000-7000-8000-000000000101',
] as const
const proposal = '019a0000-0000-7000-8000-000000000104'
const now = '2026-11-14T12:00:00Z'
const rows = [
  { projectId: ids[0], name: '主城重建计划', summary: '完善中央车站、道路与公共设施，保留有历史价值的街区。', projectType: 'ENGINEERING', businessStatus: 'IN_PROGRESS' },
  { projectId: ids[1], name: '社区文献馆', summary: '收集社区作品和建设记录，整理每一季的回顾。', projectType: 'LONG_TERM', businessStatus: 'PREPARING' },
  { projectId: ids[2], name: '海港步道', summary: '连接灯塔与旧码头的步行路线。', projectType: 'ENGINEERING', businessStatus: 'PAUSED' },
].map(row => ({ ...row, createdAt: now, visibility: 'MEMBER_VISIBLE', lifecycle: 'ACTIVE' }))
const primary = {
  projectId: ids[0], projectType: 'ENGINEERING', lastActivity: now,
  primary: { stageId: '019a0000-0000-7000-8000-000000000111', title: '施工筹备', completedAt: null, tasks: { total: 4, completed: 3, percent: 75 } },
  engineeringTasks: { total: 8, completed: 5, percent: 63 }, overallPercent: 63,
}
const old = { ...rows[2], name: '旧灯塔测绘', businessStatus: 'COMPLETED', lifecycle: 'ARCHIVED' }
const scopes = { mine: '我的项目', discover: '项目广场', archived: '已归档', invitations: '邀请' } as const
const project = `/projects/${ids[0]}`
const api = `/api/v1${project}`
const empty = { data: { items: [], nextCursor: null } }
const pages = 'gallery_opaque_page_2'

function view(page: Page, key: keyof typeof scopes) {
  return page.getByRole('navigation', { name: '项目目录视图' }).getByRole('link', { name: scopes[key], exact: true })
}
function tab(page: Page, name: string) {
  return page.getByRole('navigation', { name: '项目详情导航' }).getByRole('link', { name, exact: true })
}

test('opens authorized cards without extra clicks; unsafe list state never reaches browser history or storage', async ({ page }, testInfo) => {
  await browserLoginFixture(page)
  const requested: URLSearchParams[] = []
  const delayed = holdReply()
  const seen = holdReply()
  let brokenCursor = false
  const progressRequests: string[] = []
  page.on('request', (request) => {
    const path = new URL(request.url()).pathname
    if (path.startsWith('/api/v1/projects/') && path.includes('/progress')) progressRequests.push(path)
  })
  await page.route('**/api/v1/projects?*', async (route) => {
    const query = new URL(route.request().url()).searchParams
    requested.push(query)
    let items = query.get('lifecycle') === 'ARCHIVED' ? [old] : rows
    let nextCursor: string | null = null
    const keyword = query.get('q')
    if (keyword === '迟到的关键词') { seen.release(); await delayed.wait; items = [{ ...rows[0]!, name: '必须丢弃的旧响应' }] }
    else if (keyword === '车站') {
      if (query.get('cursor') === pages && brokenCursor) return route.fulfill({ status: 400, json: { error: { code: 'INVALID_REQUEST' } } })
      if (query.get('cursor') === pages) items = [rows[1]!]
      else { items = [rows[0]!]; nextCursor = pages }
    }
    const type = query.get('projectType')
    if (type) items = items.filter(row => row.projectType === type)
    return route.fulfill({ json: { data: { items: items.map(row => row.projectId === ids[0] && query.get('relationship') === 'MINE'
      ? { ...row, progress: primary }
      : row), nextCursor } } })
  })
  let invitationReads = 0
  await page.route('**/api/v1/me/project-invitations?*', (route) => {
    invitationReads++
    return route.fulfill({ json: empty })
  })
  await page.goto('/projects')
  await expect(page.getByRole('heading', { name: '主城重建计划' })).toBeVisible()
  expect(requested[0]?.get('relationship')).toBe('MINE')
  expect(requested[0]?.get('lifecycle')).toBe('ACTIVE')
  await expect(view(page, 'mine')).toHaveAttribute('aria-current', 'page')
  await expect(view(page, 'discover')).not.toHaveAttribute('aria-current', 'page')
  await expect(page.getByText(ids[0])).toHaveCount(0)
  await expect(page.getByText('IN_PROGRESS', { exact: true })).toHaveCount(0)
  await expect(page.getByText('主要阶段：施工筹备 · 3/4 项完成')).toBeVisible()
  await expect(page.getByText('项目进度：63% · 5/8 项完成')).toBeVisible()
  expect(progressRequests).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('project-gallery-desktop.png'), fullPage: true })

  const search = page.getByRole('searchbox', { name: '搜索项目' })
  await search.fill('车站')
  await search.press('Enter')
  await page.getByRole('button', { name: '下一页', exact: true }).click()
  await expect(page.getByRole('heading', { name: '社区文献馆' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '我的项目' })).toBeFocused()
  expect(new URL(page.url()).search).toBe('')
  expect(requested.at(-1)?.get('cursor')).toBe(pages)
  expect(requested.at(-1)?.get('q')).toBe('车站')
  await view(page, 'archived').click()
  await expect(page.getByRole('heading', { name: '旧灯塔测绘' })).toBeVisible()
  await expect(search).toHaveValue('')
  await page.getByLabel('项目关系').selectOption('MINE')
  await expect.poll(() => requested.at(-1)?.get('relationship')).toBe('MINE')
  await view(page, 'mine').click()
  await expect(page.getByRole('heading', { name: '社区文献馆' })).toBeVisible()
  await expect(page.getByText('第 2 页', { exact: true })).toBeVisible()
  await expect(search).toHaveValue('车站')
  await page.getByRole('button', { name: '上一页', exact: true }).click()
  brokenCursor = true
  await page.getByRole('button', { name: '下一页', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('续页已过期')
  await expect(page.getByRole('heading', { name: '主城重建计划' })).toHaveCount(0)
  await page.getByRole('button', { name: '从第一页重读' }).click()
  await expect(page.getByRole('heading', { name: '主城重建计划' })).toBeVisible()
  await search.fill('迟到的关键词')
  await search.press('Enter')
  await seen.wait
  await view(page, 'invitations').click()
  await expect(page.getByText('还没有可查看的项目邀请。')).toBeVisible()
  expect(invitationReads).toBe(1)
  const late = page.waitForResponse(response => new URL(response.url()).searchParams.get('q') === '迟到的关键词')
  delayed.release()
  await late
  await expect(page.getByText('必须丢弃的旧响应')).toHaveCount(0)
  expect(new URL(page.url()).search).toBe('?view=invitations')

  await view(page, 'discover').click()
  await expect(page.getByRole('heading', { name: '主城重建计划' })).toBeVisible()
  await page.setViewportSize({ width: 375, height: 812 })
  await page.getByRole('button', { name: '列表', exact: true }).press('Enter')
  await expect(page.getByRole('button', { name: '列表', exact: true })).toHaveAttribute('aria-pressed', 'true')
  await page.reload()
  await expect(page.getByRole('button', { name: '列表', exact: true })).toHaveAttribute('aria-pressed', 'true')
  await expect(page.getByRole('heading', { name: '社区文献馆' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  expect(await page.evaluate(() => Object.entries(localStorage).filter(([key]) => key.startsWith('laslog.project-gallery')))).toEqual([['laslog.project-gallery.layout', 'list']])
  await page.screenshot({ path: testInfo.outputPath('project-gallery-mobile.png'), fullPage: true })
  const create = page.getByRole('button', { name: /新建项目/ })
  await create.press('Enter')
  await expect(page.getByRole('dialog', { name: '新建项目' })).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(create).toBeFocused()
})

async function detailFixture(page: Page, owner: boolean) {
  await browserLoginFixture(page)
  const paths: URL[] = []
  const { name, summary, projectType, businessStatus } = rows[0]!
  await page.route(`**${api}`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: { data: {
    projectId: ids[0], name, summary, projectType, businessStatus, revision: '3',
  } } }))
  await page.route(`**${api}/authority`, route => route.fulfill({ json: { data: {
    projectId: ids[0], relationship: owner ? 'OWNER' : 'READER', managementVersion: '3', ownerSetVersion: '1', readable: true, mutable: true,
    owner, memberManage: owner, profileUpdate: owner, platformReview: false, classificationAvailable: false, businessStatusManage: owner,
  } } }))
  await page.route('**/api/v1/me/authorization/explain', route => route.fulfill({ json: { data: {
    capability: 'project.work.create', decision: 'DENIED', evaluatedPath: 'PROJECT_WORK', recheckAt: '2027-01-01T00:00:00Z',
  } } }))
  for (const path of ['works/catalogue', 'announcements/browse', 'polls/browse', 'me/pending-decisions']) {
    await page.route(`**/api/v1/${path}?*`, route => {
      paths.push(new URL(route.request().url()))
      return route.fulfill({ json: path.endsWith('/browse') ? { data: { items: [], total: 0 } } : empty })
    })
  }
  return paths
}

test('detail tabs retain the header and use only exact project scopes; history and keyboard restore the tab', async ({ page }, testInfo) => {
  const reads = await detailFixture(page, false)
  let forbiddenReads = 0
  await page.route(url => /^\/api\/v1\/projects\/[^/]+\/(members|owner-proposals|classification|governance)/.test(url.pathname), route => {
    forbiddenReads++
    return route.abort()
  })
  await page.goto(project)
  await expect(page.getByRole('heading', { name: '主城重建计划' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '项目介绍' })).toBeVisible()
  expect(reads).toHaveLength(0)
  await expect(tab(page, '设置')).toHaveCount(0)
  await expect(page.getByText(ids[0])).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('project-detail-desktop.png'), fullPage: true })

  await tab(page, '作品').press('Enter')
  await expect(page.getByText('此范围暂无可查看的作品。')).toBeVisible()
  expect(reads.at(-1)?.pathname).toBe('/api/v1/works/catalogue')
  expect(reads.at(-1)?.searchParams.get('project')).toBe(ids[0])
  expect(reads.at(-1)?.searchParams.get('state')).toBe('PUBLISHED')
  expect(reads.at(-1)?.searchParams.get('relationship')).toBe('READABLE')
  await tab(page, '公告').click()
  await expect(page.getByText('暂无符合条件的公告。')).toBeVisible()
  expect(reads.at(-1)?.pathname).toBe('/api/v1/announcements/browse')
  expect(reads.at(-1)?.searchParams.get('scopeKind')).toBe('PROJECT')
  expect(reads.at(-1)?.searchParams.get('scopeId')).toBe(ids[0])
  await tab(page, '投票').click()
  await expect(page.getByText('暂无符合条件的投票。')).toBeVisible()
  expect(reads.at(-1)?.pathname).toBe('/api/v1/polls/browse')
  expect(reads.at(-1)?.searchParams.get('scopeKind')).toBe('PROJECT')
  expect(reads.at(-1)?.searchParams.get('scopeId')).toBe(ids[0])
  expect(reads.some(request => request.pathname.endsWith('/pending-decisions'))).toBe(false)
  await expect(page.getByRole('button', { name: /新建草稿/ })).toHaveCount(0)
  await expect(page.getByRole('heading', { name: '主城重建计划' })).toBeVisible()
  await page.goBack()
  await expect(tab(page, '公告')).toHaveAttribute('aria-current', 'page')
  await page.reload()
  await expect(tab(page, '公告')).toHaveAttribute('aria-current', 'page')
  await page.setViewportSize({ width: 375, height: 812 })
  await page.getByRole('link', { name: '概览', exact: true }).click()
  await expect(page.getByRole('heading', { name: '项目介绍' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('project-detail-mobile.png'), fullPage: true })
  await page.goto(`${project}?proposal=${proposal}`)
  await expect(page.getByRole('alert')).toContainText('当前账号不能查看此负责人提案')
  expect(forbiddenReads).toBe(0)
})

test('formal project readers open the lazy roster and drill into only readable credited works', async ({ page }) => {
  await detailFixture(page, false)
  let rosterReads = 0
  await page.route(`**${api}/collaboration-roster?*`, route => {
    rosterReads++
    return route.fulfill({ json: { data: {
      projectId: ids[0], counts: { total: 1, owners: 1, administrators: 0, members: 0 }, nextCursor: null,
      items: [{ principalId, displayName: '当前负责人', handle: 'project-owner', role: 'OWNER', joinedAt: now,
        hasAvatar: false, assignedTasks: null, completedTasks: null, creditedWorks: 2 }],
    } } })
  })
  await page.goto(project)
  await expect(tab(page, '成员')).toBeVisible()
  expect(rosterReads).toBe(0)
  await tab(page, '成员').click()
  await expect(page.getByRole('link', { name: '当前负责人', exact: true })).toBeVisible()
  await expect(page.getByText('负责中', { exact: true })).toHaveCount(0)
  await expect(page.getByText('已完成', { exact: true })).toHaveCount(0)
  const query = page.waitForRequest(request => {
    const url = new URL(request.url())
    return url.pathname === '/api/v1/works/catalogue' && url.searchParams.get('person') === principalId
  })
  await page.getByRole('link', { name: '当前负责人参与作品 2 项' }).click()
  const params = new URL((await query).url()).searchParams
  expect(params.get('project')).toBe(ids[0])
  expect(params.get('state')).toBe('PUBLISHED')
  expect(params.get('relationship') ?? 'READABLE').toBe('READABLE')
  await tab(page, '概览').click()
  await expect(page).toHaveURL(url => url.pathname === project && !url.searchParams.has('person'))
})

test('a scoped poll opens in place and a foreign poll never mounts its detail on the project route', async ({ page }) => {
  await detailFixture(page, false)
  const pollId = ids[1]!, foreignId = ids[2]!
  const poll = {
    pollId, scopeKind: 'PROJECT', projectId: ids[0], serverId: null, title: '项目选址投票', description: '仅当前项目的选项',
    state: 'OPEN', archived: false, version: 3, privacy: 'PROTECTED', selectionMode: 'SINGLE_CHOICE', maxSelections: 1,
    abstention: false, resultVisibility: 'AFTER_CLOSE', outcomeType: 'SURVEY', quorum: null, ratioNumerator: null, ratioDenominator: null,
    visitorAdmission: false, visitorVoting: false, deadline: null, notifyEligible: false, cancellationReason: null, cancelledAt: null, cancelledBy: null,
    updatedAt: '2027-01-01T00:00:00Z',
  }
  const row = { poll, effectiveState: poll.state, options: [{ optionId: ids[0], label: '东岸', position: 1 }] }
  const headers = { ETag: `"${'c'.repeat(64)}"` }
  await page.route('**/api/v1/polls/browse?*', route => {
    const params = new URL(route.request().url()).searchParams
    expect([params.get('scopeKind'), params.get('scopeId')]).toEqual(['PROJECT', ids[0]])
    return route.fulfill({ json: { data: { total: 1, items: [{
      id: pollId, scopeKind: 'PROJECT', scopeId: ids[0], scopeName: '主城重建计划',
      title: poll.title, state: poll.state, archived: false, updatedAt: poll.updatedAt,
    }] } } })
  })
  await page.route(`**/api/v1/polls/${pollId}`, route => route.fulfill({ headers, json: { data: row } }))
  await page.route(`**/api/v1/polls/${foreignId}`, route => route.fulfill({ headers, json: {
    data: { ...row, poll: { ...poll, pollId: foreignId, projectId: ids[2], title: '其他项目的投票', description: '其他项目的选项' } },
  } }))
  const foreignReads: string[] = []
  await page.route(`**/api/v1/polls/${foreignId}/**`, route => { foreignReads.push(route.request().url()); return route.abort() })
  await page.goto(`${project}?tab=polls`)
  await page.getByRole('link', { name: poll.title }).click()
  await expect(page).toHaveURL(`${project}?tab=polls&poll=${pollId}`)
  await expect(page.getByText(poll.description, { exact: true })).toBeVisible()
  await page.goBack()
  await expect(page).toHaveURL(`${project}?tab=polls`)
  await expect(page.getByText(poll.description, { exact: true })).toHaveCount(0)
  await page.goto(`${project}?tab=polls&poll=${foreignId}`)
  await expect(page.getByText('记录不存在或当前账号不可读取。')).toBeVisible()
  await expect(page.getByText('其他项目的选项')).toHaveCount(0)
  expect(foreignReads).toEqual([])
})

test('authorized proposal deep link reads the exact proposal without exposing governance roster or unverified controls', async ({ page }) => {
  await detailFixture(page, true)
  let governanceReads = 0
  await page.route(`**${api}/governance`, route => {
    governanceReads++
    return route.fulfill({ headers: { ETag: '"v3"' }, json: { data: { projectId: ids[0], managementVersion: '3', ownerSetVersion: '1', lifecycle: 'ACTIVE', visibility: 'MEMBER_VISIBLE', visitorAdmission: false, archiveReason: null, suspension: { imposed: false, until: null } } } })
  })
  await page.route(`**${api}/owner-proposals/${proposal}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: { data: {
    proposal: { proposalId: proposal, projectId: ids[0], proposerId: principalId, candidatePrincipalId: ids[1], ownerSetVersion: '1', state: 'PENDING', revision: '1', createdAt: now, endedAt: null }, responses: [],
  } } }))
  const preview = page.waitForResponse(response => response.url().endsWith(`${api}/owner-proposals/${proposal}`))
  await page.goto(`${project}?proposal=${proposal}`)
  expect((await preview).status()).toBe(200)
  await expect(page.getByText('待负责人回应', { exact: true })).toBeVisible()
  await expect(page.getByText(proposal)).toHaveCount(0)
  await expect(page.getByRole('button', { name: /选择本人同意/ })).toHaveCount(0)
  expect(governanceReads).toBe(0)
  await page.getByRole('link', { name: '前往治理核对提案' }).click()
  await expect(page).toHaveURL(`/manage/projects?project=${ids[0]}&proposal=${proposal}`)
  await expect(page.getByRole('button', { name: '选择本人同意提案' })).toBeVisible()
  expect(governanceReads).toBe(1)
})

test('invitation paging is private and gallery inspection only discloses the authorized brief', async ({ page }) => {
  await page.clock.setFixedTime(new Date(now))
  await browserLoginFixture(page)
  const expiresAt = new Date(Date.parse(now) + 7 * 86_400_000).toISOString()
  const first = { invitationId: ids[0], projectId: ids[1], principalId, issuerId: ids[2], state: 'PENDING', issuedAt: now, expiresAt, revision: '1', endedAt: null }
  const second = { ...first, invitationId: ids[2] }
  const continuation = 'private_invitation_page'
  const invitationQueries: (string | null)[] = []
  let profileReads = 0
  await page.route('**/api/v1/projects?*', route => route.fulfill({ json: empty }))
  await page.route('**/api/v1/me/project-invitations?*', route => {
    const token = new URL(route.request().url()).searchParams.get('cursor')
    invitationQueries.push(token)
    return route.fulfill({ json: { data: { items: [token === continuation ? second : first], nextCursor: token === continuation ? null : continuation } } })
  })
  await page.route(`**/api/v1/me/project-invitations/${second.invitationId}`, route => route.fulfill({ json: { data: second } }))
  await page.route(`**/api/v1/me/project-invitations/${second.invitationId}/brief`, route => route.fulfill({ json: { data: {
    invitationId: second.invitationId, projectId: second.projectId, invitationRevision: second.revision,
    issuedAt: second.issuedAt, expiresAt: second.expiresAt, name: '受邀可见项目', projectType: null,
    businessStatus: null, summary: '仅向当前受邀者显示', memberCount: 1, owners: [], moreOwners: false, inviter: null,
  } } }))
  await page.route(`**/api/v1/projects/${first.projectId}`, route => {
    profileReads++
    return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.goto('/projects?view=invitations')
  await page.getByRole('button', { name: '下一页', exact: true }).click()
  await expect(page.getByRole('button', { name: '第一页', exact: true })).toBeVisible()
  expect(profileReads).toBe(0)
  await view(page, 'mine').click()
  await expect(page.getByRole('heading', { name: '还没有参与的项目' })).toBeVisible()
  await view(page, 'invitations').click()
  await page.getByRole('button', { name: '查看邀请', exact: true }).click()
  await expect(page.getByRole('heading', { name: '受邀可见项目', exact: true })).toBeVisible()
  await expect(page.getByText('仅向当前受邀者显示', { exact: true })).toBeVisible()
  await expect(page.getByText(first.projectId, { exact: true })).toHaveCount(0)
  await expect(page.getByText(second.invitationId, { exact: true })).not.toBeVisible()
  expect(invitationQueries).toEqual([null, continuation, continuation])
  expect(profileReads).toBe(1)
  expect(new URL(page.url()).search).toBe('?view=invitations')
})

test('query navigation awaits authentication and discards a replaced login’s search and pending results', async ({ page }) => {
  const login = await browserLoginFixture(page)
  const oldRead = holdReply(), oldStarted = holdReply()
  const queries: string[] = []
  await page.route('**/api/v1/projects?*', async route => {
    const query = new URL(route.request().url()).searchParams
    queries.push(query.get('relationship') ?? '')
    if (query.get('q') === '仅原登录关键词') {
      oldStarted.release()
      await oldRead.wait
      return route.fulfill({ json: { data: { items: [{ ...rows[0]!, name: '原登录迟到结果' }], nextCursor: null } } })
    }
    return route.fulfill({ json: empty })
  })
  await page.goto('/projects')
  const searchbox = page.getByRole('searchbox', { name: '搜索项目' })
  await searchbox.fill('仅原登录关键词')
  await searchbox.press('Enter')
  await oldStarted.wait
  const auth = holdReply(), proof = holdReply()
  login.authReply = auth.wait
  login.inventoryReply = proof.wait
  const checked = page.waitForRequest(request => new URL(request.url()).pathname === '/api/auth/session')
  const checkingLogin = page.waitForRequest(request => new URL(request.url()).pathname === '/api/v1/me/browser-sessions')
  const navigation = view(page, 'discover').click()
  await checked
  expect(new URL(page.url()).search).toBe('')
  expect(queries).not.toContain('READABLE')
  login.reference = newLoginRef
  auth.release()
  await checkingLogin
  expect(new URL(page.url()).search).toBe('')
  expect(queries).not.toContain('READABLE')
  proof.release()
  await navigation
  await expect(page).toHaveURL('/projects?view=discover')
  await expect(page.getByRole('heading', { name: '没有可发现的项目' })).toBeVisible()
  const late = page.waitForResponse(response => new URL(response.url()).searchParams.get('q') === '仅原登录关键词')
  oldRead.release()
  await late
  await view(page, 'mine').click()
  await expect(searchbox).toHaveValue('')
  await expect(page.getByText('原登录迟到结果')).toHaveCount(0)
  await expect(page.getByRole('heading', { name: '还没有参与的项目' })).toBeVisible()
  const reads = queries.length
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: false, user: null } }))
  await view(page, 'archived').click()
  await expect(page).toHaveURL(url => url.pathname === '/login' && url.searchParams.get('returnTo') === '/projects')
  await expect(searchbox).toHaveCount(0)
  expect(queries).toHaveLength(reads)
})

test('a same-project tab change discards held content when current project authority is reduced', async ({ page }) => {
  await detailFixture(page, true)
  const held = holdReply(), started = holdReply()
  await page.route('**/api/v1/works/catalogue?*', async (route) => {
    started.release()
    await held.wait
    await route.fulfill({ json: { data: { items: [{
      workId: ids[1], ownerType: 'PROJECT', projectName: rows[0]!.name, title: '已撤销范围的旧作品',
      summary: null, state: 'PUBLISHED', firstPublishedAt: now, updatedAt: now, coverFileId: null,
      authors: [], authorCount: 0, tags: [],
    }], nextCursor: null } } }).catch(() => {}) // The authorized old read is canceled when its panel closes.
  })
  await page.goto(project)
  await tab(page, '作品').click()
  await started.wait
  const canceled = page.waitForEvent('requestfailed', request => new URL(request.url()).pathname === '/api/v1/works/catalogue')
  await page.route(`**${api}/authority`, route => route.fulfill({ json: { data: {
    projectId: ids[0], relationship: 'READER', managementVersion: '3', ownerSetVersion: '1', readable: true, mutable: true,
    owner: false, memberManage: false, profileUpdate: false, platformReview: false, classificationAvailable: false, businessStatusManage: false,
  } } }))
  await tab(page, '设置').click()
  await expect(page.getByText('当前账号没有项目设置权限。')).toBeVisible()
  await expect(tab(page, '设置')).toHaveCount(0)
  await expect(page.getByRole('button', { name: '更改业务状态' })).toHaveCount(0)
  expect((await canceled).failure()?.errorText).toContain('ERR_ABORTED')
  held.release()
  await expect(page.getByRole('heading', { name: '主城重建计划', exact: true })).toBeVisible()
  await expect(page.getByText('当前账号没有项目设置权限。')).toBeVisible()
  await expect(page.getByRole('heading', { name: '项目作品', exact: true })).toHaveCount(0)
  await expect(page.getByText('已撤销范围的旧作品')).toHaveCount(0)
})

test('revocation during profile and authority verification clears the retained project header', async ({ page }) => {
  const reads = await detailFixture(page, true)
  await page.goto(project)
  await expect(tab(page, '设置')).toBeVisible()
  const held = holdReply(), started = holdReply()
  await page.route(`**${api}/authority`, async route => {
    started.release()
    await held.wait
    return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await tab(page, '作品').click()
  await started.wait
  await expect(page.getByRole('status').filter({ hasText: '正在核对项目访问范围…' })).toBeVisible()
  expect(reads).toHaveLength(0)
  held.release()
  await expect(page.getByRole('alert')).toContainText('项目当前不可访问')
  await expect(page.getByRole('heading', { name: '主城重建计划', exact: true })).toHaveCount(0)
  await expect(tab(page, '设置')).toHaveCount(0)
  expect(reads).toHaveLength(0)
})

test('a late authorized profile cannot overwrite a different denied project route', async ({ page }) => {
  await detailFixture(page, false)
  const held = holdReply(), started = holdReply()
  await page.route(`**/api/v1/projects/${ids[1]}`, async route => {
    started.release()
    await held.wait
    return route.fulfill({ headers: { ETag: '"v3"' }, json: { data: { projectId: ids[1], revision: '3', name: '迟到的项目资料', summary: null } } })
  })
  await page.route(`**/api/v1/projects/${ids[2]}`, route => route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } }))
  await page.route('**/api/v1/projects?*', route => route.fulfill({ json: { data: { items: rows.slice(1), nextCursor: null } } }))
  await page.goto('/projects')
  await page.getByRole('link', { name: /海港步道/ }).click()
  await expect(page.getByRole('alert')).toContainText('项目当前不可访问')
  await page.getByRole('link', { name: '返回项目' }).click()
  await page.getByRole('link', { name: /社区文献馆/ }).click()
  await started.wait
  await page.goBack()
  await page.getByRole('link', { name: /海港步道/ }).click()
  await expect(page.getByRole('alert')).toContainText('项目当前不可访问')
  const late = page.waitForResponse(response => response.url().endsWith(`/api/v1/projects/${ids[1]}`))
  held.release()
  await late
  await expect(page.getByText('迟到的项目资料')).toHaveCount(0)
})
