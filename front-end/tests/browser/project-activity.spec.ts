import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, newLoginRef } from '../fixtures/browser-login'

const project = '019a0000-0000-7000-8000-000000000071'
const post = '019a0000-0000-7000-8000-000000000072'
const work = '019a0000-0000-7000-8000-000000000073'
const event = '019a0000-0000-7000-8000-000000000074'
const created = '2026-11-14T12:00:00Z'
const edited = '2026-11-14T12:05:00Z'
const workPath = `/api/v1/works/${work}`
const activityPath = `/api/v1/projects/${project}/activity`
const postPath = `/api/v1/projects/${project}/posts/${post}`

async function activityFixture(page: Page) {
  const login = await browserLoginFixture(page)
  const state = { readable: true, revision: 0, pinned: false, workLiked: false, postBody: '加固桥梁的每周进展', updated: false, workWrites: 0,
    published: null as { id: string, body: string, imageIds: string[] } | null }
  const liked = () => ({ count: state.workLiked ? '1' : '0', likedByMe: state.workLiked, canLike: true, canSeePeople: true })
  const postRow = () => ({ id: post, type: 'POST', occurredAt: created, author: '施工成员', body: state.postBody, imageIds: [],
    editedAt: state.updated ? edited : null, etag: `"post-${post}-${state.revision}"`,
    likes: { count: '0', likedByMe: false, canLike: true, canSeePeople: true }, canEdit: true, canRemove: true, canPin: true })
  const pageTitle = '主城车站成果'
  await page.route(`**/api/v1/projects/${project}`, route => route.fulfill({
    headers: { ETag: '"v1"' },
    json: { data: { projectId: project, name: '主城建设项目', summary: null, revision: '1', projectType: 'ENGINEERING', businessStatus: 'IN_PROGRESS' } },
  }))
  await page.route(`**/api/v1/projects/${project}/authority`, route => route.fulfill({
    json: { data: { projectId: project, managementVersion: '1', ownerSetVersion: '1', relationship: 'OWNER',
      readable: true, mutable: true, memberManage: true, profileUpdate: true, owner: true, platformReview: false,
      classificationAvailable: false, businessStatusManage: true } },
  }))
  await page.route(`**${activityPath}?*`, route => {
    if (!state.readable) return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
    const filter = new URL(route.request().url()).searchParams.get('filter')
    const workRow = { id: work, occurredAt: created, type: 'WORK', title: pageTitle, summary: '站台已开放', coverId: null, likes: liked() }
    const eventRow = { id: event, occurredAt: created, type: 'EVENT', event: 'STAGE_COMPLETED', title: '施工完毕', progressId: null }
    const pinned = state.pinned && (filter === 'ALL' || filter === 'POST') ? postRow() : null
    const published = state.published ? [{ ...postRow(), ...state.published, etag: `"post-${state.published.id}-0"` }] : []
    const items = [...published, workRow, postRow(), eventRow].filter(row => (filter === 'ALL' || row.type === filter) && row.id !== pinned?.id)
    return route.fulfill({ json: { data: { items, pinned, canPost: true, readOnly: false, nextCursor: null } } })
  })
  await page.route(url => url.pathname === postPath && url.search === '?representation=versioned', async route => {
    expect(route.request().method()).toBe('GET')
    if (!state.readable) return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
    return route.fulfill({ headers: { ETag: `"${'a'.repeat(64)}"` }, json: { data: postRow() } })
  })
  await page.route(`**${postPath}`, async route => {
    const incoming = route.request()
    expect(incoming.headers()['if-match']).toBe(postRow().etag)
    expect(incoming.headers()['x-csrf-token']).toBe('fixture-proof-123456789012345678901234567890')
    expect(incoming.method()).toBe('PUT')
    const payload: unknown = incoming.postDataJSON()
    if (!payload || typeof payload !== 'object' || !('body' in payload) || typeof payload.body !== 'string') throw new Error('Missing post body')
    state.postBody = payload.body
    state.updated = true
    state.revision++
    await route.fulfill({ json: { data: {} } })
  })
  await page.route(`**${postPath}/pin`, async route => {
    const incoming = route.request()
    expect(incoming.headers()['if-match']).toBe(postRow().etag)
    const payload: unknown = incoming.postDataJSON()
    if (!payload || typeof payload !== 'object' || !('pinned' in payload) || typeof payload.pinned !== 'boolean') throw new Error('Missing pin state')
    state.pinned = payload.pinned
    state.revision++
    await route.fulfill({ json: { data: {} } })
  })
  await page.route(`**${workPath}/like`, async route => {
    const incoming = route.request()
    expect(incoming.method()).toBe('PUT')
    expect(incoming.headers()['x-csrf-token']).toBe('fixture-proof-123456789012345678901234567890')
    state.workWrites++
    const payload: unknown = incoming.postDataJSON()
    if (!payload || typeof payload !== 'object' || !('liked' in payload) || typeof payload.liked !== 'boolean') throw new Error('Missing desired like state')
    state.workLiked = payload.liked
    await route.fulfill({ json: { data: liked() } })
  })
  await page.route(`**${workPath}/likes?*`, route => route.fulfill({ json: { data: { items: [{ principalId: post, displayName: '共同建设者', handle: 'builder', likedAt: created }], nextCursor: null } } }))
  await page.route(`**${workPath}`, route => route.fulfill({ headers: { ETag: '"v1"' }, json: {
    data: { workId: work, owner: { type: 'PROJECT', id: project }, title: pageTitle, summary: '站台已开放', body: '作品完整正文', state: 'PUBLISHED', everPublished: true,
      visibility: null, visitorAdmission: null, coverFileId: null, version: '1', createdAt: created, updatedAt: created, likes: liked() },
  } }))
  await page.route(`**${workPath}/authority`, route => route.fulfill({ json: { data: {
    readable: true, mutable: true, edit: false, publish: false, archive: false, visibilityManage: false, visitorAdmissionManage: false,
    attributionManage: false, draftDelete: false, deletionRequest: false, deletionCancel: false, owner: false, platformReview: false,
  } } }))
  return { state, login }
}

test('local post images publish once under the reserved exact owner', async ({ page }) => {
  const { state } = await activityFixture(page)
  const reserved = '019a0000-0000-7000-8000-000000000075'
  const image = '019a0000-0000-7000-8000-000000000076'
  const literal = '**加固桥梁** ![不是内嵌图](https://example.invalid/image.png)'
  const media = `/api/v1/projects/${project}/media/post`
  const content = `${media}/${reserved}/${image}/content?disposition=inline`
  const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAIAAAD8GO2jAAAAKklEQVR4nGMILZ9JU8QwasGoBaMWjFowasGoBaMWjFowasGoBaMWDBULADdulExMjBORAAAAAElFTkSuQmCC', 'base64')
  const operations: string[] = []
  const reads: string[] = []
  const external: string[] = []
  await page.route('https://example.invalid/**', async (route) => {
    external.push(route.request().url())
    await route.abort()
  })
  await page.route(`**${media}/attempts`, route => {
    operations.push('reserve')
    return route.fulfill({ status: 201, json: { data: { postId: reserved } } })
  })
  await page.route(`**${media}/${reserved}/uploads/**`, route => route.fulfill({ json: { data: { available: false, imageId: null } } }))
  await page.route(`**${media}/${reserved}/uploads?*`, route => {
    operations.push('bytes')
    expect(new URL(route.request().url()).searchParams.get('staged')).toBe('true')
    expect(route.request().postDataBuffer()?.byteLength).toBeGreaterThan(0)
    return route.fulfill({ status: 201, json: { data: { available: true, imageId: image } } })
  })
  await page.route(`**${content}*`, route => {
    const { pathname, search } = new URL(route.request().url())
    reads.push(pathname + search)
    expect(route.request().headers().referer).toBeUndefined()
    return route.fulfill({ body: png, contentType: 'image/png' })
  })
  await page.route(`**/api/v1/projects/${project}/posts`, route => {
    operations.push('publish')
    const payload = route.request().postDataJSON() as { stagedPostId: string, body: string, imageIds: string[] }
    expect(payload.stagedPostId).toBe(reserved)
    expect(payload.body).toBe(literal)
    expect(payload.imageIds).toEqual([image])
    state.published = { id: reserved, body: payload.body, imageIds: payload.imageIds }
    return route.fulfill({ status: 201, json: { data: { postId: reserved } } })
  })
  await page.goto(`/projects/${project}?tab=activity`)
  await page.getByLabel('发布成员动态', { exact: true }).fill(literal)
  const input = page.locator('input[aria-label="发布成员动态本地图片"]')
  await input.setInputFiles({ name: 'bridge.png', mimeType: 'image/png', buffer: png })
  await page.getByRole('button', { name: '确认添加图片' }).click()
  expect(operations).toEqual([])
  await page.getByRole('button', { name: '发布动态', exact: true }).click()
  await expect(page.getByText('操作已保存。')).toBeVisible()
  expect(operations).toEqual(['reserve', 'bytes', 'publish'])
  const card = page.getByRole('article').filter({ hasText: literal })
  await expect(card.getByText(literal, { exact: true })).toBeVisible()
  await expect(card.getByRole('img', { name: '动态图片 1' })).toBeVisible()
  await expect(card.getByRole('img')).toHaveCount(1)
  const imageTrigger = card.getByRole('button', { name: '查看图片：动态图片 1' })
  await expect(imageTrigger).toBeEnabled()
  await imageTrigger.press('Enter')
  const viewer = page.getByRole('dialog', { name: '图片查看器' })
  await expect(viewer.getByRole('button', { name: '关闭' })).toBeFocused()
  await expect(viewer.getByRole('img', { name: '动态图片 1' })).toBeVisible()
  expect(reads).toEqual([`${content}&variant=preview`])
  await viewer.getByRole('button', { name: '显示原图' }).press('Enter')
  await expect(viewer.getByText('正在显示原图')).toBeVisible()
  expect(reads).toEqual([`${content}&variant=preview`, content])
  await page.keyboard.press('Escape')
  await expect(viewer).toHaveCount(0)
  await expect(imageTrigger).toBeFocused()
  expect(external).toEqual([])
})

test('activity pinning, edits and work likes operate on one browser timeline at 375px', async ({ page }, testInfo) => {
  const { state } = await activityFixture(page)
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto(`/projects/${project}?tab=activity`)
  await expect(page.getByText('加固桥梁的每周进展')).toBeVisible()
  await page.getByRole('button', { name: '编辑动态', exact: true }).click()
  await page.getByLabel('编辑成员动态').fill('保持原发布时间的修订')
  await page.getByRole('button', { name: '保存编辑' }).click()
  await expect(page.getByText('保持原发布时间的修订')).toBeVisible()
  await expect(page.getByText('已编辑', { exact: false })).toBeVisible()
  await page.getByRole('button', { name: '置顶动态', exact: true }).click()
  await expect(page.getByText('已置顶', { exact: true })).toBeVisible()
  await expect(page.getByText('保持原发布时间的修订')).toHaveCount(1)
  await page.getByRole('button', { name: '作品发布', exact: true }).click()
  await expect(page.getByText('保持原发布时间的修订')).toHaveCount(0)
  await page.getByRole('button', { name: '点赞', exact: true }).press('Enter')
  await expect(page.getByRole('button', { name: '已点赞', exact: true })).toHaveAttribute('aria-pressed', 'true')
  await page.getByRole('button', { name: '1 个赞 · 点赞人员' }).click()
  await expect(page.getByText(/共同建设者/)).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('project-activity-mobile.png'), fullPage: true })
  await page.getByRole('link', { name: '主城车站成果' }).click()
  await expect(page.getByText('作品完整正文')).toBeVisible()
  await expect(page.getByRole('button', { name: '已点赞', exact: true })).toHaveAttribute('aria-pressed', 'true')
  await page.getByRole('button', { name: '已点赞', exact: true }).click()
  await expect(page.getByRole('button', { name: '点赞', exact: true })).toHaveAttribute('aria-pressed', 'false')
  expect(state.workWrites).toBe(2)
})

test('a new login and a denied refresh do not replay a stale reaction', async ({ page }) => {
  const { state, login } = await activityFixture(page)
  await page.goto(`/projects/${project}?tab=activity`)
  const card = page.getByRole('article').filter({ hasText: '主城车站成果' })
  await expect(card.getByRole('button', { name: '点赞', exact: true })).toBeVisible()
  login.reference = newLoginRef
  state.readable = false
  await card.getByRole('button', { name: '点赞', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('动态当前不可访问')
  await expect(page.getByText('主城车站成果')).toHaveCount(0)
  expect(state.workWrites).toBe(0)
})
