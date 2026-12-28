import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { principalId } from '../fixtures/servers'
import { browserLoginFixture, captureCommand, holdReply, lostLoginCases, newLoginRef, pauseTabRecheck, restoreFixtureLogin } from '../fixtures/browser-login'
import type { CapturedCommand } from '../fixtures/browser-login'
import { impactReading, inspectImpact } from '../fixtures/operation-impact'

const projectId = '019a0000-0000-7000-8000-000000000024'
const operationId = '019a0000-0000-7000-8000-000000000025'
const project = { name: '仅原登录可恢复的项目 🌱', summary: '原简介\n第二行', projectType: 'ENGINEERING', businessStatus: 'PREPARING', confirmed: true }
const until = '2027-01-12T00:00:00Z'
const receipt = { operationId, projectId, targetId: projectId, action: 'PROJECT_CREATED', outcome: 'SUCCEEDED', acceptedAt: '2026-11-14T12:00:00Z', repeated: true, notificationStatus: 'INTENT_RECORDED' }
const eligibilityLabel = '重新检查创建资格'
const createLabel = '创建项目'
const retryLabel = '重试原操作'
const lookupLabel = '查询原创建结果'
const projectNameLabel = /项目名称/
const newProjectLabel = /新建项目/

async function enter(page: Page) {
  const login = await browserLoginFixture(page)
  const activity = { eligibility: 'open' as 'open' | 'suspended' | 'unavailable', checks: 0, firstReply: undefined as Promise<void> | undefined, receiptAvailable: false }
  const writes: CapturedCommand[] = []
  const lookups: (string | undefined)[] = []
  await page.route('**/api/v1/me/project-creation', (route) => {
    activity.checks++
    if (activity.eligibility === 'unavailable') return route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } })
    const suspended = activity.eligibility === 'suspended'
    return route.fulfill({ json: { data: { member: true, creationSuspended: suspended, restrictionUntil: suspended ? until : null } } })
  })
  await page.route('**/api/v1/projects', async (route) => {
    writes.push(captureCommand(route))
    if (writes.length === 1) {
      await activity.firstReply
      return route.abort('connectionreset')
    }
    return route.fulfill({ json: { data: receipt } })
  })
  await page.route('**/api/v1/projects?*', (route) => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  await page.route(`**/api/v1/projects/${projectId}`, (route) => route.fulfill({
    headers: { ETag: '"v0"' }, json: { data: { projectId, name: project.name, summary: project.summary, projectType: project.projectType, businessStatus: project.businessStatus, revision: '0' } },
  }))
  await page.route(`**/api/v1/projects/${projectId}/authority`, (route) => route.fulfill({
    json: { data: { projectId, managementVersion: '0', ownerSetVersion: '1', owner: true, relationship: 'OWNER', memberManage: true, mutable: true, platformReview: false, profileUpdate: true, readable: true, businessStatusManage: true } },
  }))
  await page.route('**/api/v1/me/project-operations/by-key', (route) => {
    lookups.push(route.request().headers()['idempotency-key'])
    if (activity.receiptAvailable) return route.fulfill({ json: { data: receipt } })
    return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })
  await page.goto('/projects')
  return { login, activity, writes, lookups }
}

async function confirmCreation(page: Page) {
  await page.getByRole('button', { name: newProjectLabel }).click()
  const modal = page.getByRole('dialog')
  await modal.getByLabel(projectNameLabel).fill(project.name)
  await modal.getByLabel(/简介/).fill(project.summary)
  await modal.getByRole('combobox', { name: '项目类型' }).selectOption(project.projectType)
  await expect(modal.getByRole('combobox', { name: '初始状态' })).toHaveValue('PREPARING')
  await modal.getByRole('checkbox', { name: /确认创建项目/ }).check()
}

test('returning as the same login keeps an in-flight creation recoverable by its original key', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 375, height: 812 })
  const { login, activity, writes, lookups } = await enter(page)
  const initialReply = holdReply()
  activity.firstReply = initialReply.wait
  await confirmCreation(page)
  await page.getByRole('button', { name: createLabel, exact: true }).click()
  await expect.poll(() => writes.length).toBe(1)
  const [first] = writes
  expect(first).toEqual({ path: '/api/v1/projects', body: project, key: expect.stringMatching(/^[0-9a-f-]{36}$/) })
  expect(activity.checks).toBe(1)

  const resumeAuth = await pauseTabRecheck(page, login)
  const proofReply = holdReply()
  login.inventoryReply = proofReply.wait
  const restart = page.getByRole('button', { name: retryLabel })
  const readReceipt = page.getByRole('button', { name: lookupLabel })
  await expect(page.getByText(project.name, { exact: false })).toHaveCount(0)
  resumeAuth()
  await expect(page.getByText('正在确认原浏览器登录…')).toBeVisible()
  await expect(page.getByText(project.name, { exact: false })).toHaveCount(0)
  await expect(page.getByLabel(projectNameLabel)).toHaveCount(0)
  await expect(restart).toHaveCount(0)
  expect(writes).toEqual([first]); expect(lookups).toEqual([])
  proofReply.release()

  await expect(page.getByText(project.name, { exact: false })).toBeVisible()
  await expect(restart).toBeDisabled()
  initialReply.release()
  await page.screenshot({ path: testInfo.outputPath('project-recovery-mobile.png'), fullPage: true })
  await readReceipt.click()
  await expect(page.getByRole('alert')).toContainText('尚未取得原创建回执')
  expect(lookups).toEqual([first!.key]); expect(writes).toEqual([first])
  await expect(restart).toBeDisabled()
  await page.getByRole('checkbox', { name: '确认仅重试同一创建操作。' }).check()
  await restart.click()
  await expect(page.getByRole('heading', { name: project.name, exact: true })).toBeVisible()
  await expect(page).toHaveURL(`/projects/${projectId}`)
  expect(writes).toEqual([first, first])
})

test('a recovered creation receipt is looked up explicitly without a second write', async ({ page }) => {
  const { login, activity, writes, lookups } = await enter(page)
  activity.receiptAvailable = true
  await confirmCreation(page)
  await page.getByRole('button', { name: createLabel, exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('项目创建结果未确认')
  const resume = await pauseTabRecheck(page, login)
  resume()
  const lookup = page.getByRole('button', { name: lookupLabel })
  await expect(lookup).toBeEnabled()
  expect(lookups).toEqual([])
  await lookup.click()
  await expect(page.getByRole('heading', { name: project.name, exact: true })).toBeVisible()
  await expect(page).toHaveURL(`/projects/${projectId}`)
  expect(lookups).toEqual([writes[0]!.key]); expect(writes).toHaveLength(1)
})

for (const { label, change } of lostLoginCases) {
  test(`an interrupted project command is erased on ${label}`, async ({ page }) => {
    const { login, writes, lookups } = await enter(page)
    await confirmCreation(page)
    await page.getByRole('button', { name: createLabel, exact: true }).click()
    await expect(page.getByRole('alert')).toContainText('项目创建结果未确认')
    const original = page.getByText(project.name, { exact: false })
    const lookup = page.getByRole('button', { name: lookupLabel })
    await expect(original).toBeVisible()
    const resume = await pauseTabRecheck(page, login)
    Object.assign(login, change)
    await expect(original).toHaveCount(0)
    resume()
    if (login.expired) await expect(page.getByRole('heading', { name: '当前登录已失效' })).toBeVisible()
    else await expect(page.getByRole('heading', { name: '项目', exact: true })).toBeVisible()
    await expect(lookup).toHaveCount(0)
    await expect(original).toHaveCount(0)

    await restoreFixtureLogin(page, login)
    await expect(page.getByRole('button', { name: newProjectLabel })).toBeVisible()
    if (!await page.getByRole('dialog').isVisible()) await page.getByRole('button', { name: newProjectLabel }).click()
    await expect(page.getByLabel(projectNameLabel)).toHaveValue('')
    await expect(lookup).toHaveCount(0)
    await expect(page.getByRole('button', { name: retryLabel })).toHaveCount(0)
    expect(writes).toHaveLength(1); expect(lookups).toEqual([])
  })
}

test('creation refuses to send a form checked under a replaced login', async ({ page }) => {
  const { login, writes } = await enter(page)
  await confirmCreation(page)
  login.reference = newLoginRef
  await page.getByRole('button', { name: createLabel, exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('无法确认仍是原浏览器登录')
  await expect(page.getByLabel(projectNameLabel)).toHaveCount(0)
  await expect(page.getByRole('button', { name: createLabel, exact: true })).toHaveCount(0)
  await page.getByRole('button', { name: eligibilityLabel }).click()
  await expect(page.getByLabel(projectNameLabel)).toHaveValue('')
  expect(writes).toEqual([])
})

test('creation shows the restriction deadline and a failed eligibility read cannot submit', async ({ page }, testInfo) => {
  const { activity, writes } = await enter(page)
  const eligibility = page.getByRole('button', { name: eligibilityLabel, exact: true })
  const create = page.getByRole('button', { name: createLabel, exact: true })
  activity.eligibility = 'suspended'
  await page.getByRole('button', { name: newProjectLabel }).click()
  await expect(page.getByText('当前项目创建资格受限', { exact: false })).toBeVisible()
  await expect(page.getByText(/限制截止于.*2027/)).toBeVisible()
  await expect(page.getByLabel(projectNameLabel)).toHaveCount(0)
  await expect(create).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('project-restriction-desktop.png'), fullPage: true })

  activity.eligibility = 'unavailable'
  await eligibility.click()
  await expect(page.getByRole('alert')).toContainText('当前项目创建资格尚未确认')
  await expect(page.getByText(/限制截止于/)).toHaveCount(0)
  await expect(create).toHaveCount(0)
  expect(writes).toEqual([])
})

test('project management still opens a selected manageable project without a creation check', async ({ page }) => {
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ json: { data: {
    entry: { principalId, relationship: 'MEMBER', administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } },
    sections: { MANAGEMENT: { status: 'DATA', items: [{ id: principalId, title: 'PROJECT' }] } },
  } } }))
  const { activity } = await enter(page)
  await page.route('**/api/v1/projects?*', (route) => {
    if (new URL(route.request().url()).searchParams.get('relationship') !== 'MANAGEABLE')
      return route.fallback()
    return route.fulfill({ json: { data: { items: [{ projectId, name: '可管理项目', summary: null, lifecycle: 'ACTIVE', visibility: 'PROJECT_PRIVATE', createdAt: '2026-11-14T12:00:00Z' }], nextCursor: null } } })
  })
  await expect(page.getByRole('link', { name: '项目管理', exact: true })).toHaveCount(0)
  await page.getByRole('navigation', { name: '项目目录视图' }).getByRole('link', { name: '项目广场' }).click()
  await page.getByLabel('项目关系').selectOption('MANAGEABLE')
  const governanceLink = page.getByRole('link', { name: '检查项目治理' })
  await expect(governanceLink).toHaveAttribute('href', `/manage/projects?project=${projectId}`)
  await governanceLink.click()
  await expect(page.getByRole('button', { name: '检查所选项目治理与当前权限' })).toBeVisible()
  await expect(page.getByRole('button', { name: eligibilityLabel, exact: true })).toHaveCount(0)
  expect(activity.checks).toBe(0)
})

test('project archive and deletion show different owner impact and retain the original archive key on ambiguity', async ({ page }) => {
  await browserLoginFixture(page)
  const path = `/api/v1/projects/${projectId}`
  let archived = false
  let archiveKey: string | undefined
  let deletions = 0
  const originalArchive = {
    ...receipt, action: 'PROJECT_ARCHIVED', targetId: null, outcome: 'SUCCEEDED',
  }
  const versions = () => ({ projectId, managementVersion: archived ? '1' : '0', ownerSetVersion: '0' })
  await page.route(`**${path}/governance`, route => route.fulfill({
    headers: { ETag: `"v${versions().managementVersion}"` },
    json: { data: { ...versions(), lifecycle: archived ? 'ARCHIVED' : 'ACTIVE', archiveReason: null, visibility: 'PROJECT_PRIVATE', visitorAdmission: true, suspension: { imposed: false, until: null } } },
  }))
  await page.route(`**${path}/authority`, route => route.fulfill({ json: { data: {
    ...versions(), relationship: 'OWNER', readable: true, mutable: !archived, memberManage: !archived, profileUpdate: !archived, owner: true, platformReview: false,
  } } }))
  await page.route(`**${path}/archive-impact`, route => route.fulfill({ json: impactReading('PROJECT_ARCHIVE', projectId, projectId, ['0', '0'], [
    { code: 'PROJECT_ARCHIVE', kind: 'CHANGE' },
    { code: 'PROJECT_ARCHIVE_RETAINS_RELATIONSHIPS', kind: 'PRESERVED' },
    { code: 'PROJECT_AUDIENCE_TOTALS', kind: 'UNKNOWN' },
  ]) }))
  await page.route(`**${path}/archive`, route => {
    expect(archiveKey).toBeUndefined()
    archiveKey = route.request().headers()['idempotency-key']
    expect(archiveKey).toMatch(/^[a-f0-9-]{36}$/)
    expect(route.request().headers()['if-match']).toBe('"v0"')
    archived = true
    return route.abort('connectionreset')
  })
  await page.route('**/api/v1/me/project-operations/by-key', route => {
    expect(route.request().headers()['idempotency-key']).toBe(archiveKey)
    return route.fulfill({ json: { data: originalArchive } })
  })
  await page.route(`**${path}/deletion`, route => {
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: '"v1"' }, json: { data: { ...versions(), deletion: null } } })
    deletions++
    expect(route.request().headers()['if-match']).toBe('"v1"')
    expect(route.request().headers()['idempotency-key']).not.toBe(archiveKey)
    return route.fulfill({ json: { data: { ...receipt, action: 'PROJECT_DELETION_REQUEST', outcome: 'WAITING' } } })
  })
  await page.route(`**${path}/deletion-impact`, route => route.fulfill({ json: impactReading('PROJECT_DELETE', projectId, projectId, ['1', '0'], [
    { code: 'START_30_DAY_WAIT', kind: 'CHANGE' },
    { code: 'PROJECT_DELETE_RETAINS_INDEPENDENT_RECORDS', kind: 'PRESERVED' },
    { code: 'DELETION_CHILD_TOTALS', kind: 'UNKNOWN' },
  ]) }))
  await page.goto(`/manage/projects?project=${projectId}`)
  const governance = page.getByRole('button', { name: '检查所选项目治理与当前权限' })
  await governance.click()
  await page.getByLabel('负责人设置操作').selectOption('ARCHIVE')
  await inspectImpact(page)
  await expect(page.getByText(/项目转为只读，不启动删除/)).toBeVisible()
  await expect(page.getByText('没有经过授权核实的读者或子内容总数')).toBeVisible()
  expect(archiveKey).toBeUndefined()
  await page.getByRole('checkbox', { name: /确认对已检查版本执行所选设置/ }).check()
  await page.getByRole('button', { name: '明确提交负责人项目设置' }).click()
  await page.getByRole('button', { name: '按原操作键只读检查项目设置' }).click()
  await expect(page.getByText(/原设置回执 PROJECT_ARCHIVED/)).toBeVisible()

  await governance.click()
  await page.getByRole('button', { name: '检查项目永久删除请求' }).click()
  await inspectImpact(page)
  await expect(page.getByText(/建立独立的 30 天删除请求/)).toBeVisible()
  await expect(page.getByText('未核实未来执行时的子项范围与数量')).toBeVisible()
  expect(deletions).toBe(0)
  await page.getByRole('checkbox', { name: /确认对已检查的精确项目/ }).check()
  await page.getByRole('button', { name: '明确提交项目删除治理' }).click()
  await expect(page.getByText(/PROJECT_DELETION_REQUEST/)).toBeVisible()
  expect(deletions).toBe(1)
})
