import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { loginRef, newLoginRef } from '../fixtures/browser-login'
import { principalId, serverId } from '../fixtures/servers'

const other = 'f3411327-4a62-41ff-8277-c160586ea560'
const first = '13254809-8807-48df-b3be-8b849d233bc2'
const second = '13254809-8807-48df-b3be-8b849d233bc3'
const third = '13254809-8807-48df-b3be-8b849d233bc4'
const fourth = '13254809-8807-48df-b3be-8b849d233bc5'
const fifth = '13254809-8807-48df-b3be-8b849d233bc6'
const kinds = ['PROJECT_INVITATION', 'OWNER_PROPOSAL', 'WORK_CREDIT', 'BUNDLE_CONSENT', 'ANNOUNCEMENT_ACK', 'POLL_VOTE']
const groups = kinds.map(kind => ({ kind, status: 'EMPTY', items: [], nextCursor: null }))
const checkedAt = '2026-10-01T00:00:00Z'
const future = { projectId: serverId, taskId: first, title: '安装主线路', deadline: '2026-10-02T00:00:00Z' }
const past = { projectId: serverId, taskId: second, title: '核对旧图纸', deadline: '2026-09-30T00:00:00Z' }
function preview(principal: string, title: string | null, validUntil: string | null = null) {
  const defaults = { projectId: serverId, projectName: '当前项目', state: 'TODO', hasUnfinishedPrerequisite: false, deadline: null }
  return {
    business: { principalId: principal, groups }, taskStatus: title ? 'DATA' : 'EMPTY', checkedAt, validUntil,
    tasks: {
      total: title ? 6 : 0, dueSoon: title ? 2 : 0, overdue: title ? 1 : 0,
      items: title ? [
        { ...defaults, ...past, bucket: 'OVERDUE' },
        { ...defaults, taskId: fourth, title: '巡检今日进度', deadline: '2026-10-01T09:00:00Z', bucket: 'TODAY' },
        { ...defaults, ...future, title, bucket: 'UPCOMING', state: 'BLOCKED', hasUnfinishedPrerequisite: true },
        { ...defaults, taskId: third, title: '校对工单', state: 'IN_PROGRESS', bucket: 'UNDATED_IN_PROGRESS' },
        { ...defaults, taskId: fifth, title: '比较材料', bucket: 'OTHER' },
      ] : [],
    },
  }
}

function gate() {
  const { promise: stop, resolve } = Promise.withResolvers<undefined>()
  return { stop, release: () => resolve(undefined) }
}

async function fixture(page: Page) {
  const model = {
    principal: principalId, title: future.title as string | null, validUntil: null as string | null,
    actionReads: 0, fullReads: 0, sessions: 0, separateBusinessReads: 0,
    failure: 0, heldAction: null as ReturnType<typeof gate> | null,
    heldSession: null as ReturnType<typeof gate> | null,
  }
  await page.route('**/api/auth/session', async (route) => {
    model.sessions++
    if (model.heldSession) await model.heldSession.stop
    return route.fulfill({ json: { authenticated: true, user: { sub: model.principal, username: 'Task fixture' } } })
  })
  const entry = () => ({ principalId: model.principal, relationship: 'MEMBER', administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } })
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: entry() } }))
  const empty = { status: 'EMPTY', items: [] }
  const sections = { PROFILE: empty, IDENTITIES: empty, SERVERS: empty, PROJECTS: empty, WORKS: empty, ANNOUNCEMENTS: empty, MANAGEMENT: empty }
  await page.route('**/api/v1/overview/home*', async (route) => {
    const requested = new URL(route.request().url()).searchParams.get('sections')
    const actions = requested?.split(',').includes('ACTIONS') ? preview(model.principal, model.title, model.validUntil) : undefined
    if (requested === 'ACTIONS') {
      model.actionReads++
      if (model.heldAction) await model.heldAction.stop
      if (model.failure) return route.fulfill({ status: model.failure, json: { error: { code: model.failure === 403 ? 'ACCESS_DENIED' : 'TEMPORARY_OVERLOAD' } } })
    } else if (actions) model.fullReads++
    return route.fulfill({ json: { data: { entry: entry(), sections: requested === 'ACTIONS' ? {} : sections, actions } } })
  })
  await page.route('**/api/v1/me/action-items?*', (route) => {
    model.separateBusinessReads++
    return route.fulfill({ json: { data: { principalId: model.principal, groups } } })
  })
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({
    headers: { 'X-Inbox-Login': model.principal === principalId ? loginRef : newLoginRef }, json: { data: '0' },
  }))
  await page.route('**/api/v1/minecraft/activity/overview?*', route => route.fulfill({ json: { data: {
    overall: { status: 'COMPLETE', count: 0, roleCount: 0, observedAt: checkedAt }, servers: [],
  } } }))
  return model
}

async function visible(page: Page, isVisible: boolean) {
  await page.evaluate((isVisible) => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, value: isVisible ? 'visible' : 'hidden' })
    Object.defineProperty(document, 'hidden', { configurable: true, value: !isVisible })
    document.dispatchEvent(new Event('visibilitychange'))
  }, isVisible)
}

test('one authorized home call hydrates current tasks and the compact business preview', async ({ page }, testInfo) => {
  const m = await fixture(page)
  await page.setViewportSize({ width: 375, height: 825 })
  await page.goto('/workspace')
  const taskGroup = page.getByRole('region', { name: '项目任务' })
  await expect(taskGroup).toContainText('待完成 6')
  await expect(taskGroup).toContainText('即将到期 2')
  await expect(taskGroup).toContainText('已逾期 1')
  await expect(taskGroup.getByRole('link').filter({ hasNotText: '我的任务' })).toHaveText([
    past.title, '巡检今日进度', future.title, '校对工单', '比较材料',
  ])
  await expect(taskGroup.getByRole('listitem').filter({ hasText: '巡检今日进度' })).toContainText('今日截止')
  await expect(taskGroup.getByRole('listitem').filter({ hasText: '校对工单' })).toContainText('无截止时间')
  const blocked = taskGroup.getByRole('listitem').filter({ hasText: future.title })
  await expect(blocked).toContainText('当前项目')
  await expect(blocked).toContainText('受阻')
  await expect(blocked).toContainText('有未完成的前置任务')
  await expect(taskGroup.getByRole('link', { name: future.title })).toHaveAttribute('href', `/projects/${serverId}?tab=tasks&task=${first}`)
  await expect(taskGroup.getByRole('link', { name: '我的任务' })).toHaveAttribute('href', '/me/tasks')
  await expect(page.getByRole('button', { name: '待处理 0' })).toBeVisible()
  await expect(page.getByRole('button', { name: '待参与 0' })).toBeVisible()
  expect(m.fullReads).toBe(1)
  expect(m.actionReads).toBe(0)
  expect(m.separateBusinessReads).toBe(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('my-actions-mobile.png'), fullPage: true })
})

test('visibility and session recheck discard a late old task response', async ({ page }) => {
  await page.clock.install()
  const m = await fixture(page)
  await page.goto('/workspace')
  await expect(page.getByText(future.title)).toBeVisible()
  m.heldAction = gate()
  await page.clock.fastForward(60_100)
  await expect.poll(() => m.actionReads).toBe(1)
  await visible(page, false)
  await page.clock.fastForward(180_000)
  expect(m.actionReads).toBe(1)
  m.principal = other
  m.title = null
  m.heldSession = gate()
  const checks = m.sessions
  const home = m.fullReads
  await visible(page, true)
  await expect.poll(() => m.sessions).toBe(checks + 1)
  await expect(page.getByText(future.title)).toHaveCount(0)
  expect(m.fullReads).toBe(home)
  m.heldSession.release()
  m.heldSession = null
  await expect(page.getByRole('region', { name: '项目任务' })).toContainText('待完成 0')
  m.heldAction.release()
  m.heldAction = null
  await expect(page.getByText(future.title)).toHaveCount(0)
  await page.getByRole('link', { name: /人员目录/ }).click()
  await expect(page).toHaveURL(/\/people$/)
  await page.clock.fastForward(240_000)
  expect(m.actionReads).toBe(1)
})

test('regular failures use shared thresholds; authorization loss clears until explicit retry', async ({ page }) => {
  await page.clock.install()
  const m = await fixture(page)
  await page.goto('/workspace')
  await expect(page.getByText(future.title)).toBeVisible()
  m.failure = 503
  await page.clock.fastForward(60_100)
  await expect.poll(() => m.actionReads).toBe(1)
  await expect(page.getByText('暂未更新', { exact: false })).toHaveCount(0)
  await page.clock.fastForward(60_100)
  await expect(page.getByRole('button', { name: '重新读取待办' })).toBeVisible()
  await expect(page.getByText(future.title)).toBeVisible()
  m.failure = 403
  await page.getByRole('button', { name: '重新读取待办' }).click()
  await expect(page.getByText('暂时无法确认待办。', { exact: false })).toBeVisible()
  await expect(page.getByText(future.title)).toHaveCount(0)
  const failed = m.actionReads
  await page.clock.fastForward(300_000)
  expect(m.actionReads).toBe(failed)
  m.failure = 0
  m.title = '当前重新分配'
  await page.getByRole('button', { name: '重新读取', exact: true }).click()
  await expect(page.getByText('当前重新分配')).toBeVisible()
  await expect(page.getByText(future.title)).toHaveCount(0)
})

test('task notices show safe history and a pending read never blocks the real tasks route', async ({ page }) => {
  await fixture(page)
  let writes = 0
  const reading = gate()
  await page.route('**/api/v1/me/browser-sessions?*', route => route.fulfill({ json: { data: {
    observedAt: checkedAt, nextCursor: null, items: [],
    currentSession: { sessionRef: loginRef, current: true, persistent: false, revision: '0', createdAt: checkedAt, idleExpiresAt: future.deadline, absoluteExpiresAt: future.deadline },
  } } }))
  await page.route('**/api/v1/me/tasks?*', route => route.fulfill({ json: { data: { total: 1, items: [{
    ...future, stageId: null, stageTitle: null, projectName: '当前项目', priority: 'NORMAL', state: 'IN_PROGRESS',
    businessStatus: 'IN_PROGRESS', lifecycle: 'ACTIVE', createdAt: checkedAt, updatedAt: checkedAt,
  }] } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/me/notifications?*', route => route.fulfill({ json: { data: [
    { id: first, eventId: first, kind: 'PROJECT_TASK_OVERDUE', createdAt: checkedAt, readAt: null, title: 'Protected body' },
  ] } }))
  await page.route(`**/api/v1/me/notifications/${first}/read`, async (route) => {
    writes++
    expect(route.request().postDataJSON()).toEqual({ confirmed: true })
    expect(route.request().headers()['x-inbox-login']).toBe(loginRef)
    await reading.stop
    return route.fulfill({ status: 503, json: { error: { code: 'TEMPORARY_OVERLOAD' } } })
  })
  await page.goto('/notifications')
  await expect(page.getByText(/项目任务.+截止时间/)).toBeVisible()
  await expect(page.getByText('Protected body')).toHaveCount(0)
  expect(writes).toBe(0)
  try {
    await page.locator('a[href="/me/tasks"]').first().click()
    await expect(page).toHaveURL(/\/me\/tasks$/)
    await expect(page.getByRole('heading', { name: '我的任务', exact: true })).toBeVisible()
    await expect(page.getByRole('link', { name: future.title })).toHaveAttribute('href', `/projects/${serverId}?tab=tasks&task=${first}`)
    await expect(page.getByText('当前项目')).toBeVisible()
    await expect.poll(() => writes).toBe(1)
  } finally {
    reading.release()
  }
})
