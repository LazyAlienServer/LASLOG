import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'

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

test('project invitation and role searches use distinct scopes and the roster uses its batched summary', async ({ page }) => {
  await entered(page, 'MEMBER')
  const projectId = 'aa254809-8807-48df-b3be-8b849d233bc8'
  const membershipId = 'aa254809-8807-48df-b3be-8b849d233bc9'
  const project = { projectId, name: '协作项目', summary: null, lifecycle: 'ACTIVE', visibility: 'PROJECT_PRIVATE', createdAt: '2026-10-14T00:00:00Z' }
  const versions = { projectId, managementVersion: '3', ownerSetVersion: '1' }
  const target = { principalId, handle: 'project-member', displayName: null, kind: 'MEMBER', hasAvatar: false }
  let profileReads = 0
  await page.route('**/api/v1/profiles/**', route => { profileReads++; return route.abort() })
  await page.route('**/api/v1/projects?*', route => route.fulfill({ json: { data: { items: [project], nextCursor: null } } }))
  await page.route(`**/api/v1/projects/${projectId}/governance`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: { data: { ...versions, lifecycle: project.lifecycle, visibility: project.visibility, visitorAdmission: false, archiveReason: null, suspension: { imposed: false, until: null } } } }))
  await page.route(`**/api/v1/projects/${projectId}/authority`, route => route.fulfill({ json: { data: { ...versions, relationship: 'OWNER', readable: true, mutable: true, memberManage: true, profileUpdate: true, owner: true, platformReview: false } } }))
  await page.route(`**/api/v1/projects/${projectId}/members?*`, route => route.fulfill({ json: { data: { items: [{ ...target, membershipId, joinedAt: project.createdAt }], nextCursor: null } } }))
  await page.route(`**/api/v1/projects/${projectId}/member-targets?*`, route => {
    expect(new URL(route.request().url()).searchParams.get('q')).toBe('@future')
    return route.fulfill({ json: { data: { items: [{ ...target, handle: 'future-visitor', kind: 'VISITOR' }], nextCursor: null } } })
  })
  await page.route(`**/api/v1/projects/${projectId}/role-assignment-targets?*`, route => {
    expect(new URL(route.request().url()).searchParams.get('q')).toBe('@project')
    return route.fulfill({ json: { data: { items: [target], nextCursor: null } } })
  })
  await page.goto('/manage/projects')
  await page.getByRole('button', { name: '读取项目第一页' }).click()
  await page.getByRole('button', { name: `选择项目 ${projectId}` }).click()
  await page.getByRole('button', { name: '检查所选项目治理与当前权限' }).click()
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
