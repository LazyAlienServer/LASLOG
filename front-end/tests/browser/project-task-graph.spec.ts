import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import type { GraphView } from '../../app/utils/project-task-graph'
import { browserLoginFixture, holdReply, newLoginRef, returnToTab } from '../fixtures/browser-login'
import { principalId } from '../fixtures/servers'

const project = '7dd5548e-082d-459d-8bd4-9aa5cabb0400'
const prepare = '7dd5548e-082d-459d-8bd4-9aa5cabb0401'
const build = '7dd5548e-082d-459d-8bd4-9aa5cabb0402'
const inspect = '7dd5548e-082d-459d-8bd4-9aa5cabb0403'
const independent = '7dd5548e-082d-459d-8bd4-9aa5cabb0404'
const stage = '7dd5548e-082d-459d-8bd4-9aa5cabb0405'
const route = `/projects/${project}/graph`
const api = new RegExp(`/api/v1/projects/${project}/tasks/graph(?:\\?|$)`)
const data: GraphView = {
  projectId: project, projectName: '中央车站建设', projectType: 'ENGINEERING', archived: false,
  groups: [{ stageId: stage, title: '实装' }], limitExceeded: null,
  graph: {
    nodes: [
      { taskId: prepare, title: '地基准备', state: 'COMPLETED', stageId: null },
      { taskId: build, title: '车站施工', state: 'IN_PROGRESS', stageId: stage },
      { taskId: inspect, title: '布线验收', state: 'TODO', stageId: null },
      { taskId: independent, title: '补充仓储材料', state: 'BLOCKED', stageId: null },
    ],
    edges: [{ taskId: build, prerequisiteId: prepare }, { taskId: inspect, prerequisiteId: build }],
  },
}

async function signedIn(page: Page) {
  const login = await browserLoginFixture(page)
  await page.route(`**/api/v1/projects/${project}`, handler => handler.fulfill({
    headers: { ETag: '"v1"' },
    json: { data: { projectId: project, name: data.projectName, summary: null, revision: '1', projectType: 'ENGINEERING', businessStatus: 'IN_PROGRESS' } },
  }))
  await page.route(`**/api/v1/projects/${project}/authority`, handler => handler.fulfill({ json: { data: {
    projectId: project, relationship: 'MEMBER', managementVersion: '1', ownerSetVersion: '1',
    readable: true, mutable: true, owner: false, memberManage: false, profileUpdate: false,
    platformReview: false, classificationAvailable: false, businessStatusManage: false,
  } } }))
  return login
}

test('generated graph loads on demand with directional keyboard navigation and readable relationships', async ({ page }, info) => {
  const login = await signedIn(page)
  let reads = 0
  let denied = false
  await page.route(api, handler => {
    reads++
    return denied
      ? handler.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
      : handler.fulfill({ json: { data } })
  })
  await page.setViewportSize({ width: 1366, height: 768 })
  await page.goto(`/projects/${project}`)
  await expect(page.getByRole('heading', { name: data.projectName, exact: true })).toBeVisible()
  expect(reads).toBe(0)
  await page.goto(route)
  const canvas = page.getByRole('region', { name: '任务网络画布' })
  const a = canvas.getByRole('button', { name: /地基准备，已完成/ })
  const b = canvas.getByRole('button', { name: /车站施工，进行中/ })
  await expect(a).toBeVisible()
  await expect(b).toBeVisible()
  await expect(page.getByText('显示 4 / 4 个已读取任务 · 2 条可见关联')).toBeVisible()
  await expect.poll(async () => {
    const box = await a.boundingBox()
    return box ? box.y + box.height : Infinity
  }).toBeLessThan(768)
  await page.screenshot({ path: info.outputPath('graph-desktop-first-view.png') })
  await a.focus()
  await page.keyboard.press('ArrowRight')
  await expect(b).toBeFocused()
  const inspector = page.getByRole('complementary', { name: '选定任务' })
  await expect(inspector.getByRole('link', { name: '查看任务详情' })).toHaveAttribute('href', `/projects/${project}?tab=tasks&task=${build}`)
  await expect(inspector.getByRole('link', { name: /地基准备.*已完成/ })).toBeVisible()
  await expect(inspector.getByRole('link', { name: /布线验收.*待处理/ })).toBeVisible()
  await page.screenshot({ path: info.outputPath('graph-desktop.png'), fullPage: true })
  await inspector.getByRole('button', { name: '聚焦直接关联' }).click()
  await expect(canvas.getByRole('button', { name: /补充仓储材料/ })).toHaveCount(0)
  await page.getByRole('button', { name: '取消聚焦' }).click()
  await page.getByRole('searchbox', { name: '搜索任务标题' }).fill('仓储')
  await expect(canvas.getByRole('button', { name: /补充仓储材料/ })).toBeVisible()
  await page.getByRole('combobox', { name: '任务状态' }).selectOption('COMPLETED')
  await expect(page.getByText('没有任务符合当前筛选条件。')).toBeVisible()
  await page.getByRole('combobox', { name: '任务状态' }).selectOption('')
  await page.getByRole('searchbox', { name: '搜索任务标题' }).clear()
  await page.getByRole('button', { name: '切换到关系列表' }).click()
  await expect(canvas).toBeHidden()
  const list = page.getByRole('list', { name: '任务依赖关系列表' })
  const row = list.locator('details').filter({ has: page.locator('summary').filter({ hasText: '车站施工' }) })
  await row.locator('summary').click()
  await expect(row.getByRole('region', { name: '前置任务' }).getByRole('link', { name: /地基准备/ })).toBeVisible()
  await expect(row.getByRole('region', { name: '后续任务' }).getByRole('link', { name: /布线验收/ })).toBeVisible()
  expect(reads).toBe(1)

  // A new login for the same subject may no longer have the project's membership.
  denied = true
  login.reference = newLoginRef
  await page.route('**/api/auth/session', handler => handler.fulfill({ json: { authenticated: true, user: { sub: principalId, username: '同账号的新登录' } } }))
  await returnToTab(page)
  await expect(page.getByRole('link', { name: /同账号的新登录/ })).toBeVisible()
  await expect(page.getByRole('alert')).toContainText('当前不可访问')
  await expect(page.getByText(data.projectName, { exact: true })).toHaveCount(0)
  expect(reads).toBe(2)
})

test('a held graph read cannot republish under a replaced login for the same account', async ({ page }) => {
  const login = await signedIn(page)
  const held = holdReply(), entered = holdReply()
  let holdNext = false
  let denied = false
  await page.route(api, async route => {
    if (holdNext) {
      holdNext = false
      entered.release()
      await held.wait
      return route.fulfill({ json: { data } }).catch(() => {}) // The old request must have been aborted.
    }
    if (denied) return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
    return route.fulfill({ json: { data } })
  })
  await page.goto(route)
  const node = page.getByRole('button', { name: /车站施工，进行中/ })
  await expect(node).toBeVisible()
  holdNext = true
  await page.getByRole('button', { name: '刷新', exact: true }).click()
  await entered.wait
  const canceled = page.waitForEvent('requestfailed', request => api.test(request.url()))
  try {
    login.reference = newLoginRef
    denied = true
    await returnToTab(page)
    await expect(page.getByRole('alert')).toContainText('当前不可访问')
    expect((await canceled).failure()?.errorText).toContain('ERR_ABORTED')
  } finally {
    held.release()
  }
  await expect(node).toHaveCount(0)
  await expect(page.getByText(data.projectName, { exact: true })).toHaveCount(0)
})

test.describe('touch and bounded scopes', () => {
  test.use({ viewport: { width: 375, height: 812 }, isMobile: true, hasTouch: true, reducedMotion: 'reduce' })

  test('opens a focused graph, pinches in fullscreen and clears the view on access loss', async ({ page }, info) => {
    await signedIn(page)
    let denied = false
    await page.route(api, handler => {
      const query = new URL(handler.request().url()).searchParams
      expect(query.get('taskId')).toBe(build)
      expect(query.get('neighbors')).toBe('true')
      const graph = { ...data.graph!, nodes: data.graph!.nodes.filter(node => node.taskId !== independent) }
      return denied
        ? handler.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
        : handler.fulfill({ json: { data: { ...data, graph } } })
    })
    await page.goto(`${route}?focus=${build}`)
    await expect(page.getByRole('combobox', { name: '阶段范围' })).toHaveValue('focused')
    await expect(page.getByRole('checkbox', { name: '包含直接关联任务' })).toBeChecked()
    const view = page.getByRole('complementary', { name: '选定任务' })
    await expect(view.getByRole('heading', { name: '车站施工' })).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    const screen = page.getByRole('dialog', { name: '依赖图谱全屏' })
    await page.getByRole('button', { name: '全屏', exact: true }).tap()
    await expect(screen).toBeVisible()
    const canvas = screen.getByRole('region', { name: '任务网络画布' })
    const scale = screen.getByLabel('缩放比例')
    await expect(scale).toHaveText('100%')
    const focused = canvas.getByRole('button', { name: /车站施工，进行中/ })
    await expect(focused).toBeInViewport({ ratio: 1 })
    expect((await focused.boundingBox())?.height).toBeGreaterThanOrEqual(44)
    await page.screenshot({ path: info.outputPath('graph-mobile-first-fullscreen.png') })
    const box = await canvas.boundingBox()
    expect(box).not.toBeNull()
    const client = await page.context().newCDPSession(page)
    const x = box!.x + box!.width / 2, y = box!.y + box!.height / 2
    const before = Number.parseInt(await scale.innerText())
    await client.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: x - 25, y, id: 1 }, { x: x + 25, y, id: 2 }] })
    await client.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x: x - 60, y, id: 1 }, { x: x + 60, y, id: 2 }] })
    await client.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    await expect.poll(async () => Number.parseInt(await scale.innerText())).toBeGreaterThan(before)
    const pinched = await scale.innerText()
    await page.screenshot({ path: info.outputPath('graph-mobile-pinch.png') })
    await screen.getByRole('button', { name: '退出全屏' }).tap()
    await expect(screen).toBeHidden()
    await expect(page.getByLabel('缩放比例')).toHaveText(pinched)
    await page.getByRole('combobox', { name: '任务状态' }).selectOption('IN_PROGRESS')
    await expect(page.getByLabel('缩放比例')).toHaveText(pinched)
    await page.getByRole('combobox', { name: '任务状态' }).selectOption('')
    await page.getByRole('button', { name: '全屏', exact: true }).tap()
    await screen.getByRole('button', { name: '适应画布' }).tap()
    await expect.poll(async () => Number.parseInt(await scale.innerText())).toBeLessThan(100)
    await focused.tap()
    await expect(scale).toHaveText('100%')
    await screen.getByRole('button', { name: '放大图谱' }).tap()
    await screen.getByRole('button', { name: '按原大小居中当前任务' }).tap()
    await expect(scale).toHaveText('100%')
    await screen.getByRole('button', { name: '退出全屏' }).tap()
    denied = true
    await page.getByRole('button', { name: '刷新', exact: true }).tap()
    await expect(page.getByRole('alert')).toContainText('当前不可访问')
    await expect(page.getByText('车站施工')).toHaveCount(0)
    await expect(page.getByText(data.projectName)).toHaveCount(0)
  })

  test('a large project is incomplete rather than zero, and a narrower stage is labeled', async ({ page }) => {
    await signedIn(page)
    await page.route(api, handler => {
      const query = new URL(handler.request().url()).searchParams
      return handler.fulfill({ json: { data: query.get('stageId') === stage
        ? { ...data, graph: { nodes: data.graph!.nodes.slice(0, 2), edges: data.graph!.edges.slice(0, 1) } }
        : { ...data, graph: null, limitExceeded: 'NODES' } } })
    })
    await page.goto(route)
    await expect(page.getByText(/超过 200 个任务/)).toBeVisible()
    await expect(page.getByText('此范围没有任务。')).toHaveCount(0)
    await page.getByRole('combobox', { name: '阶段范围' }).selectOption(stage)
    await expect(page.getByText(/范围尚未应用.*整个项目/)).toBeVisible()
    await expect(page.getByText(/超过 200 个任务/)).toBeVisible()
    await page.getByRole('button', { name: '应用范围' }).tap()
    await expect(page.getByRole('combobox', { name: '阶段范围' })).toHaveValue(stage)
    await expect(page.getByRole('button', { name: '刷新', exact: true })).toBeVisible()
    await expect(page.getByText(/不代表项目中的全部关系/)).toBeVisible()
    await expect(page.getByText(/显示 2 \/ 2 个已读取任务/)).toBeVisible()
  })
})
