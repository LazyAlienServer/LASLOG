import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'

const id = 'a3f13133-b3cf-4550-8f2a-a2a57bf2366a'
const work = 'b6bfa844-d7e0-47be-b6cd-39439da549f7'
const file = 'aa79fc60-8460-4caf-9e32-332168f45362'
const row = { id: work, kind: 'WORK', title: '私有存储测试作品', projectId: null, files: '1', bytes: '1024', imageFiles: '1', imageBytes: '1024' }
const slots = { active: 0, limit: 4, principalLimit: 2, completed: '0', failed: '0', bytes: '0', globalRejected: '0', principalRejected: '0' }
const snapshot = { ready: true, volume: null, downloads: 0, downloadLimit: 32, upload: slots, ordinary: { ...slots, limit: 24 }, preview: { ...slots, limit: 32 }, derivatives: { queued: 0, processing: 0, failed: '0', files: null, bytes: null } }

async function identity(page: Page, administrator: boolean) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Storage fixture' } } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}

test('admin can search and drill into only owner file routes, and an authorization failure clears the result', async ({ page }) => {
  await identity(page, true)
  let denied = false, previews = 0, nameSearch = false
  await page.route('**/api/v1/admin/storage/summary', route => denied
    ? route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
    : route.fulfill({ json: { data: snapshot } }))
  await page.route(/\/api\/v1\/admin\/storage\/resources\?/, (route) => {
    const params = new URL(route.request().url()).searchParams
    nameSearch ||= params.get('q') === '测试' && params.get('kind') === 'WORK'
    return route.fulfill({ json: { data: { items: [row], nextCursor: null } } })
  })
  await page.route(`**/api/v1/admin/storage/resources/WORK/${work}`, route => route.fulfill({ json: { data: row } }))
  await page.route(new RegExp(`/api/v1/works/${work}/files\\?`), (route) => {
    expect(new URL(route.request().url()).searchParams.get('view')).toBe('MANAGEMENT')
    return route.fulfill({ json: { data: { items: [{ fileId: file, name: '测试.png', size: '1024', sha256: 'a'.repeat(64), createdAt: '2026-12-24T00:00:00Z', uses: [], usageState: 'UNUSED' }], nextCursor: null } } })
  })
  const original = `/api/v1/works/${work}/files/${file}/content`
  await page.route(url => url.pathname === original && !url.search, route => route.fulfill({
    status: 200, headers: { 'Content-Type': 'application/octet-stream', 'Content-Disposition': 'attachment; filename=fixture.png' }, body: 'original fixture bytes',
  }))
  await page.route(`**${original}?variant=preview`, (route) => {
    previews++
    return route.fulfill({ status: 200, contentType: 'image/png', body: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+j0f0AAAAASUVORK5CYII=', 'base64') })
  })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.goto('/admin/storage')
  await expect(page.getByRole('heading', { level: 1, name: '文件与存储' })).toBeVisible()
  await expect(page.getByText('未采样').first()).toBeVisible()
  await page.getByLabel('资源名称').fill('测试')
  await page.getByLabel('业务类型').selectOption('WORK')
  await page.getByRole('button', { name: '查看资源', exact: true }).click()
  await page.getByRole('button', { name: '查看 私有存储测试作品 的存储详情' }).click()
  expect(nameSearch).toBe(true)
  await expect(page.getByRole('heading', { name: '私有存储测试作品 · 存储详情' })).toBeFocused()
  await expect(page.getByRole('link', { name: '测试.png' })).toHaveAttribute('href', original)
  await expect(page.getByText('未引用', { exact: false })).toBeVisible()
  expect(previews).toBe(0)
  const download = page.waitForEvent('download')
  await page.getByRole('link', { name: '测试.png' }).click()
  expect(new URL((await download).url()).pathname).toBe(original)
  await page.getByRole('button', { name: '预览 测试.png', exact: true }).click()
  await expect.poll(() => previews).toBe(1)
  await expect(page.getByRole('link', { name: '打开原业务页面' })).toHaveAttribute('href', `/works?work=${work}`)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.setViewportSize({ width: 1440, height: 900 })
  await expect(page.getByRole('link', { name: '测试.png' })).toBeVisible()
  denied = true
  await page.getByRole('button', { name: '刷新状态' }).click()
  await expect(page.getByRole('alert')).toHaveText(/没有文件与存储管理权限/)
  await expect(page.getByRole('link', { name: '测试.png' })).toHaveCount(0)
  await expect(page.getByText(row.title, { exact: true })).toHaveCount(0)
})

test('shows project media in physical inventory even when the authorized resource list is empty', async ({ page }) => {
  await identity(page, true)
  await page.route('**/api/v1/admin/storage/summary', route => route.fulfill({ json: { data: {
    ...snapshot,
    volume: {
      observedAt: '2026-12-24T00:00:00Z', totalBytes: '8192', usableBytes: '4096', pendingFiles: '0', pendingBytes: '0',
      originals: [
        { ownerKind: 'PROJECT_MEDIA', contentKind: 'IMAGE', files: '2', bytes: '2048' },
        { ownerKind: 'WORK', contentKind: 'OTHER_OR_UNCLASSIFIED', files: '1', bytes: '1024' },
      ],
    },
  } } }))
  await page.route(/\/api\/v1\/admin\/storage\/resources\?/, route => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  await page.goto('/admin/storage')
  await page.getByText('按存储归属查看原件分布', { exact: true }).click()
  await expect(page.getByText('项目媒体 · 已识别图片 · 2 件 · 2 KiB')).toBeVisible()
  await expect(page.getByText('作品 · 其他或未分类 · 1 件 · 1 KiB')).toBeVisible()
  await expect(page.getByText('未找到匹配的资源。', { exact: false })).toBeVisible()
  await expect(page.getByLabel('业务类型').locator('option[value="PROJECT"]')).toHaveText('项目')
  await expect(page.getByLabel('业务类型').locator('option[value="PROJECT_MEDIA"]')).toHaveCount(0)
})

for (const action of ['clear project scope', 'submit different filters'] as const) {
  test(`can ${action} while paging without accepting the late rows or cursor`, async ({ page }) => {
    await identity(page, true)
    const project = { ...row, id, kind: 'PROJECT', title: '存储测试项目' }
    const child = { ...row, projectId: project.id, title: '项目第一页' }
    const stale = { ...child, title: '过期的项目下一页' }
    const fresh = { ...row, projectId: action === 'clear project scope' ? null : project.id, title: '新筛选结果' }
    const oldPage = Promise.withResolvers<undefined>()
    await page.route('**/api/v1/admin/storage/summary', route => route.fulfill({ json: { data: snapshot } }))
    await page.route(`**/api/v1/admin/storage/resources/PROJECT/${project.id}`, route => route.fulfill({ json: { data: project } }))
    await page.route(/\/api\/v1\/admin\/storage\/resources\?/, async (route) => {
      const params = new URL(route.request().url()).searchParams
      if (params.get('cursor') === 'project_page_2') {
        await oldPage.promise
        return route.fulfill({ json: { data: { items: [stale], nextCursor: 'stale_cursor' } } })
      }
      const items = params.get('kind') === 'PROJECT'
        ? [project]
        : params.get('q') === '新筛选' || !params.has('projectId') ? [fresh] : [child]
      return route.fulfill({ json: { data: { items, nextCursor: items[0] === child ? 'project_page_2' : null } } })
    })

    await page.goto('/admin/storage')
    await page.getByLabel('业务类型').selectOption('PROJECT')
    await page.getByRole('button', { name: '查看资源', exact: true }).click()
    await page.getByRole('button', { name: `查看 ${project.title} 的存储详情` }).click()
    await page.getByRole('button', { name: '查看项目内资源' }).click()
    const next = page.getByRole('button', { name: '下一页资源' })
    const continuation = /[?&]cursor=project_page_2(?:&|$)/
    const sent = page.waitForRequest(continuation)
    const late = page.waitForResponse(continuation)
    try {
      await next.click()
      await sent
      await expect(page.getByText('正在读取资源占用…')).toBeVisible()
      const replacement = page.waitForRequest((request) => {
        const { pathname, searchParams } = new URL(request.url())
        return pathname === '/api/v1/admin/storage/resources' && !searchParams.has('cursor')
      })
      if (action === 'clear project scope') {
        await page.getByRole('button', { name: '清除项目范围' }).click()
      }
      else {
        await page.getByLabel('资源名称').fill('新筛选')
        await page.getByLabel('资源名称').press('Enter')
      }
      const query = new URL((await replacement).url()).searchParams
      expect(query.get('projectId')).toBe(fresh.projectId)
      expect(query.get('q')).toBe(action === 'clear project scope' ? null : '新筛选')
      await expect(page.getByText(fresh.title)).toBeVisible()
    }
    finally {
      oldPage.resolve(undefined)
    }
    await (await late).finished()
    await page.evaluate(() => {
      const { promise, resolve } = Promise.withResolvers<undefined>()
      requestAnimationFrame(() => requestAnimationFrame(() => resolve(undefined)))
      return promise
    })
    await expect(page.getByText(fresh.title)).toBeVisible()
    await expect(page.getByText(stale.title)).toHaveCount(0)
    await expect(next).toHaveCount(0)
  })
}

test('direct management navigation does not query storage for an ordinary member', async ({ page }) => {
  await identity(page, false)
  let requests = 0
  await page.route('**/api/v1/admin/storage/**', (route) => { requests++; return route.abort() })
  await page.goto('/admin/storage')
  await expect(page.getByRole('heading', { level: 1, name: '文件与存储' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '存储概览' })).toHaveCount(0)
  expect(requests).toBe(0)
})
