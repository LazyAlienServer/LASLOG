import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { holdReply } from '../fixtures/browser-login'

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
    expect(searchParams.get('q')).toBe('@visible')
    expect(searchParams.get('relationship')).toBe('MEMBER')
    return failed ? route.fulfill({ status: 503, json: { error: { code: 'SSO_STATE_UNAVAILABLE' } } })
      : route.fulfill({ json: { data: { items: [member], nextCursor: null } } })
  })
  await page.route(url => decodeURIComponent(url.pathname) === '/api/v1/profiles/@visible-member' || url.pathname === `/api/v1/profiles/${principalId}`, route => route.fulfill({ json: { data: { ...member, bio: '共同建设', qq: '123456789' } } }))
  await page.goto('/people')
  await page.getByLabel('按 @handle 或昵称搜索').fill('@visible')
  await page.getByLabel('平台关系').selectOption('MEMBER')
  await page.getByRole('button', { name: '搜索人员' }).click()
  await expect(page.getByRole('alert')).toHaveText('人员目录暂不可用，请稍后重试。')
  await expect(page.getByText('当前范围内无匹配人员。')).toHaveCount(0)
  failed = false
  await page.getByRole('button', { name: '搜索人员' }).click()
  await expect(page.getByText('成员 · 平台管理员')).toBeVisible()
  await expect(page.getByText('123456789')).toHaveCount(0)
  await page.getByRole('link', { name: '@visible-member', exact: true }).click()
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
    json: { data: { items: [{ ...member, activity }], nextCursor: null } },
  }))
  await page.route(url => url.pathname.startsWith('/api/v1/profiles/'), route => route.fulfill({
    json: { data: { ...member, bio: null, activity, minecraftAccounts: [
      { mode: 'PREMIUM', gameName: 'Builder_1', defaultDisplay: true, lastObserved: { unit: 'DATE', date: '2025-08-16' }, playtimeSeconds: 120 },
      { mode: 'OFFLINE', defaultDisplay: false },
    ] } },
  }))
  const firstVisit = page.waitForResponse(response => response.url().endsWith('/foreground-visit'))
  await page.goto('/people')
  expect((await firstVisit).status()).toBe(503)
  await page.getByRole('button', { name: '搜索人员' }).click()
  await expect(page.getByText('1 小时 3 分钟')).toBeVisible()
  await expect(page.getByText('2小时前')).toBeVisible()
  const sessionRecheck = page.waitForResponse(response => response.url().endsWith('/api/auth/session'))
  await page.evaluate(() => window.dispatchEvent(new Event('pageshow')))
  await sessionRecheck
  await page.getByRole('button', { name: '搜索人员' }).click()
  await expect(page.getByText('1 小时 3 分钟')).toBeVisible()
  expect(visits).toHaveLength(1)

  const secondVisit = page.waitForResponse(response => response.url().endsWith('/foreground-visit'))
  await page.getByRole('link', { name: '@visible-member', exact: true }).click()
  expect((await secondVisit).status()).toBe(204)
  await expect(page.getByRole('heading', { name: '概览 · Minecraft' })).toBeVisible()
  await expect(page.getByText('2025年8月16日')).toBeVisible()
  await expect(page.getByText('暂无记录')).toBeVisible()
  await expect(page.getByText('Minecraft UUID', { exact: false })).toHaveCount(0)
  await expect(page.getByRole('link', { name: '分享 @visible-member 链接' })).toHaveAttribute('href', '/profiles/@visible-member')
  await expect(page.getByRole('link', { name: '固定资料链接' })).toHaveAttribute('href', `/profiles/${principalId}`)
  await expect(page.getByRole('tab')).toHaveCount(0)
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

async function openOwnerProject(page: Page) {
  await entered(page, 'MEMBER')
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  const projectId = 'aa254809-8807-48df-b3be-8b849d233bc8'
  const project = { projectId, name: '协作项目', summary: null, lifecycle: 'ACTIVE', visibility: 'PROJECT_PRIVATE', createdAt: '2026-10-14T00:00:00Z' }
  const versions = { projectId, managementVersion: '3', ownerSetVersion: '1' }
  await page.route('**/api/v1/projects?*', route => route.fulfill({ json: { data: { items: [project], nextCursor: null } } }))
  await page.route(`**/api/v1/projects/${projectId}/governance`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: { data: { ...versions, lifecycle: project.lifecycle, visibility: project.visibility, visitorAdmission: false, archiveReason: null, suspension: { imposed: false, until: null } } } }))
  await page.route(`**/api/v1/projects/${projectId}/authority`, route => route.fulfill({ json: { data: { ...versions, relationship: 'OWNER', readable: true, mutable: true, memberManage: true, profileUpdate: true, owner: true, platformReview: false } } }))
  await page.goto('/manage/projects')
  await page.getByRole('button', { name: '读取项目第一页' }).click()
  await page.getByRole('button', { name: `选择项目 ${projectId}` }).click()
  await page.getByRole('button', { name: '检查所选项目治理与当前权限' }).click()
  return { projectId, project }
}

test('project invitation and role searches use distinct scopes and the roster uses its batched summary', async ({ page }) => {
  const membershipId = 'aa254809-8807-48df-b3be-8b849d233bc9'
  const target = { principalId, handle: 'project-member', displayName: null, kind: 'MEMBER', hasAvatar: false }
  let profileReads = 0
  await page.route('**/api/v1/profiles/**', route => { profileReads++; return route.abort() })
  const { projectId, project } = await openOwnerProject(page)
  await page.route(`**/api/v1/projects/${projectId}/members?*`, route => route.fulfill({ json: { data: { items: [{ ...target, membershipId, joinedAt: project.createdAt }], nextCursor: null } } }))
  await page.route(`**/api/v1/projects/${projectId}/member-targets?*`, route => {
    expect(new URL(route.request().url()).searchParams.get('q')).toBe('@future')
    return route.fulfill({ json: { data: { items: [{ ...target, handle: 'future-visitor', kind: 'VISITOR' }], nextCursor: null } } })
  })
  await page.route(`**/api/v1/projects/${projectId}/role-assignment-targets?*`, route => {
    expect(new URL(route.request().url()).searchParams.get('q')).toBe('@project')
    return route.fulfill({ json: { data: { items: [target], nextCursor: null } } })
  })
  await page.getByRole('button', { name: '读取所选项目成员第一页' }).click()
  await expect(page.getByRole('button', { name: '选择移除成员 @project-member' })).toBeVisible()
  await page.getByLabel('按 @handle 或昵称查找项目邀请目标').fill('@future')
  await page.getByRole('button', { name: '搜索项目邀请目标' }).click()
  await page.getByRole('button', { name: '选择邀请主体 @future-visitor' }).click()
  await expect(page.getByRole('button', { name: '明确签发项目成员邀请' })).toBeDisabled()
  await page.getByLabel('按 @handle 或昵称查找项目角色目标').fill('@project')
  await page.getByRole('button', { name: '搜索项目角色目标' }).click()
  await page.getByRole('button', { name: '选择角色目标 @project-member' }).click()
  await expect(page.getByText(/当前操作 ASSIGN .*目标 @project-member$/)).toBeVisible()
  await expect(page.getByRole('button', { name: '明确提交所选项目角色操作' })).toBeDisabled()
  expect(profileReads).toBe(0)
})

test('a late role search cannot replace results from a fresh governance inspection', async ({ page }) => {
  const { projectId } = await openOwnerProject(page)
  const first = holdReply()
  const query = page.getByLabel('按 @handle 或昵称查找项目角色目标')
  const search = async (value: string) => {
    await query.fill(value)
    await page.getByRole('button', { name: '搜索项目角色目标' }).click()
  }
  const isFirst = (url: string) => {
    const target = new URL(url)
    return target.pathname.endsWith('/role-assignment-targets') && target.searchParams.get('q') === 'before'
  }
  await page.route(`**/api/v1/projects/${projectId}/role-assignment-targets?*`, async route => {
    const old = isFirst(route.request().url())
    if (old) await first.wait
    const row = { principalId, handle: old ? 'first-member' : 'current-member', displayName: null, kind: 'MEMBER', hasAvatar: false }
    await route.fulfill({ json: { data: { items: [row], nextCursor: null } } })
  })
  const started = page.waitForRequest(request => isFirst(request.url()))
  const current = page.getByRole('button', { name: '选择角色目标 @current-member' })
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
  await expect(page.getByText(/当前操作 ASSIGN .*目标 @current-member$/)).toBeVisible()
  await expect(page.getByRole('button', { name: '选择角色目标 @first-member' })).toHaveCount(0)
})

test('an uncertain role creation only retries the exact original command after explicit confirmation', async ({ page }) => {
  const { projectId } = await openOwnerProject(page)
  const writes: { key: string | undefined, version: string | undefined, body: unknown }[] = []
  const reads: (string | undefined)[] = []
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: {
    headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890',
  } }))
  await page.route(`**/api/v1/projects/${projectId}/roles`, route => {
    const request = route.request()
    expect(request.method()).toBe('POST')
    writes.push({ key: request.headers()['idempotency-key'], version: request.headers()['if-match'], body: request.postDataJSON() })
    if (writes.length === 1) return route.fulfill({ status: 503, json: { error: { code: 'SSO_STATE_UNAVAILABLE' } } })
    return route.fulfill({ json: { data: {
      projectId, operationId: 'aa254809-8807-48df-b3be-8b849d233bd0', targetId: 'aa254809-8807-48df-b3be-8b849d233bd1',
      action: 'PROJECT_ROLE_CREATED', outcome: 'SUCCEEDED', notificationStatus: 'INTENT_RECORDED',
      acceptedAt: '2026-10-14T00:02:00Z', repeated: true,
    } } })
  })
  await page.route('**/api/v1/me/project-operations/by-key', route => {
    expect(route.request().method()).toBe('GET')
    reads.push(route.request().headers()['idempotency-key'])
    return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.getByLabel('内部普通角色名称（单行1–64码点，不是项目公开资料）').fill('协作记录员')
  await page.getByRole('checkbox', { name: /确认对已检查的精确项目、角色/ }).check()
  await page.getByRole('button', { name: '明确提交所选项目角色操作' }).click()
  await expect(page.getByText(/角色治理结果未确认/)).toBeVisible()
  await page.getByRole('button', { name: '按原操作键只读检查角色回执' }).click()
  await expect(page.getByText(/原角色回执尚未确认/)).toBeVisible()
  const retry = page.getByRole('button', { name: '明确重试原项目角色命令' })
  await expect(retry).toBeDisabled()
  expect(writes).toHaveLength(1)
  expect(writes[0]!.key).toBeTruthy()
  expect(reads).toEqual([writes[0]!.key])
  expect(writes[0]!.version).toBe('"v3"')
  expect(writes[0]!.body).toEqual({ managementVersion: '3', ownerSetVersion: '1', confirmed: true,
    name: '协作记录员', administratorAssignable: false, capabilities: [] })
  await page.getByRole('checkbox', { name: /确认只重试相同原角色/ }).check()
  await retry.click()
  await expect(page.getByText(/原角色回执 PROJECT_ROLE_CREATED/)).toBeVisible()
  expect(writes).toHaveLength(2)
  expect(writes[1]).toEqual(writes[0])
})
