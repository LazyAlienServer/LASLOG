import { expect, test } from '@playwright/test'
import { browserLoginFixture, newLoginRef, returnToTab } from '../fixtures/browser-login'

const date = '2026-12-05T12:00:00Z'
const workId = '019a0000-0000-7000-8000-000000000100'
const projectId = '019a0000-0000-7000-8000-000000000101'
const labels = { work: '平台治理测试作品', project: '未分类的独立项目' }

for (const mobile of [false, true]) {
  const chromium = test.extend({ viewport: mobile ? { width: 375, height: 760 } : { width: 1180, height: 870 }, isMobile: mobile, hasTouch: mobile })
  chromium(`platform governance does not read a work body in its drawer (${mobile ? 'mobile' : 'desktop'})`, async ({ page }) => {
    const login = await browserLoginFixture(page)
    let admin = true
    let listReads = 0
    let bodyReads = 0
    await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: {
      principalId: login.subject, relationship: 'MEMBER', administrator: admin, revision: '1', initialization: { state: 'READY', missing: [] },
    } } }))
    await page.route('**/api/v1/platform/works?*', (route) => {
      listReads++
      return route.fulfill({ json: { data: { items: [{ workId, title: labels.work, ownerType: 'PERSONAL', projectName: null,
        authorLabel: null, state: 'PUBLISHED', visibility: 'MEMBER_VISIBLE', communityVisible: true, deleting: false, updatedAt: date }], nextCursor: null } } })
    })
    await page.route(`**/api/v1/works/${workId}/deletion-requests/current`, route =>
      route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } }))
    await page.route(`**/api/v1/works/${workId}/authority`, route => route.fulfill({ json: { data: {
      readable: true, mutable: false, edit: false, publish: false, archive: false, visibilityManage: false,
      visitorAdmissionManage: false, attributionManage: false, draftDelete: false, deletionRequest: false,
      deletionCancel: false, owner: false, platformReview: admin,
    } } }))
    await page.route(`**/api/v1/works/${workId}`, (route) => {
      bodyReads++
      return route.fulfill({ headers: { ETag: '"v0"' }, json: { data: {
        workId, title: labels.work, owner: { type: 'PERSONAL', id: login.subject }, summary: null, body: '只在详情中出现的正文',
        state: 'PUBLISHED', everPublished: true, visibility: 'MEMBER_VISIBLE', visitorAdmission: false, coverFileId: null,
        version: '0', createdAt: date, updatedAt: date,
      } } })
    })
    await page.goto('/manage/works')
    await page.getByRole('button', { name: labels.work }).click()
    const drawer = page.getByRole('dialog')
    await expect(drawer.getByText('当前社区可见')).toBeVisible()
    expect(bodyReads).toBe(0)
    await expect(drawer.getByRole('button', { name: '检查并提交干预' })).toHaveCount(0)
    await drawer.getByRole('link', { name: '进入完整治理详情' }).click()
    await expect(page.getByText('只在详情中出现的正文')).toBeVisible()
    await expect(page.getByRole('heading', { name: '独立平台干预' })).toBeVisible()
    expect(bodyReads).toBe(1)
    admin = false
    login.reference = newLoginRef
    await returnToTab(page)
    await expect(page.getByText('此页面仅供当前有权的平台管理员使用。')).toBeVisible()
    await expect(page.getByText('只在详情中出现的正文')).toHaveCount(0)
    await expect(page).toHaveURL(`/manage/works/${workId}`)
    expect(listReads).toBe(1)
  })
}

test('project progress uses the existing scoped owner read only after its tab opens', async ({ page }) => {
  const login = await browserLoginFixture(page)
  let progressReads = 0
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: {
    principalId: login.subject, relationship: 'MEMBER', administrator: true, revision: '1', initialization: { state: 'READY', missing: [] },
  } } }))
  await page.route(`**/api/v1/projects/${projectId}/authority`, route => route.fulfill({ json: { data: {
    projectId, managementVersion: '1', ownerSetVersion: '1', relationship: 'PLATFORM_REVIEW', readable: true, mutable: false,
    memberManage: false, profileUpdate: false, owner: false, platformReview: true,
  } } }))
  await page.route(`**/api/v1/projects/${projectId}/progress`, (route) => {
    progressReads++
    return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
  })
  await page.goto(`/manage/projects/${projectId}`)
  const tab = page.getByRole('button', { name: '项目进度', exact: true })
  await expect(tab).toBeVisible()
  expect(progressReads).toBe(0)
  await tab.click()
  await expect(page.getByRole('alert')).toContainText('当前未取得可审阅的进度')
  expect(progressReads).toBe(1)
  await expect(page).toHaveURL(`/manage/projects/${projectId}`)
})

test('global platform projects is separate from exact scoped governance', async ({ page }) => {
  await browserLoginFixture(page)
  let global = 0
  await page.route('**/api/v1/platform/projects?*', (route) => { global++; return route.abort() })
  await page.goto('/manage/projects')
  await expect(page.getByText('此页面仅供当前有权的平台管理员使用。')).toBeVisible()
  await page.goto(`/manage/projects?project=${projectId}`)
  await page.route(`**/api/v1/projects/${projectId}/governance`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: { data: {
    projectId, managementVersion: '1', ownerSetVersion: '1', lifecycle: 'ACTIVE', archiveReason: null,
    visibility: 'PROJECT_PRIVATE', visitorAdmission: false, suspension: { imposed: false, until: null },
  } } }))
  await page.route(`**/api/v1/projects/${projectId}/authority`, route => route.fulfill({ json: { data: {
    projectId, managementVersion: '1', ownerSetVersion: '1', relationship: 'OWNER', readable: true, mutable: true,
    memberManage: true, profileUpdate: true, owner: true, platformReview: false,
  } } }))
  await page.getByRole('button', { name: '检查所选项目治理与当前权限' }).click()
  await expect(page.getByText(/当前关系 OWNER/)).toBeVisible()
  expect(global).toBe(0)
})
