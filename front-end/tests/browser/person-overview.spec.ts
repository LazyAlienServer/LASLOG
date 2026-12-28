import { expect, test } from '@playwright/test'
import type { Page, Route } from '@playwright/test'
import { browserLoginFixture, holdReply, newSubject, pauseTabRecheck } from '../fixtures/browser-login'
import { principalId } from '../fixtures/servers'

const person = '019a0000-0000-7000-8000-000000000031'
const engineering = '019a0000-0000-7000-8000-000000000032'
const longTerm = '019a0000-0000-7000-8000-000000000033'
const noTasks = '019a0000-0000-7000-8000-000000000034'
const stage = '019a0000-0000-7000-8000-000000000035'
const workId = '019a0000-0000-7000-8000-000000000036'
const second = '019a0000-0000-7000-8000-000000000037'
const at = '2026-12-26T08:00:00Z'
const json = (route: Route, data: unknown) => route.fulfill({ json: { data } })
const work = { workId, title: '站台模型', summary: null, ownerType: 'PROJECT', projectName: '车站改造', state: 'PUBLISHED', firstPublishedAt: at, updatedAt: at, coverFileId: null, authors: [], authorCount: 0, tags: [], likes: null }
const project = { projectId: engineering, name: '车站改造', lifecycle: 'ACTIVE', projectType: 'ENGINEERING', businessStatus: 'IN_PROGRESS', relationship: 'OWNER', activityAt: at }
const archived = { ...project, projectId: longTerm, name: '旧观测站', lifecycle: 'ARCHIVED', projectType: 'LONG_TERM', businessStatus: 'COMPLETED', relationship: 'MEMBER' }
const profile = { principalId: person, handle: 'builder', displayName: '建造者', bio: '轨道建筑', relationship: 'MEMBER', administrator: false, hasAvatar: false, qq: '123456789', activity: { defaultGameName: 'VerifiedBuilder', playtimeSeconds: 3660 } }
const totals = { personalWorks: 1, participatingWorks: 2, projects: 2, receivedLikes: 7 }

async function fixture(page: Page) {
  const browser = await browserLoginFixture(page)
  await page.route(`**/api/v1/profiles/${person}`, route => json(route, profile))
  await page.route('**/api/v1/profiles/@builder', route => json(route, profile))
  await page.route(`**/api/v1/profiles/${person}/community-summary*`, (route) => {
    const previews = !new URL(route.request().url()).searchParams.has('preview')
    return json(route, { totals, works: previews ? [work] : [], projects: previews ? [project] : [] })
  })
  return browser
}

test('mobile profile keeps the same authorized identity across tabs with filtered protected project pages', async ({ page }, testInfo) => {
  await fixture(page)
  const catalogue: URLSearchParams[] = []
  const projects: URLSearchParams[] = []
  await page.route('**/api/v1/works/catalogue?*', (route) => {
    catalogue.push(new URL(route.request().url()).searchParams)
    return json(route, { items: [work], nextCursor: null })
  })
  await page.route(`**/api/v1/profiles/${person}/projects?*`, (route) => {
    const query = new URL(route.request().url()).searchParams
    projects.push(query)
    return json(route, query.has('cursor')
      ? { items: [{ ...archived, projectId: second, name: '已完成第二项目' }], nextCursor: null }
      : query.get('lifecycle') === 'ARCHIVED' ? { items: [archived], nextCursor: 'originalCursor' }
        : { items: [project, archived], nextCursor: null })
  })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/profiles/@builder')
  const navigation = page.getByRole('navigation', { name: '个人主页导航' })
  await expect(navigation.getByRole('link', { name: '概览', exact: true })).toHaveAttribute('aria-current', 'page')
  const statistics = page.locator('dl[aria-label="当前可见的社区参与统计"]')
  await expect(statistics.getByText('获得点赞').locator('..')).toContainText('7')
  await expect(statistics.getByText('参与创作').locator('..')).toContainText('2')
  await expect(page.getByText('VerifiedBuilder')).toBeVisible()
  await expect(page.getByText('QQ：123456789')).toBeVisible()
  await expect(page.getByRole('region', { name: '近期作品' }).getByRole('link', { name: work.title })).toHaveAttribute('href', `/works/${workId}`)
  expect(projects).toEqual([])
  expect(catalogue).toEqual([])
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('profile-overview-mobile.png'), fullPage: true })
  await page.setViewportSize({ width: 1280, height: 920 })
  await expect(page.getByRole('region', { name: '近期作品' })).toBeVisible()
  await expect(page.getByRole('region', { name: '参与项目' })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('profile-overview-desktop.png'), fullPage: true })
  await page.setViewportSize({ width: 375, height: 812 })
  await navigation.getByRole('link', { name: '作品', exact: true }).click()
  await expect(page).toHaveURL(/\/profiles\/@builder\?tab=works$/)
  await expect(page.getByRole('link', { name: work.title, exact: true })).toBeVisible()
  expect(catalogue[0]?.get('person')).toBe(person)
  expect(catalogue[0]?.get('state')).toBe('PUBLISHED')
  await navigation.getByRole('link', { name: '项目', exact: true }).click()
  await expect(page.getByRole('link', { name: project.name })).toBeVisible()
  await page.getByLabel('归档状态').selectOption('ARCHIVED')
  await expect(page.getByRole('link', { name: archived.name })).toBeVisible()
  await expect(page.getByRole('link', { name: project.name })).toHaveCount(0)
  await page.getByRole('button', { name: '下一页' }).click()
  await expect(page.getByRole('link', { name: '已完成第二项目' })).toBeVisible()
  await page.getByRole('button', { name: '重新读取项目' }).click()
  await expect(page.getByRole('link', { name: '已完成第二项目' })).toBeVisible()
  expect(projects.at(-1)?.get('cursor')).toBe('originalCursor')
  expect(projects.at(-1)?.get('lifecycle')).toBe('ARCHIVED')
  await expect(page.getByText('QQ：123456789')).toBeVisible()
})

test('switching to a visitor discards an old delayed summary and issues no profile read as the visitor', async ({ page }) => {
  const browser = await fixture(page)
  await page.route('**/api/v1/entry-state', route => json(route, {
    principalId: browser.subject, relationship: browser.subject === newSubject ? 'VISITOR' : 'MEMBER', administrator: false,
    revision: '0', initialization: { state: 'READY', missing: [] },
  }))
  const requested = holdReply()
  const leave = holdReply()
  const finished = holdReply()
  let attempts = 0
  await page.route(`**/api/v1/profiles/${person}/community-summary*`, async (route) => {
    attempts++
    requested.release()
    await leave.wait
    try { await json(route, { totals, works: [work], projects: [project] }) }
    finally { finished.release() }
  })
  await page.goto(`/profiles/${person}`)
  await requested.wait
  try {
    browser.subject = newSubject
    const resume = await pauseTabRecheck(page, browser)
    resume()
    await expect(page.getByText('平台访客不能直接查看社区资料或他人头像。')).toBeVisible()
  } finally { leave.release() }
  await finished.wait
  expect(attempts).toBe(1)
  await expect(page.getByRole('navigation', { name: '个人主页导航' })).toHaveCount(0)
  await expect(page.getByText('QQ：123456789')).toHaveCount(0)
  await expect(page.getByText(work.title)).toHaveCount(0)
})

test('workspace presents engineering progress, milestone activity and a genuine no-task state without foreign reads', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 1280, height: 1000 })
  const checkedAt = '2026-12-26T10:15:00Z'
  await page.clock.setFixedTime(new Date(checkedAt))
  await browserLoginFixture(page)
  const empty = { status: 'EMPTY', items: [] }
  const groups = ['PROJECT_INVITATION', 'OWNER_PROPOSAL', 'WORK_CREDIT', 'BUNDLE_CONSENT', 'ANNOUNCEMENT_ACK', 'POLL_VOTE']
    .map(kind => ({ kind, status: 'EMPTY', items: [], nextCursor: null }))
  const actions = { checkedAt, validUntil: null, business: { principalId, groups }, taskStatus: 'DATA', tasks: {
    total: 5, dueSoon: 2, overdue: 1,
    items: [
      { projectId: engineering, taskId: stage, title: '检查施工记录', projectName: '工程方案',
        state: 'BLOCKED', deadline: '2026-12-25T00:00:00Z', bucket: 'OVERDUE', hasUnfinishedPrerequisite: true },
      { projectId: engineering, taskId: noTasks, title: '复核路线', projectName: '工程方案',
        state: 'TODO', deadline: '2026-12-26T13:00:00Z', bucket: 'TODAY', hasUnfinishedPrerequisite: false },
      { projectId: longTerm, taskId: stage, title: '整理标记', projectName: '社区地图',
        state: 'TODO', deadline: '2026-12-27T00:00:00Z', bucket: 'UPCOMING', hasUnfinishedPrerequisite: false },
      { projectId: longTerm, taskId: noTasks, title: '校对地图', projectName: '社区地图',
        state: 'IN_PROGRESS', deadline: null, bucket: 'UNDATED_IN_PROGRESS', hasUnfinishedPrerequisite: false },
      { projectId: longTerm, taskId: engineering, title: '补写记录', projectName: '社区地图',
        state: 'TODO', deadline: null, bucket: 'OTHER', hasUnfinishedPrerequisite: false },
    ],
  } }
  await page.route('**/api/v1/minecraft/activity/overview?*', route => json(route, {
    overall: { status: 'COMPLETE', count: 1, roleCount: 2, observedAt: checkedAt }, servers: [],
  }))
  await page.route('**/api/v1/me/notifications/unread-count', route => json(route, '0'))
  const primary = { stageId: stage, title: '建筑施工', completedAt: null, tasks: { total: 5, completed: 3, percent: 60 } }
  const typed = (id: string, title: string, project: unknown) => ({ id, title, detail: 'ACTIVE', at, project })
  const readExtras: string[] = []
  const coverRequests: string[] = []
  const ownPublished = [{ id: workId, title: '社区观测记录', detail: 'PUBLISHED', at }]
  let totalsAvailable = true
  const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAEAAAAAkCAIAAAC2bqvFAAAA0ElEQVR4nNXWwQ2AIAyFYbZwCQfw7A4O4Qju5SROpCYmao0ItNL3kh4J+b8LJbTDqJxlnq6jvzBrAnW9FuBerwIg1JcDQOoLATj1JQCo+mwAWv3WkAEArM8AYNanAmDrkwDI9d8A8Po2/grh18cAFPWvAJb6HdB0vRhx+nmg8sR7JICrXgLo6m8AxvoTQFp/AHjrdwB1vQTQ1d8AjPUngLT+APDWN89NzFXvD9C/gZ4AkxfcDWC1f3wAhtvTAWC7+2sDzH8uVQF//LvqAX76Na6Ndskn3gouXwAAAABJRU5ErkJggg==', 'base64')
  const coverPath = `/api/v1/projects/${engineering}/media/cover/${stage}/thumbnail`
  const coldPath = `/api/v1/projects/${longTerm}/media/cover/${noTasks}/thumbnail`
  await page.route('**/api/v1/profiles/**', route => { readExtras.push(route.request().url()); return route.abort() })
  await page.route('**/api/v1/projects/**', (route) => {
    const request = new URL(route.request().url())
    const path = request.pathname + request.search
    if (path === coverPath || path === coldPath) {
      coverRequests.push(path)
      expect(route.request().method()).toBe('GET')
      return path === coverPath
        ? route.fulfill({ body: png, contentType: 'image/png' })
        : route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
    }
    readExtras.push(path)
    return route.abort()
  })
  await page.route('**/api/v1/overview/home*', route => json(route, {
    entry: { principalId, relationship: 'MEMBER', administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } },
    actions,
    sections: { PROFILE: { status: 'DATA', items: [{ id: principalId, title: '我的资料' }], summary: {
      bio: '在社区一起建设和记录。', projects: 5, works: totalsAvailable ? ownPublished.length : null, likes: totalsAvailable ? 4 : null,
    } },
      PROJECTS: { status: 'DATA', items: [
        typed(engineering, '工程方案', { type: 'ENGINEERING', businessStatus: 'IN_PROGRESS', relationship: 'OWNER', coverId: stage, ongoingTasks: null, progress: { projectId: engineering, projectType: 'ENGINEERING', lastActivity: at, primary, engineeringTasks: primary.tasks, overallPercent: 60 } }),
        typed(longTerm, '社区地图', { type: 'LONG_TERM', businessStatus: 'IN_PROGRESS', relationship: 'MEMBER', coverId: noTasks, ongoingTasks: 2, progress: { projectId: longTerm, projectType: 'LONG_TERM', lastActivity: at, primary, engineeringTasks: null, overallPercent: null } }),
        typed(noTasks, '新工程', { type: 'ENGINEERING', businessStatus: 'PREPARING', relationship: 'ADMINISTRATOR', ongoingTasks: null, progress: { projectId: noTasks, projectType: 'ENGINEERING', lastActivity: at, primary: null, engineeringTasks: { total: 0, completed: 0, percent: null }, overallPercent: null } }),
      ] }, IDENTITIES: { status: 'DATA', items: [{ id: stage, title: 'PREMIUM', detail: null, at, gameName: 'MapBuilder', defaultDisplay: true }] },
      MANAGEMENT: empty,
      WORKS: { status: 'DATA', items: ownPublished },
      SERVERS: { status: 'DATA', items: [{ id: stage, title: '社区主服', detail: 'NORMAL', at: null }] },
      ANNOUNCEMENTS: { status: 'DATA', items: [{ id: stage, title: '社区建设说明', detail: 'NORMAL', at }] },
    },
  }))
  const coldResponse = page.waitForResponse(response => new URL(response.url()).pathname === coldPath)
  await page.goto('/workspace')
  await expect(page.getByRole('progressbar', { name: '工程方案 总体任务进度' })).toHaveAttribute('value', '60')
  await expect(page.getByText('主要里程碑：建筑施工')).toBeVisible()
  await expect(page.getByText('进行中的任务：2')).toBeVisible()
  await expect(page.getByText('尚未设置任务')).toBeVisible()
  const engineeringCard = page.getByRole('article').filter({ has: page.getByRole('link', { name: '工程方案', exact: true }) })
  const longTermCard = page.getByRole('article').filter({ has: page.getByRole('link', { name: '社区地图', exact: true }) })
  await engineeringCard.scrollIntoViewIfNeeded()
  const thumbnail = engineeringCard.getByRole('img', { name: '项目封面' })
  await expect(thumbnail).toBeVisible()
  await expect(thumbnail).toHaveJSProperty('naturalWidth', 64)
  await longTermCard.scrollIntoViewIfNeeded()
  const missing = await coldResponse
  expect(missing.status()).toBe(404)
  expect([...coverRequests].sort()).toEqual([coverPath, coldPath].sort())
  await expect(longTermCard.getByRole('img', { name: '项目封面' })).toHaveCount(0)
  await expect(page.getByText('最近更新：2小时前')).toHaveCount(3)
  const tasks = page.getByRole('region', { name: '项目任务' })
  await expect(tasks.getByRole('listitem')).toHaveCount(5)
  await expect(tasks.getByRole('listitem').first()).toContainText('检查施工记录')
  await expect(tasks.getByRole('listitem').first()).toContainText('有未完成的前置任务')
  await expect(tasks.getByRole('listitem').last()).toContainText('补写记录')
  await expect(page.getByText('2 个角色', { exact: false })).toBeVisible()
  await expect(page.getByRole('progressbar')).toHaveCount(1)
  await expect(page.getByRole('link', { name: '1 作品' })).toHaveAttribute('href', '/works?relationship=MINE')
  await expect(page.getByRole('link', { name: '4 获赞' })).toBeVisible()
  expect(readExtras).toEqual([])
  const card = (name: string) => page.locator('section.surface-card').filter({
    has: page.getByRole('heading', { name, exact: true }),
  })
  await expect.poll(async () => {
    const [profile, announcements] = await Promise.all([card('个人信息').boundingBox(), card('社区公告').boundingBox()])
    return profile && announcements && {
      separateColumns: announcements.x > profile.x + profile.width,
      sameRow: Math.abs(announcements.y - profile.y) < 2,
    }
  }).toEqual({ separateColumns: true, sameRow: true })
  await page.getByRole('heading', { name: '工作台', exact: true }).scrollIntoViewIfNeeded()
  await page.screenshot({ path: testInfo.outputPath('workspace-project-summary-desktop.png'), fullPage: true })
  await page.setViewportSize({ width: 375, height: 812 })
  await expect(tasks.getByRole('listitem')).toHaveCount(5)
  await expect(thumbnail).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('workspace-project-summary-mobile.png'), fullPage: true })

  totalsAvailable = false
  await page.getByRole('button', { name: '重新检查入站状态' }).click()
  await expect(page.getByRole('link', { name: '社区观测记录', exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: '— 作品' })).toBeVisible()
  await expect(page.getByRole('link', { name: '— 获赞' })).toBeVisible()
})
