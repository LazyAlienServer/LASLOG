import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, holdReply, newSubject, returnToTab } from '../fixtures/browser-login'

const viewer = 'd3254809-8807-48df-b3be-8b849d233bc1'
const principalId = 'aa254809-8807-48df-b3be-8b849d233bc7'
const member = { principalId, handle: 'visible-member', displayName: null, relationship: 'MEMBER', administrator: true, hasAvatar: false }
async function entered(page: Page, relationship: 'MEMBER' | 'VISITOR') {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: viewer, username: 'Viewer' } } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { principalId: viewer, relationship, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}

test('searches the community by handle, then discloses QQ only on eligible member detail', async ({ page }) => {
  await entered(page, 'MEMBER')
  let failed = true
  await page.route('**/api/v1/people?*', route => {
    const { searchParams } = new URL(route.request().url())
    if (searchParams.get('relationship') === 'MEMBER') {
      expect(searchParams.get('q')).toBe('@visible')
      if (failed) return route.fulfill({ status: 503, json: { error: { code: 'SSO_STATE_UNAVAILABLE' } } })
    }
    return route.fulfill({ json: { data: { items: [member], total: 1 } } })
  })
  await page.route(url => decodeURIComponent(url.pathname) === '/api/v1/profiles/@visible-member' || url.pathname === `/api/v1/profiles/${principalId}`, route => route.fulfill({ json: { data: { ...member, bio: '共同建设', qq: '123456789' } } }))
  await page.goto('/people')
  await page.getByLabel('按 @handle 或昵称搜索').fill('@visible')
  await page.getByLabel('平台关系').selectOption('MEMBER')
  await expect(page.getByRole('alert')).toHaveText('人员目录暂不可用，请稍后重试。')
  await expect(page.getByText('当前范围内无匹配人员。')).toHaveCount(0)
  failed = false
  await page.getByRole('button', { name: '重新读取' }).click()
  await expect(page.getByText('平台管理员', { exact: true })).toBeVisible()
  await expect(page.getByText('123456789')).toHaveCount(0)
  const profile = page.getByRole('link', { name: /^@visible-member/ })
  await expect(profile).toHaveAttribute('href', '/profiles/@visible-member')
  await profile.click()
  await expect(page).toHaveURL(/\/profiles\/@visible-member$/)
  await expect(page.getByText('QQ：123456789')).toBeVisible()
  await page.goto('/profiles/@visible-member')
  await expect(page.getByRole('heading', { name: '@visible-member', exact: true })).toBeVisible()
  await expect(page.getByText('共同建设', { exact: true })).toBeVisible()
})

test('foreground visits send only a CSRF proof and the profile renders approved activity', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 780 })
  await entered(page, 'MEMBER')
  await page.route('**/api/v1/overview/**', route => route.fulfill({ status: 503 }))
  const proof = 'a'.repeat(64)
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: proof } }))
  const visits: string[] = []
  await page.route('**/api/v1/me/foreground-visit', route => {
    const request = route.request()
    expect(request.method()).toBe('POST')
    expect(request.postData()).toBeNull()
    expect(new URL(request.url()).search).toBe('')
    expect(request.headers()['x-csrf-token']).toBe(proof)
    expect(request.headers()['referer']).toBeUndefined()
    visits.push(request.method())
    return route.fulfill({ status: visits.length === 1 ? 503 : 204 })
  })
  const activity = { defaultGameName: 'Builder_1', playtimeSeconds: 3780, lastActive: { unit: 'HOUR', amount: 2 } }
  await page.route('**/api/v1/people?*', route => route.fulfill({
    json: { data: { items: [{ ...member, activity }], total: 1 } },
  }))
  let detailReads = 0
  await page.route('**/api/v1/profiles/*/community-summary*', route => route.fulfill({ json: { data: {
    totals: { personalWorks: 0, participatingWorks: 0, projects: 0, receivedLikes: 0 }, works: [], projects: [],
  } } }))
  await page.route(url => /^\/api\/v1\/profiles\/[^/]+$/.test(url.pathname), (route) => {
    detailReads++
    return route.fulfill({ json: { data: { ...member, bio: null, activity, minecraftAccounts: [
      { mode: 'PREMIUM', gameName: 'Builder_1', defaultDisplay: true, lastObserved: { unit: 'DATE', date: '2025-08-16' }, playtimeSeconds: 120 },
      { mode: 'OFFLINE', defaultDisplay: false },
    ] } } })
  })
  const firstVisit = page.waitForResponse(response => response.url().endsWith('/foreground-visit'))
  await page.goto('/people')
  expect((await firstVisit).status()).toBe(503)
  await expect(page.getByRole('link', { name: /^@visible-member/ })).toBeVisible()
  await expect(page.getByText('累计游玩：1 小时 3 分钟')).toBeVisible()
  await expect(page.getByText('最近活跃：2小时前')).toBeVisible()
  await expect(page.getByText('Minecraft：Builder_1')).toBeVisible()
  await expect(page.getByText('2025年8月16日')).toHaveCount(0)
  expect(detailReads).toBe(0)
  const sessionRecheck = page.waitForResponse(response => response.url().endsWith('/api/auth/session'))
  await page.evaluate(() => window.dispatchEvent(new Event('pageshow')))
  await sessionRecheck
  await expect(page.getByRole('link', { name: /^@visible-member/ })).toBeVisible()
  expect(visits).toHaveLength(1)

  const secondVisit = page.waitForResponse(response => response.url().endsWith('/foreground-visit'))
  await page.getByRole('link', { name: /^@visible-member/ }).click()
  expect((await secondVisit).status()).toBe(204)
  await expect(page.getByRole('heading', { name: '概览 · Minecraft' })).toBeVisible()
  expect(detailReads).toBe(1)
  await expect(page.getByText('1 小时 3 分钟')).toBeVisible()
  await expect(page.getByText('2小时前')).toBeVisible()
  await expect(page.getByText('2025年8月16日')).toBeVisible()
  await expect(page.getByText('暂无记录')).toBeVisible()
  await expect(page.getByText('Minecraft UUID', { exact: false })).toHaveCount(0)
  await expect(page.getByRole('link', { name: '分享 @visible-member 链接' })).toHaveAttribute('href', '/profiles/@visible-member')
  await expect(page.getByRole('link', { name: '固定资料链接' })).toHaveAttribute('href', `/profiles/${principalId}`)
  await expect(page.getByRole('tab')).toHaveCount(0)
})

for (const viewport of [{ width: 1280, height: 820 }, { width: 375, height: 780 }]) {
  test(`numbered directory changes pages, validates jumps and restores detail return at ${viewport.width}px`, async ({ page }, testInfo) => {
    await page.setViewportSize(viewport)
    await entered(page, 'MEMBER')
    const people = Array.from({ length: 61 }, (_, index) => ({
      ...member, principalId: `aa254809-8807-48df-b3be-${String(index + 100).padStart(12, '0')}`,
      handle: `visible-${String(index + 1).padStart(2, '0')}`, administrator: index === 0,
    }))
    const requests: URLSearchParams[] = []
    let sessionReads = 0
    page.on('request', request => { if (new URL(request.url()).pathname === '/api/auth/session') sessionReads++ })
    await page.route('**/api/v1/people?*', (route) => {
      const query = new URL(route.request().url()).searchParams
      requests.push(query)
      expect(query.has('cursor')).toBe(false)
      const limit = Number(query.get('limit'))
      const offset = (Number(query.get('page')) - 1) * limit
      return route.fulfill({ json: { data: { items: people.slice(offset, offset + limit), total: people.length } } })
    })
    await page.route('**/api/v1/profiles/@visible-*', (route) => {
      const handle = new URL(route.request().url()).pathname.split('@').at(-1)
      return route.fulfill({ json: { data: { ...people.find(person => person.handle === handle), bio: '详情' } } })
    })
    await page.goto('/people')
    const list = page.getByRole('list', { name: '人员列表' })
    const search = page.getByRole('searchbox')
    await expect(list.getByRole('listitem')).toHaveCount(20)
    expect(requests).toHaveLength(1)
    await page.screenshot({ path: testInfo.outputPath(`people-numbered-${viewport.width}.png`) })
    const sessionBeforePageChange = sessionReads

    await search.fill('@visible')
    await search.press('Enter')
    await expect.poll(() => requests.filter(query => query.get('q') === '@visible').length).toBe(1)
    await expect(list.getByRole('listitem')).toHaveCount(20)
    await expect(page.getByRole('button', { name: '上一页' })).toBeDisabled()
    await page.getByRole('button', { name: '下一页' }).click()
    await expect(page.getByText('共 61 条 · 第 2 / 4 页')).toBeVisible()
    await expect(list.getByText('@visible-21', { exact: true })).toBeVisible()
    await expect(page).toHaveURL(/\/people\?page=2$/)
    expect(sessionReads).toBe(sessionBeforePageChange)

    const jump = page.getByLabel('跳至')
    await jump.fill('999')
    await page.getByRole('button', { name: '跳转' }).click()
    await expect(page.getByRole('alert')).toHaveText('请输入 1 至 4 的整数页码。')
    expect(requests).toHaveLength(3)
    await jump.fill('4')
    await jump.press('Enter')
    await expect(list.getByRole('listitem')).toHaveCount(1)
    await expect(page.getByRole('button', { name: '下一页' })).toBeDisabled()
    await expect(page).toHaveURL(/\/people\?page=4$/)

    const beforeDetail = sessionReads
    await list.getByRole('link').click()
    await expect(page).toHaveURL(/\/profiles\/@visible-61$/)
    expect(sessionReads).toBeGreaterThan(beforeDetail)
    await page.getByRole('link', { name: '返回人员目录' }).click()
    await expect(search).toHaveValue('@visible')
    await expect(page.getByText('共 61 条 · 第 4 / 4 页')).toBeVisible()
    await expect(list.getByText('@visible-61', { exact: true })).toBeVisible()
    await expect(list.getByRole('link', { name: /^@visible-61/ })).toBeFocused()

    await page.getByLabel('每页').selectOption('50')
    await expect(page.getByText('共 61 条 · 第 1 / 2 页')).toBeVisible()
    await expect(list.getByRole('listitem')).toHaveCount(50)
    await expect(page).toHaveURL(/\/people$/)
    await page.reload()
    await expect(page.getByLabel('每页')).toHaveValue('50')
    await expect(search).toHaveValue('')
    await expect(list.getByRole('listitem')).toHaveCount(50)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(viewport.width)
  })
}

test('debounces composed text and drops an old reply on a changed principal', async ({ page }) => {
  const identity = await browserLoginFixture(page)
  const old = holdReply()
  const requests: string[] = []
  const fresh = { ...member, handle: 'fresh-member', displayName: 'Fresh' }
  await page.route('**/api/v1/people?*', async (route) => {
    const q = new URL(route.request().url()).searchParams.get('q') ?? ''
    requests.push(q)
    if (q === '社区') {
      await old.wait
      await route.fulfill({ json: { data: { total: 1, items: [member] } } }).catch(() => {})
      return
    }
    return route.fulfill({ json: { data: { total: 1, items: [identity.subject === newSubject ? fresh : member] } } })
  })
  await page.goto('/people')
  await expect(page.getByText('@visible-member', { exact: true })).toBeVisible()
  const search = page.getByRole('searchbox')
  await search.dispatchEvent('compositionstart')
  await search.fill('社')
  await search.press('Enter')
  expect(requests).toEqual([''])
  await search.fill('社区')
  await search.dispatchEvent('compositionend')
  await expect.poll(() => requests).toEqual(['', '社区'])

  identity.subject = newSubject
  await returnToTab(page)
  await expect(page.getByText('@fresh-member', { exact: true })).toBeVisible()
  await expect(search).toHaveValue('')
  old.release()
  await expect(page.getByText('@visible-member', { exact: true })).toHaveCount(0)
  expect(requests).toEqual(['', '社区', ''])
})

test('an explicit default change uses a binding reference and does not replay on conflict', async ({ page }) => {
  await entered(page, 'MEMBER')
  await page.route('**/api/v1/overview/**', route => route.fulfill({ status: 503 }))
  await page.route('**/api/v1/me/foreground-visit', route => route.fulfill({ status: 204 }))
  const proof = 'b'.repeat(64)
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: proof } }))
  const linkRef = 'a8254809-8807-48df-b3be-8b849d233bc1'
  const identityUuid = 'b8254809-8807-48df-b3be-8b849d233bc1'
  let selected = false
  let writes = 0
  await page.route('**/api/v1/me/minecraft-identities?*', route => route.fulfill({ json: { data: {
    observedAt: '2026-12-23T10:00:00Z',
    account: { serviceAccess: 'ALLOWED', relationship: 'MEMBER', platformAccess: 'ACTIVE' },
    items: [
      { mode: 'PREMIUM', identityUuid, linkedAt: '2026-12-23T09:00:00Z', linkRef, gameName: 'NewName', defaultDisplay: selected, lastObservedAt: '2026-12-23T09:55:00Z', playtimeSeconds: 67 },
      { mode: 'OFFLINE', identityUuid: 'c8254809-8807-48df-b3be-8b849d233bc1', linkedAt: '2026-12-22T09:00:00Z', linkRef: 'd8254809-8807-48df-b3be-8b849d233bc1', gameName: 'OtherName', defaultDisplay: !selected },
    ],
    nextCursor: null,
  } } }))
  await page.route('**/api/v1/me/minecraft-identities/default', route => {
    expect(route.request().method()).toBe('PUT')
    expect(route.request().headers()['x-csrf-token']).toBe(proof)
    expect(route.request().postDataJSON()).toEqual({ linkRef })
    if (++writes === 1) return route.fulfill({ status: 409, json: { error: { code: 'STATE_CONFLICT' } } })
    selected = true
    return route.fulfill({ status: 204 })
  })
  await page.goto('/me/security')
  const read = page.getByRole('button', { name: '读取本人Minecraft绑定与账号状态' })
  await read.click()
  await expect(page.getByText('本次绑定游玩时长：1 分钟')).toBeVisible()
  await expect(page.getByText('最后游戏观测：5分钟前')).toBeVisible()
  await page.getByRole('button', { name: '将 NewName 设为默认展示' }).click()
  await expect(page.getByRole('alert')).toHaveText('此绑定已不可选，请重新读取当前绑定后再选择。')
  expect(writes).toBe(1)
  await read.click()
  await page.getByRole('button', { name: '将 NewName 设为默认展示' }).click()
  await expect(page.getByText('默认展示账号已保存。', { exact: true })).toBeVisible()
  await expect(page.locator('article').filter({ has: page.getByRole('heading', { name: 'NewName' }) })).toContainText('当前默认展示')
  expect(writes).toBe(2)
})

test('a visitor cannot turn a shared profile link into a community profile or avatar lookup', async ({ page }) => {
  await entered(page, 'VISITOR')
  let protectedReads = 0
  await page.route(url => url.pathname === '/api/v1/people' || url.pathname.startsWith('/api/v1/profiles/'), route => { protectedReads++; return route.abort() })
  await page.goto('/people')
  await expect(page.getByText('平台访客不能查看社区人员目录。')).toBeVisible()
  await expect(page.getByRole('button', { name: '搜索人员' })).toHaveCount(0)
  await page.goto(`/profiles/${principalId}`)
  await expect(page.getByText('平台访客不能直接查看社区资料或他人头像。')).toBeVisible()
  expect(protectedReads).toBe(0)
})

async function openOwnerProject(page: Page, administrator = false) {
  await entered(page, 'MEMBER')
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  const projectId = 'aa254809-8807-48df-b3be-8b849d233bc8'
  const project = { projectId, name: '协作项目', summary: null, lifecycle: 'ACTIVE', visibility: 'PROJECT_PRIVATE', createdAt: '2026-10-14T00:00:00Z' }
  const versions = { projectId, managementVersion: '3', ownerSetVersion: '1' }
  await page.route(`**/api/v1/projects/${projectId}/governance`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: { data: { ...versions, lifecycle: project.lifecycle, visibility: project.visibility, visitorAdmission: false, archiveReason: null, suspension: { imposed: false, until: null } } } }))
  await page.route(`**/api/v1/projects/${projectId}/authority`, route => route.fulfill({ json: { data: { ...versions, relationship: administrator ? 'ADMINISTRATOR' : 'OWNER', readable: true, mutable: true, memberManage: true, profileUpdate: true, owner: !administrator, platformReview: false, dailyAudit: administrator } } }))
  await page.goto(`/manage/projects?project=${projectId}`)
  await page.getByRole('button', { name: '检查所选项目治理与当前权限' }).click()
  return { projectId, project }
}

test('current project administrator sees daily audit and not core appointment controls', async ({ page }, testInfo) => {
  const { projectId, project } = await openOwnerProject(page, true)
  await page.route(`**/api/v1/projects/${projectId}/audit?*`, route => route.fulfill({ json: { data: { items: [{
    eventId: 'aa254809-8807-48df-b3be-8b849d233bb1', projectId, actor: { principalId: viewer, kind: 'USER' },
    action: 'PROJECT_PROFILE_CHANGED', targetId: projectId, outcome: 'SUCCEEDED', reason: null,
    reasonExpired: false, occurredAt: project.createdAt, previousVisibility: null, resultingVisibility: null, consent: null,
  }], nextCursor: null } } }))
  await expect(page.getByRole('button', { name: '读取所选项目成员第一页' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '项目管理员任命' })).toHaveCount(0)
  await expect(page.getByLabel('精确资源类型')).toHaveCount(0)
  await page.getByRole('button', { name: '明确读取项目业务历史第一页' }).click()
  await expect(page.getByText(/PROJECT_PROFILE_CHANGED · SUCCEEDED/)).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('current-administrator-daily-audit.png') })
})

test('private project invitee sees the exact pending brief, not an old terminal preview', async ({ page }) => {
  await entered(page, 'MEMBER')
  const projectId = 'aa254809-8807-48df-b3be-8b849d233bf0'
  const invitationId = 'aa254809-8807-48df-b3be-8b849d233bf1'
  const issuedAt = new Date().toISOString()
  const expiresAt = new Date(Date.parse(issuedAt) + 7 * 86400000).toISOString()
  let pending = true
  let briefs = 0
  const invitation = () => ({
    invitationId, projectId, principalId: viewer, issuerId: principalId, issuedAt, expiresAt,
    state: pending ? 'PENDING' : 'REVOKED', revision: pending ? '0' : '1',
    endedAt: pending ? null : issuedAt,
  })
  const resource = `/api/v1/me/project-invitations/${invitationId}`
  await page.route('**/api/v1/me/project-invitations?*', route => route.fulfill({ json: { data: {
    items: [invitation()], nextCursor: null,
  } } }))
  await page.route(`**${resource}`, route => route.fulfill({ json: { data: invitation() } }))
  await page.route(`**${resource}/brief`, route => {
    briefs++
    return route.fulfill({ json: { data: {
      invitationId, projectId, invitationRevision: '0', issuedAt, expiresAt,
      name: '受邀项目简介', projectType: 'ENGINEERING', businessStatus: 'PREPARING',
      summary: '只显示手写简介', memberCount: 2, moreOwners: false,
      owners: [{ displayName: '项目负责人', handle: 'visible-owner' }],
      inviter: { displayName: null, handle: 'visible-inviter' },
    } } })
  })
  await page.goto('/me/projects')
  const first = page.getByRole('button', { name: '读取项目邀请第一页' })
  const inspect = page.getByRole('button', { name: `检查邀请 ${invitationId}` })
  await first.click()
  await inspect.click()
  await expect(page.getByRole('heading', { name: '受邀项目简介' })).toBeVisible()
  await expect(page.getByText('只显示手写简介')).toBeVisible()
  await expect(page.getByText('邀请人：@visible-inviter')).toBeVisible()
  pending = false
  await first.click()
  await inspect.click()
  await expect(page.getByText(/REVOKED/).last()).toBeVisible()
  await expect(page.getByRole('heading', { name: '受邀项目简介' })).toHaveCount(0)
  expect(briefs).toBe(1)
})

test('a selected credit can be retried independently and pending invitations do not gate publication', async ({ page }) => {
  await entered(page, 'MEMBER')
  const workId = 'aa254809-8807-48df-b3be-8b849d233bd7'
  const root = `/api/v1/works/${workId}`
  const storedAt = '2026-10-14T00:00:00Z'
  const people = [
    { principalId, displayName: '候选甲', handle: 'author-target', hasAvatar: false, kind: 'MEMBER', projectMember: true },
    { principalId: 'aa254809-8807-48df-b3be-8b849d233bd8', displayName: '候选乙', handle: 'contributor-target', hasAvatar: false, kind: 'VISITOR', projectMember: false },
  ]
  const keys: string[] = []
  const posted: { principalId: string, type: string }[] = []
  const qualified: string[] = []
  const pending: unknown[] = []
  let referenceContent = false
  await page.route(`**${root}`, route => route.fulfill({ headers: { ETag: '"v0"' }, json: { data: {
    workId, owner: { type: 'PROJECT', id: 'aa254809-8807-48df-b3be-8b849d233bd9' }, visibility: null, visitorAdmission: null,
    title: '可发布的草稿', body: referenceContent ? '' : null, summary: null, state: 'DRAFT', everPublished: false, version: '0',
    ...(referenceContent ? { referenceContent: true } : {}),
    coverFileId: null, createdAt: storedAt, updatedAt: storedAt,
  } } }))
  await page.route(`**${root}/authority`, route => route.fulfill({ json: { data: {
    readable: true, mutable: true, edit: true, publish: true, archive: true, visibilityManage: true,
    visitorAdmissionManage: true, attributionManage: true, draftDelete: true, deletionRequest: false,
    deletionCancel: false, owner: true, platformReview: false,
  } } }))
  await page.route(`**${root}/attributions?*`, route => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  await page.route(`**${root}/attribution-targets?*`, route => {
    const id = new URL(route.request().url()).searchParams.get('principalId')
    if (id) qualified.push(id)
    const items = people.filter(person => (id === null || id === person.principalId)
      && !posted.slice(1).some(accepted => accepted.principalId === person.principalId))
    return route.fulfill({ json: { data: { items, nextCursor: null } } })
  })
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: {
    headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890',
  } }))
  await page.route(`**${root}/attribution-requests?*`, route => {
    const limit = Number(new URL(route.request().url()).searchParams.get('limit'))
    return route.fulfill({ json: { data: { items: pending.slice(0, limit), nextCursor: null, pendingCount: pending.length } } })
  })
  await page.route(`**${root}/attribution-requests`, route => {
    const request = route.request()
    const command = request.postDataJSON() as { principalId: string, type: string }
    const operationKey = request.headers()['idempotency-key']
    expect(request.method()).toBe('POST')
    expect(request.headers()['if-match']).toBe('"v0"')
    expect(operationKey).toBeTruthy()
    keys.push(operationKey!)
    posted.push(command)
    if (posted.length === 1) return route.fulfill({ status: 409, json: { error: { code: 'STATE_CONFLICT' } } })
    const requestId = crypto.randomUUID()
    const person = people.find(row => row.principalId === command.principalId)!
    pending.push({
      workId, requestId, principalId: person.principalId, type: command.type,
      createdAt: storedAt, expiresAt: '2090-03-01T00:00:00Z', initiatorId: viewer, effectiveState: 'PENDING',
      principal: { principalId: person.principalId, kind: 'CURRENT_USER', displayName: person.displayName },
    })
    return route.fulfill({ status: 201, json: { data: {
      operationId: crypto.randomUUID(), workId, targetId: requestId, action: 'WORK_ATTRIBUTION_REQUESTED',
      outcome: 'SUCCEEDED', repeated: false, acceptedAt: storedAt, workVersion: '0', filesVersion: '0',
    } } })
  })
  await page.route(`**${root}/publication-mentions?*`, route => route.fulfill({ json: { data: [] } }))
  await page.goto(`/works/${workId}`)
  const picker = page.getByRole('dialog', { name: '选择站内资源' })
  async function choose(button: string, name: string, hint: string) {
    await page.getByRole('button', { name: button }).click()
    const candidate = picker.getByRole('button', { name: new RegExp(`^${name} .*${hint}$`) })
    await candidate.click()
    const prompt = page.waitForEvent('dialog')
    const confirm = picker.getByRole('button', { name: '确认选择' }).click()
    await (await prompt).accept()
    await confirm
  }

  await choose('添加作者', '候选甲', '项目成员 · 候选作者')
  const retry = page.getByRole('button', { name: /重试邀请.*候选甲/ })
  await expect(retry).toBeVisible()
  const retryPrompt = page.waitForEvent('dialog')
  const retryClicked = retry.click()
  await (await retryPrompt).accept()
  await retryClicked
  await expect(page.getByText(/候选甲 · 作者 · 待回应/)).toBeVisible()
  await choose('添加贡献者', '候选乙', '项目外用户 · 候选贡献者')
  await expect(page.getByText(/候选乙 · 贡献者 · 待回应/)).toBeVisible()

  const expected = (id: string, type: string) => ({ principalId: id, type, version: '0', confirmed: true })
  expect(qualified).toEqual([principalId, people[1]!.principalId])
  expect(posted).toEqual([expected(principalId, 'AUTHOR'), expected(principalId, 'AUTHOR'), expected(people[1]!.principalId, 'CONTRIBUTOR')])
  expect(new Set(keys).size).toBe(3)
  await page.getByText('状态、可见性与治理', { exact: true }).click()
  const publishPrompt = page.waitForEvent('dialog')
  const publish = page.getByRole('button', { name: '发布', exact: true }).click()
  const warning = await publishPrompt
  expect(warning.message()).toContain('2 份待确认署名邀请。作品可以发布')
  await warning.dismiss()
  await publish

  referenceContent = true
  await page.reload()
  await page.getByText('状态、可见性与治理', { exact: true }).click()
  await page.getByRole('button', { name: '发布', exact: true }).click()
  const publication = page.getByRole('dialog', { name: '确认发布作品' })
  await expect(publication.getByText(/2 份待确认署名邀请。作品可以发布/)).toBeVisible()
  await publication.getByRole('button', { name: '取消', exact: true }).click()
  await expect(publication).toHaveCount(0)
  expect(posted).toHaveLength(3)
})

test('existing project author approves exact-work coedit only after reading the renewed disclosure', async ({ page }, testInfo) => {
  const acceptedAt = '2090-02-02T00:00:00Z'
  await page.clock.setFixedTime(new Date(acceptedAt))
  await entered(page, 'MEMBER')
  const workId = 'aa254809-8807-48df-b3be-8b849d233bd2'
  const projectId = 'aa254809-8807-48df-b3be-8b849d233bd3'
  const requestId = 'aa254809-8807-48df-b3be-8b849d233bd4'
  const creditId = 'aa254809-8807-48df-b3be-8b849d233bd5'
  const root = `/api/v1/works/${workId}/attribution-requests/${requestId}`
  const deadline = '2090-03-01T00:00:00Z'
  let pending = true
  let responses = 0
  await page.route('**/api/v1/works/catalogue?*', route => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: {
    headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890',
  } }))
  await page.route('**/api/v1/me/work-attribution-requests?*', route => route.fulfill({ json: { data: {
    items: pending ? [{ requestId, attributionId: null, workId, owner: { type: 'PROJECT', id: projectId }, type: 'AUTHOR', deadline, effectiveState: 'PENDING', acceptedAt: null }] : [], nextCursor: null,
  } } }))
  await page.route(`**${root}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: { data: {
    requestId, workId, principalId: viewer, type: 'AUTHOR', createdAt: '2090-02-01T00:00:00Z', expiresAt: deadline,
    initiatorId: principalId, state: 'PENDING', revision: '1', endedAt: null, authorEditDisclosed: true, authorEditFor: creditId,
  } } }))
  await page.route(`**${root}/response`, route => {
    responses++
    const request = route.request()
    expect(request.method()).toBe('POST')
    expect(request.headers()['if-match']).toBe('"v1"')
    expect(request.postDataJSON()).toEqual({ requestVersion: '1', decision: 'ACCEPT', confirmed: true, authorEditConfirmed: true })
    pending = false
    return route.fulfill({ json: { data: {
      operationId: 'aa254809-8807-48df-b3be-8b849d233bd6', workId, targetId: requestId,
      action: 'WORK_ATTRIBUTION_ACCEPTED', outcome: 'SUCCEEDED', repeated: false, acceptedAt, workVersion: '2', filesVersion: '0',
    } } })
  })
  await page.goto('/works')
  await page.getByRole('button', { name: '参与创作', exact: true }).click()
  await page.getByRole('button', { name: '署名管理', exact: true }).click()
  const accept = page.getByRole('button', { name: '同意署名' })
  await page.getByRole('button', { name: '查看待回应邀请' }).click()
  const prompt = page.waitForEvent('dialog')
  const tryAccept = accept.click()
  const promptResult = await prompt
  expect(promptResult.message()).toContain('原署名不会改变')
  expect(promptResult.message()).toContain('不允许发布、删除草稿或管理署名')
  await promptResult.dismiss()
  await tryAccept
  expect(responses).toBe(0)
  const confirm = page.waitForEvent('dialog')
  const checkedAccept = accept.click()
  await (await confirm).accept()
  await checkedAccept
  await expect(page.getByText('没有待回应的署名邀请。')).toBeVisible()
  expect(responses).toBe(1)
  await page.screenshot({ path: testInfo.outputPath('confirmed-author-reconsent.png') })
})

test('project invitation and administrator searches use distinct scopes and the roster uses its batched summary', async ({ page }) => {
  const membershipId = 'aa254809-8807-48df-b3be-8b849d233bc9'
  const target = { principalId, handle: 'project-member', displayName: null, kind: 'MEMBER', hasAvatar: false }
  const visitorTarget = { ...target, principalId: 'aa254809-8807-48df-b3be-8b849d233ba1', handle: 'future-visitor', kind: 'VISITOR' }
  const otherTarget = { ...target, principalId: 'aa254809-8807-48df-b3be-8b849d233ba2', handle: 'other-nominee' }
  let profileReads = 0
  await page.route('**/api/v1/profiles/**', route => { profileReads++; return route.abort() })
  const { projectId, project } = await openOwnerProject(page)
  await page.route(`**/api/v1/projects/${projectId}/members?*`, route => route.fulfill({ json: { data: { items: [{ ...target, membershipId, joinedAt: project.createdAt }], nextCursor: null } } }))
  await page.route(`**/api/v1/projects/${projectId}/member-targets?*`, route => {
    const search = new URL(route.request().url()).searchParams
    if (search.has('principals')) {
      expect(search.get('principals')).toBe(`${visitorTarget.principalId},${otherTarget.principalId}`)
      return route.fulfill({ json: { data: { items: [visitorTarget, otherTarget], nextCursor: null } } })
    }
    expect(['@future', '@other']).toContain(search.get('q'))
    return route.fulfill({ json: { data: { items: [search.get('q') === '@future' ? visitorTarget : otherTarget], nextCursor: null } } })
  })
  await page.route(`**/api/v1/projects/${projectId}/administrator-assignment-targets?*`, route => {
    expect(new URL(route.request().url()).searchParams.get('q')).toBe('@project')
    return route.fulfill({ json: { data: { items: [target], nextCursor: null } } })
  })
  await page.getByRole('button', { name: '读取所选项目成员第一页' }).click()
  await expect(page.getByRole('button', { name: '选择移除成员 @project-member' })).toBeVisible()
  const openPicker = page.getByRole('button', { name: '选择项目邀请对象' })
  await openPicker.click()
  const dialog = page.getByRole('dialog', { name: '选择站内资源' })
  await dialog.getByRole('searchbox').fill('@future')
  await dialog.getByRole('button', { name: '搜索', exact: true }).click()
  await dialog.getByRole('button', { name: /@future-visitor/ }).click()
  await dialog.getByRole('searchbox').fill('@other')
  await dialog.getByRole('button', { name: '搜索', exact: true }).click()
  await dialog.getByRole('button', { name: /@other-nominee/ }).click()
  await expect(dialog.getByRole('list', { name: '已选择的资源' }).getByRole('listitem')).toHaveCount(2)
  await dialog.getByRole('button', { name: '确认选择' }).click()
  await expect(dialog).toHaveCount(0)
  await expect(openPicker).toBeFocused()
  await expect(page.getByRole('button', { name: '明确签发项目成员邀请' })).toHaveCount(0)
  await page.getByRole('button', { name: '准备邀请 @future-visitor' }).click()
  await expect(page.getByRole('button', { name: '明确签发项目成员邀请' })).toBeDisabled()
  await page.getByLabel('按 @handle 或昵称查找管理员候选人').fill('@project')
  await page.getByRole('button', { name: '搜索管理员候选人' }).click()
  await page.getByRole('button', { name: '选择任命 @project-member' }).click()
  await expect(page.getByText(/当前操作：任命 .*目标 @project-member$/)).toBeVisible()
  await expect(page.getByRole('button', { name: '明确提交管理员任命操作' })).toBeDisabled()
  expect(profileReads).toBe(0)
  const issued: { id: string, key: string }[] = []
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: {
    headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890',
  } }))
  await page.route(`**/api/v1/projects/${projectId}/member-invitations`, route => {
    const request = route.request()
    expect(request.method()).toBe('POST')
    const body = request.postDataJSON()
    expect(body).toMatchObject({ expectedManagementVersion: '3', expectedOwnerSetVersion: '1', confirmed: true })
    const key = request.headers()['idempotency-key']!
    expect(key).toBeTruthy()
    issued.push({ id: body.principalId, key })
    if (body.principalId === visitorTarget.principalId) return route.fulfill({ status: 409, json: { error: { code: 'STATE_CONFLICT' } } })
    return route.fulfill({ json: { data: {
      operationId: 'aa254809-8807-48df-b3be-8b849d233ba3', targetId: 'aa254809-8807-48df-b3be-8b849d233ba4', projectId,
      action: 'INVITATION_ISSUED', outcome: 'SUCCEEDED', acceptedAt: project.createdAt,
      repeated: false, notificationStatus: 'INTENT_RECORDED',
    } } })
  })
  expect(issued).toHaveLength(0)
  await page.getByRole('checkbox', { name: /确认只向 @future-visitor/ }).check()
  await page.getByRole('button', { name: '明确签发项目成员邀请' }).click()
  await expect(page.getByText('本次未签发，可重查权限后单独尝试。')).toBeVisible()
  expect(issued.map(row => row.id)).toEqual([visitorTarget.principalId])
  await page.getByRole('button', { name: '刷新项目治理后继续' }).click()
  await page.getByRole('button', { name: '准备邀请 @other-nominee' }).click()
  await expect(page.getByRole('button', { name: '明确签发项目成员邀请' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认只向 @other-nominee/ }).check()
  await page.getByRole('button', { name: '明确签发项目成员邀请' }).click()
  await expect(page.getByText(/签发原回执/)).toBeVisible()
  expect(issued.map(row => row.id)).toEqual([visitorTarget.principalId, otherTarget.principalId])
  expect(new Set(issued.map(row => row.key)).size).toBe(2)
})

test('a late administrator search cannot replace results from a fresh governance inspection', async ({ page }) => {
  const { projectId } = await openOwnerProject(page)
  const first = holdReply()
  const query = page.getByLabel('按 @handle 或昵称查找管理员候选人')
  const search = async (value: string) => {
    await query.fill(value)
    await page.getByRole('button', { name: '搜索管理员候选人' }).click()
  }
  const isFirst = (url: string) => {
    const target = new URL(url)
    return target.pathname.endsWith('/administrator-assignment-targets') && target.searchParams.get('q') === 'before'
  }
  await page.route(`**/api/v1/projects/${projectId}/administrator-assignment-targets?*`, async route => {
    const old = isFirst(route.request().url())
    if (old) await first.wait
    const row = { principalId, handle: old ? 'first-member' : 'current-member', displayName: null, kind: 'MEMBER', hasAvatar: false }
    await route.fulfill({ json: { data: { items: [row], nextCursor: null } } })
  })
  const started = page.waitForRequest(request => isFirst(request.url()))
  const current = page.getByRole('button', { name: '选择任命 @current-member' })
  try {
    await search('before')
    await started
    await page.getByRole('button', { name: '检查所选项目治理与当前权限' }).click()
    await expect(query).toHaveValue('')
    await search('after')
    await expect(current).toBeVisible()
  } finally {
    const response = page.waitForResponse(reply => isFirst(reply.url()))
    first.release()
    await (await response).finished()
  }
  await current.click()
  await expect(page.getByText(/当前操作：任命 .*目标 @current-member$/)).toBeVisible()
  await expect(page.getByRole('button', { name: '选择任命 @first-member' })).toHaveCount(0)
})

test('an uncertain administrator appointment only retries the exact original command after explicit confirmation', async ({ page }) => {
  const { projectId } = await openOwnerProject(page)
  const writes: { key: string | undefined, version: string | undefined, body: unknown }[] = []
  const reads: (string | undefined)[] = []
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: {
    headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890',
  } }))
  await page.route(`**/api/v1/projects/${projectId}/administrator-assignments`, route => {
    const request = route.request()
    expect(request.method()).toBe('POST')
    writes.push({ key: request.headers()['idempotency-key'], version: request.headers()['if-match'], body: request.postDataJSON() })
    if (writes.length === 1) return route.fulfill({ status: 503, json: { error: { code: 'SSO_STATE_UNAVAILABLE' } } })
    return route.fulfill({ json: { data: {
      projectId, operationId: 'aa254809-8807-48df-b3be-8b849d233bd0', targetId: 'aa254809-8807-48df-b3be-8b849d233bd1',
      action: 'PROJECT_ADMINISTRATOR_APPOINTED', outcome: 'SUCCEEDED', notificationStatus: 'INTENT_RECORDED',
      acceptedAt: '2026-10-14T00:02:00Z', repeated: true,
    } } })
  })
  await page.route('**/api/v1/me/project-operations/by-key', route => {
    expect(route.request().method()).toBe('GET')
    reads.push(route.request().headers()['idempotency-key'])
    return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.route(`**/api/v1/projects/${projectId}/administrator-assignment-targets?*`, route => route.fulfill({ json: { data: { items: [{ principalId, handle: 'new-admin', displayName: null, kind: 'MEMBER', hasAvatar: false }], nextCursor: null } } }))
  await page.getByRole('button', { name: '搜索管理员候选人' }).click()
  await page.getByRole('button', { name: '选择任命 @new-admin' }).click()
  await page.getByRole('checkbox', { name: /确认对所选成员和已检查版本/ }).check()
  await page.getByRole('button', { name: '明确提交管理员任命操作' }).click()
  await expect(page.getByText(/任命操作结果未确认/)).toBeVisible()
  await page.getByRole('button', { name: '按原操作键只读检查任命回执' }).click()
  await expect(page.getByText(/原回执尚未确认/)).toBeVisible()
  const retry = page.getByRole('button', { name: '明确重试原任命命令' })
  await expect(retry).toBeDisabled()
  expect(writes).toHaveLength(1)
  expect(writes[0]!.key).toBeTruthy()
  expect(reads).toEqual([writes[0]!.key])
  expect(writes[0]!.version).toBe('"v3"')
  expect(writes[0]!.body).toEqual({ managementVersion: '3', ownerSetVersion: '1', confirmed: true,
    principalId, expiresAt: null })
  await page.getByRole('checkbox', { name: /确认原样重试/ }).check()
  await retry.click()
  await expect(page.getByText(/任命回执 PROJECT_ADMINISTRATOR_APPOINTED/)).toBeVisible()
  expect(writes).toHaveLength(2)
  expect(writes[1]).toEqual(writes[0])
})
