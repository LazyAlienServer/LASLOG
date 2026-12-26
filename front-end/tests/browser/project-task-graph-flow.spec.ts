import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { otherTaskTitle, projectId, projectWorkFixture, secondTaskId, stages, taskApi, taskId, taskProjectRoute, workStage, workTaskTitle } from '../fixtures/project-work'

const tasks = `${taskProjectRoute}?tab=tasks`
const graph = `${taskProjectRoute}/graph`

async function fixture(page: Page) {
  const work = await projectWorkFixture(page)
  const scopes: (string | null)[] = []
  await page.route(new RegExp(`${taskApi}/tasks/graph(?:\\?|$)`), route => {
    const params = new URL(route.request().url()).searchParams
    scopes.push(params.get('taskId'))
    if (params.get('taskId')) expect(params.get('neighbors')).toBe('true')
    return route.fulfill({ json: { data: {
      projectId, projectName: '滨水桥梁计划', projectType: 'ENGINEERING', archived: false, groups: stages,
      limitExceeded: null, graph: {
        nodes: [
          { taskId, title: workTaskTitle, state: 'TODO', stageId: workStage.stageId },
          { taskId: secondTaskId, title: otherTaskTitle, state: 'BLOCKED', stageId: null },
        ],
        edges: [{ taskId, prerequisiteId: secondTaskId }],
      },
    } } })
  })
  return { ...work, scopes }
}

test('the qualified task pane opens the lazy graph, then the selected node opens the original drawer', async ({ page }, info) => {
  const work = await fixture(page)
  await page.goto(`${tasks}&stage=${workStage.stageId}`)
  await expect(page.getByRole('link', { name: workTaskTitle })).toBeVisible()
  expect(work.scopes).toEqual([])
  await page.getByRole('link', { name: '查看依赖图谱' }).click()
  await expect(page).toHaveURL(graph)
  const canvas = page.getByRole('region', { name: '任务网络画布' })
  await canvas.getByRole('button', { name: new RegExp(workTaskTitle) }).click()
  await page.getByRole('link', { name: '查看任务详情' }).click()
  await expect(page).toHaveURL(`${tasks}&task=${taskId}`)
  const drawer = page.getByRole('dialog', { name: workTaskTitle })
  await expect(drawer.getByRole('heading', { name: '夜间施工' })).toBeVisible()
  await expect(drawer.getByText(workStage.title, { exact: true })).toBeVisible()
  expect(work.scopes).toEqual([null])
  await page.screenshot({ path: info.outputPath('graph-to-desktop-drawer.png') })
})

test.describe('on a touch device', () => {
  test.use({ viewport: { width: 375, height: 812 }, isMobile: true, hasTouch: true, reducedMotion: 'reduce' })

  test('the drawer starts with directions and states, and explicitly opens the task neighborhood', async ({ page }, info) => {
    const work = await fixture(page)
    await page.goto(`${tasks}&task=${taskId}`)
    const drawer = page.getByRole('dialog', { name: workTaskTitle })
    await expect(drawer.getByRole('heading', { name: '夜间施工' })).toBeVisible()
    expect(work.scopes).toEqual([])
    await drawer.getByText('任务关联', { exact: true }).tap()
    await expect(drawer.getByRole('button', { name: `${otherTaskTitle} · 受阻`, exact: true })).toBeVisible()
    expect(work.scopes).toEqual([])
    await drawer.getByRole('link', { name: '查看依赖图谱' }).tap()
    await expect(page).toHaveURL(`${graph}?focus=${taskId}`)
    const inspector = page.getByRole('complementary', { name: '选定任务' })
    await expect(inspector.getByRole('heading', { name: workTaskTitle })).toBeVisible()
    expect(work.scopes).toEqual([taskId])
    await page.screenshot({ path: info.outputPath('mobile-drawer-to-focused-graph.png'), fullPage: true })
  })
})
