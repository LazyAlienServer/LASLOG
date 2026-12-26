import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, captureCommand } from '../fixtures/browser-login'
import type { CapturedCommand } from '../fixtures/browser-login'

const id = '019a0000-0000-7000-8000-000000000041'
const operationId = '019a0000-0000-7000-8000-000000000042'
const now = '2026-11-14T12:00:00Z'
const expiresAt = '2027-02-01T12:00:00Z'
const previewImpact = '1'.repeat(64)
const recheckedImpact = '2'.repeat(64)
const path = `/api/v1/projects/${id}`
const unfinishedTask = '019a0000-0000-7000-8000-000000000043'

async function stateFixture(page: Page) {
  await browserLoginFixture(page)
  const state = {
    projectType: null as string | null,
    businessStatus: null as string | null,
    version: 3,
    relationship: 'OWNER',
    impact: previewImpact,
  }
  const writes: (CapturedCommand & { match?: string, csrf?: string, origin?: string })[] = []
  const reviewReads: string[] = []
  await page.route(`**${path}/progress`, (route) => {
    reviewReads.push('progress')
    return route.fulfill({ headers: { ETag: `"progress-${id}-0"` }, json: { data: {
      projectId: id, projectType: 'ENGINEERING', revision: '0', mode: 'MANUAL', manualPercent: 100,
      engineeringTasks: { total: 3, completed: 1, percent: 33 }, overallPercent: 100, lastActivity: now, primaryStageId: null, stages: [],
    } } })
  })
  await page.route(`**${path}/tasks?*`, (route) => {
    const url = new URL(route.request().url())
    reviewReads.push(url.search)
    const row = {
      projectId: id, taskId: unfinishedTask, stageId: null, title: '未完成的桥面复核', priority: 'NORMAL', state: 'BLOCKED',
      deadline: null, createdAt: now, updatedAt: now, lifecycle: 'ACTIVE', businessStatus: 'IN_PROGRESS',
      actions: { canChangeState: true, canComplete: true, canReopen: false },
    }
    return route.fulfill({ json: { data: { total: 2, items: [row] } } })
  })
  await page.route(`**${path}`, route => route.fulfill({
    headers: { ETag: `"v${state.version}"` },
    json: { data: { projectId: id, name: '桥梁维护项目', summary: null, revision: String(state.version), projectType: state.projectType, businessStatus: state.businessStatus } },
  }))
  await page.route(`**${path}/authority`, route => route.fulfill({ json: { data: {
    projectId: id, managementVersion: String(state.version), ownerSetVersion: '1', relationship: state.relationship,
    readable: true, mutable: true, memberManage: false, profileUpdate: false, owner: state.relationship === 'OWNER', platformReview: false,
    classificationAvailable: state.projectType === null && state.relationship === 'OWNER',
    businessStatusManage: state.projectType !== null && ['OWNER', 'ADMINISTRATOR'].includes(state.relationship),
  } } }))
  await page.route(`**${path}/classification`, async (route) => {
    const request = route.request()
    if (request.method() === 'GET') return route.fulfill({ json: { data: {
      projectId: id, managementVersion: String(state.version), ownerSetVersion: '1', impact: state.impact,
      affectedTerms: [{ startsAt: now, expiresAt, locallyEligible: true }],
    } } })
    writes.push({ ...captureCommand(route), match: request.headers()['if-match'], csrf: request.headers()['x-csrf-token'], origin: await request.headerValue('origin') ?? undefined })
    if (state.impact === previewImpact) {
      state.impact = recheckedImpact
      return route.fulfill({ status: 412, json: { error: { code: 'PRECONDITION_FAILED' } } })
    }
    state.projectType = 'LONG_TERM'
    state.businessStatus = 'PREPARING'
    state.version++
    return route.fulfill({ json: { data: { projectId: id, targetId: id, operationId, action: 'PROJECT_CLASSIFIED', acceptedAt: now, outcome: 'SUCCEEDED', repeated: false, notificationStatus: 'INTENT_RECORDED' } } })
  })
  await page.route(`**${path}/business-status`, async (route) => {
    const request = route.request()
    writes.push({ ...captureCommand(route), match: request.headers()['if-match'], csrf: request.headers()['x-csrf-token'], origin: await request.headerValue('origin') ?? undefined })
    const body: unknown = request.postDataJSON()
    if (!body || typeof body !== 'object' || !('businessStatus' in body) || typeof body.businessStatus !== 'string') throw new Error('Missing project business status')
    state.businessStatus = body.businessStatus
    state.version++
    return route.fulfill({ json: { data: { projectId: id, targetId: id, operationId, action: 'PROJECT_BUSINESS_STATUS_CHANGED', acceptedAt: now, outcome: 'SUCCEEDED', repeated: false, notificationStatus: 'INTENT_RECORDED' } } })
  })
  return { state, writes, reviewReads }
}

async function settings(page: Page) {
  await page.getByRole('navigation', { name: '项目详情导航' }).getByRole('link', { name: '设置', exact: true }).click()
}

async function fillClassification(page: Page) {
  await page.getByLabel('选择不可更改的项目类型').selectOption('LONG_TERM')
  await page.getByLabel('选择当前业务状态').selectOption('PREPARING')
}

test('an unclassified project requires its owner to acknowledge the inspected administrator terms', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 375, height: 812 })
  const { writes } = await stateFixture(page)
  await page.goto(`/projects/${id}`)
  await settings(page)
  await page.getByRole('button', { name: '查看分类影响' }).click()
  await expect(page.getByText('未分类', { exact: true })).toBeVisible()
  await expect(page.getByText(/受影响的管理员任期（1）/)).toBeVisible()
  await expect(page.getByText(/到期.*2027.*本地资格满足/)).toBeVisible()
  await fillClassification(page)
  const confirm = page.getByRole('checkbox', { name: '确认一次性分类并记录决定' })
  const submit = page.getByRole('button', { name: '确认分类', exact: true })
  await expect(confirm).toBeDisabled()
  await expect(submit).toBeDisabled()
  expect(writes).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('classification-impact-mobile.png'), fullPage: true })
  await page.getByRole('checkbox', { name: '我已了解这些任期的业务状态权限变化' }).check()
  await confirm.check()
  await submit.click()
  await expect(page.getByRole('alert')).toContainText('重新检查并确认')
  await expect(page.getByText('未分类', { exact: true })).toBeVisible()
  await expect.poll(() => writes.length).toBe(1)
  await page.getByRole('button', { name: '查看分类影响' }).click()
  await fillClassification(page)
  await expect(confirm).toBeDisabled()
  await page.getByRole('checkbox', { name: '我已了解这些任期的业务状态权限变化' }).check()
  await confirm.check()
  await submit.click()
  await expect(page.getByText('分类已记录', { exact: false })).toBeVisible()
  await expect(page.getByText('长期型', { exact: true })).toBeVisible()
  await expect(page.getByText('准备中', { exact: true })).toBeVisible()
  expect(writes.map(({ body }) => body)).toEqual([previewImpact, recheckedImpact].map(impact => ({
    projectType: 'LONG_TERM', businessStatus: 'PREPARING', impact, confirmed: true, acknowledged: true, managementVersion: '3', ownerSetVersion: '1',
  })))
  for (const write of writes) {
    expect(write.match).toBe('"v3"')
    expect(write.csrf).toBe('fixture-proof-123456789012345678901234567890')
    expect(write.origin).toBe(new URL(page.url()).origin)
  }
})

test('current administrator completes and only reopens to in progress; an ordinary reader sees no write form', async ({ page }, testInfo) => {
  const { state, writes, reviewReads } = await stateFixture(page)
  Object.assign(state, { projectType: 'ENGINEERING', businessStatus: 'IN_PROGRESS', relationship: 'ADMINISTRATOR' })
  await page.goto(`/projects/${id}`)
  await settings(page)
  await page.getByRole('button', { name: '更改业务状态' }).click()
  const status = page.getByLabel('选择新业务状态')
  expect(reviewReads).toEqual([])
  await status.selectOption('COMPLETED')
  const review = page.getByRole('region', { name: '项目完成核对' })
  await expect(review).toContainText('已完成 1 / 3 项任务；未完成 2 项。')
  await expect(review.getByRole('link', { name: '查看未完成任务 →' })).toHaveAttribute('href', `/projects/${id}?tab=tasks&completion=OUTSTANDING`)
  expect(reviewReads).toEqual(['progress'])
  await page.screenshot({ path: testInfo.outputPath('engineering-completion-review.png'), fullPage: true })
  await page.getByLabel(/完成备注/).fill('已核对交付成果')
  await expect(page.getByRole('button', { name: '更新业务状态' })).toBeDisabled()
  await page.getByRole('checkbox', { name: '确认变更项目业务状态' }).check()
  await page.getByRole('button', { name: '更新业务状态' }).click()
  await expect(page.getByText('已完成', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '更改业务状态' }).click()
  await expect(status.getByRole('option')).toHaveText(['选择状态', '进行中'])
  await page.screenshot({ path: testInfo.outputPath('completed-reopen-desktop.png'), fullPage: true })
  await status.selectOption('IN_PROGRESS')
  await page.getByRole('checkbox', { name: '确认变更项目业务状态' }).check()
  await page.getByRole('button', { name: '更新业务状态' }).click()
  await expect(page.getByText('进行中', { exact: true })).toBeVisible()
  expect(writes.map(({ body, match }) => ({ body, match }))).toEqual([
    { body: { businessStatus: 'COMPLETED', note: '已核对交付成果', confirmed: true, managementVersion: '3', ownerSetVersion: '1' }, match: '"v3"' },
    { body: { businessStatus: 'IN_PROGRESS', note: null, confirmed: true, managementVersion: '4', ownerSetVersion: '1' }, match: '"v4"' },
  ])
  state.relationship = 'READER'
  await page.getByRole('button', { name: '刷新项目状态' }).click()
  await expect(page.getByText('当前账号没有项目设置权限。')).toBeVisible()
  await expect(page.getByRole('navigation', { name: '项目详情导航' }).getByRole('link', { name: '设置' })).toHaveCount(0)
  await expect(status).toHaveCount(0)
})

test('long-term completion reviews exact outstanding tasks without a percentage or a required note', async ({ page }) => {
  const { state, writes, reviewReads } = await stateFixture(page)
  Object.assign(state, { projectType: 'LONG_TERM', businessStatus: 'IN_PROGRESS', relationship: 'OWNER' })
  await page.goto(`/projects/${id}`)
  await settings(page)
  await page.getByRole('button', { name: '更改业务状态' }).click()
  await page.getByLabel('选择新业务状态').selectOption('PAUSED')
  expect(reviewReads).toEqual([])
  await page.getByLabel('选择新业务状态').selectOption('COMPLETED')
  const review = page.getByRole('region', { name: '项目完成核对' })
  await expect(review).toContainText('项目仍有 2 项未完成任务。')
  await expect(review).not.toContainText('%')
  await expect(review.getByRole('link', { name: '查看未完成任务 →' })).toHaveAttribute('href', `/projects/${id}?tab=tasks&completion=OUTSTANDING`)
  expect(reviewReads).toEqual(['?page=1&limit=1&completion=OUTSTANDING'])
  await page.getByRole('checkbox', { name: '确认变更项目业务状态' }).check()
  await page.getByRole('button', { name: '更新业务状态' }).click()
  const header = page.locator('header').filter({ has: page.getByRole('navigation', { name: '项目详情导航' }) })
  await expect(header.getByText('长期型', { exact: true })).toBeVisible()
  await expect(header.getByText('已完成', { exact: true })).toBeVisible()
  expect(writes.map(write => write.body)).toEqual([{ confirmed: true, businessStatus: 'COMPLETED', note: null, managementVersion: '3', ownerSetVersion: '1' }])
})

test('list filters scope queries without converting unclassified records into an initial state', async ({ page }, testInfo) => {
  await browserLoginFixture(page)
  const requested: string[] = []
  await page.route('**/api/v1/projects?*', (route) => {
    const query = new URL(route.request().url()).searchParams
    const type = query.get('projectType'), status = query.get('businessStatus')
    requested.push(`${type}:${status}`)
    const base = { projectId: id, summary: null, lifecycle: 'ACTIVE', visibility: 'MEMBER_VISIBLE', createdAt: now }
    const items = [
      { ...base, name: '存量未分类项目', projectType: null, businessStatus: null },
      { ...base, projectId: operationId, name: '工程建设项目', projectType: 'ENGINEERING', businessStatus: 'IN_PROGRESS' },
    ].filter(item => (!type || (item.projectType ?? 'UNCLASSIFIED') === type) && (!status || (item.businessStatus ?? 'UNCLASSIFIED') === status))
    return route.fulfill({ json: { data: { items, nextCursor: null } } })
  })
  await page.goto('/projects')
  const type = page.getByRole('combobox', { name: '类型', exact: true })
  const status = page.getByRole('combobox', { name: '业务状态', exact: true })
  await type.selectOption('ENGINEERING')
  await status.selectOption('IN_PROGRESS')
  await expect(page.getByRole('heading', { name: '工程建设项目' })).toBeVisible()
  await type.selectOption('UNCLASSIFIED')
  await status.selectOption('UNCLASSIFIED')
  await expect(page.getByRole('heading', { name: '工程建设项目' })).toHaveCount(0)
  await expect(page.getByRole('heading', { name: '存量未分类项目' })).toBeVisible()
  expect(requested).toEqual(expect.arrayContaining(['ENGINEERING:IN_PROGRESS', 'UNCLASSIFIED:UNCLASSIFIED']))
  await page.screenshot({ path: testInfo.outputPath('unclassified-list-filter.png'), fullPage: true })
})
