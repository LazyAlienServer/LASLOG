import { expect, test } from '@playwright/test'
import type { BrowserContext, Page } from '@playwright/test'

const project = '019a0000-0000-7000-8000-000000000091'
const secondProject = '019a0000-0000-7000-8000-000000000090'
const account = '019a0000-0000-7000-8000-000000000092'
const stranger = '019a0000-0000-7000-8000-000000000093'
const imageId = '019a0000-0000-7000-8000-000000000094'
const coverId = '019a0000-0000-7000-8000-000000000095'
const operation = '019a0000-0000-7000-8000-000000000096'
const ownLogin = '019a0000-0000-7000-8000-000000000097'
const otherLogin = '019a0000-0000-7000-8000-000000000098'
const now = '2026-11-14T12:00:00Z'

async function serve(context: BrowserContext) {
  const state = { account, description: 'Cloud introduction', version: '9007199254740993', readable: true, authorized: true, expired: false, cover: null as string | null, race: false, reject: false }
  const uploads = new Map<string, string>()
  const blobs = new Map<string, { contentType: string, body: Buffer }>()
  const reads: string[] = []
  const mutations: { purpose: string, version: string, tag?: string, payload?: unknown, size?: number }[] = []
  await context.route('**/api/**', async route => {
    const request = route.request()
    const url = new URL(request.url())
    const method = request.method()
    const login = { 'X-Laslog-Login-Context': state.account === account ? ownLogin : otherLogin }
    const data = (value: unknown, etag?: string) => route.fulfill({ json: { data: value }, headers: etag ? { ETag: etag } : url.pathname === '/api/v1/entry-state' ? login : {} })
    const fail = (status: number, code: string) => route.fulfill({ status, json: { error: { code } } })
    if (url.pathname === '/api/auth/session') return state.expired ? fail(401, 'SESSION_EXPIRED') : route.fulfill({ headers: login, json: { authenticated: true, user: { sub: state.account, username: 'Diagram editor' } } })
    if (url.pathname === '/api/auth/csrf') return route.fulfill({ headers: login, json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'project-media-fixture-proof-0123456' } })
    if (url.pathname === '/api/auth/logout' && method === 'POST') { state.expired = true; return route.fulfill({ status: 303, headers: { Location: '/signed-out' } }) }
    if (url.pathname === '/api/v1/entry-state') return data({ relationship: 'MEMBER', principalId: state.account, revision: '1', administrator: false, initialization: { state: 'READY', missing: [] } })
    if (url.pathname === '/api/v1/projects') return data({ items: [{ projectId: project, name: '桥梁工程', summary: 'Public text', createdAt: now, lifecycle: 'ACTIVE', visibility: 'MEMBER_VISIBLE', projectType: null, businessStatus: null, coverId: state.cover }], nextCursor: null })
    const profile = /^\/api\/v1\/projects\/([^/]+)$/.exec(url.pathname)
    if (profile) return state.readable
      ? data({ projectId: profile[1], name: '桥梁工程', summary: 'Public text', revision: state.version, projectType: null, businessStatus: null }, `"v${state.version}"`)
      : fail(404, 'RESOURCE_NOT_FOUND')
    const authority = /^\/api\/v1\/projects\/([^/]+)\/authority$/.exec(url.pathname)
    if (authority) return state.readable
      ? data({ projectId: authority[1], managementVersion: state.version, ownerSetVersion: '2', relationship: state.authorized ? 'OWNER' : 'READER',
        readable: true, mutable: state.authorized, owner: state.authorized, memberManage: state.authorized, profileUpdate: state.authorized, platformReview: false })
      : fail(404, 'RESOURCE_NOT_FOUND')
    const match = /^\/api\/v1\/projects\/([^/]+)\/media(.*)$/.exec(url.pathname)
    if (!match || !state.readable) return fail(404, 'RESOURCE_NOT_FOUND')
    const id = match[1]!, suffix = match[2]!
    if (!suffix) return data({ projectId: id, version: state.version, ownerSetVersion: '2', description: id === project ? state.description : 'Other project text', summary: null, coverId: state.cover }, `"v${state.version}"`)
    if (suffix === '/authority') return data({ projectId: id, canEditDescription: state.authorized, canEditCover: state.authorized })
    const purpose = suffix.split('/')[1]!
    if (suffix.endsWith('/thumbnail')) {
      const blob = state.cover === coverId && suffix === `/cover/${coverId}/thumbnail` && blobs.get(coverId)
      if (!blob || url.search) return fail(404, 'RESOURCE_NOT_FOUND')
      reads.push(url.pathname)
      return route.fulfill(blob)
    }
    if (suffix.endsWith('/content')) {
      const referenced = purpose === 'cover' ? state.cover : state.description.includes(imageId) ? imageId : null
      const blob = referenced && blobs.get(referenced)
      if (!blob || !suffix.endsWith(`/${referenced}/content`)) return fail(404, 'RESOURCE_NOT_FOUND')
      reads.push(url.pathname + url.search)
      return route.fulfill(blob)
    }
    if (!state.authorized) return fail(404, 'RESOURCE_NOT_FOUND')
    const key = request.headers()['idempotency-key']
    if (suffix.endsWith('/uploads') && method === 'GET') {
      const charged = blobs.get(imageId)?.body.length ?? 0
      return data({ maxImages: null, usedImages: charged ? 1 : 0, perImageBytes: 10_000_000, totalBytes: 50_000_000, usedBytes: charged })
    }
    if (suffix.includes('/uploads/') && method === 'GET') {
      const image = uploads.get(`${id}:${purpose}:${suffix.split('/').at(-1)}`) ?? null
      return data({ imageId: image, available: image !== null })
    }
    if (suffix.endsWith('/uploads') && method === 'POST') {
      const body = request.postDataBuffer()
      const size = body?.length
      mutations.push({ purpose: `stage:${purpose}`, size, version: state.version })
      if (state.reject) { state.reject = false; return fail(503, 'FILE_TRANSFER_FAILED') }
      if (!body || String(size) !== url.searchParams.get('size') || url.searchParams.get('confirmed') !== 'true') return fail(400, 'INVALID_REQUEST')
      const image = purpose === 'cover' ? coverId : imageId
      const contentType = body.toString('ascii', 0, 4) === 'RIFF' ? 'image/webp' : 'image/png'
      blobs.set(image, { body, contentType })
      uploads.set(`${id}:${purpose}:${key}`, image)
      return data({ imageId: image, available: true })
    }
    if (method === 'PUT') {
      const tag = request.headers()['if-match'], payload = request.postDataJSON()
      mutations.push({ purpose, tag, version: state.version, payload })
      if (state.race) { state.race = false; state.description = 'Racing cloud edit'; state.version = String(BigInt(state.version) + 1n) }
      if (tag !== `"v${state.version}"` || payload.managementVersion !== state.version || payload.ownerSetVersion !== '2' || payload.confirmed !== true) return fail(412, 'VERSION_CONFLICT')
      if (purpose === 'cover') state.cover = payload.imageId
      else state.description = payload.markdown
      state.version = String(BigInt(state.version) + 1n)
      return data({ projectId: id, targetId: id, operationId: operation, action: purpose === 'cover' ? 'PROJECT_COVER_CHANGED' : 'PROJECT_DESCRIPTION_CHANGED', acceptedAt: now, outcome: 'SUCCEEDED', repeated: false, notificationStatus: 'NOT_REQUIRED' })
    }
    return fail(404, 'RESOURCE_NOT_FOUND')
  })
  return { state, mutations, reads }
}
const body = (page: Page) => page.getByRole('textbox', { name: '编辑项目长说明', exact: true })
async function raster(page: Page) {
  const png = await page.evaluate(() => {
    const canvas = document.createElement('canvas'); canvas.width = 64; canvas.height = 36
    const ctx = canvas.getContext('2d')!; ctx.fillStyle = '#314159'; ctx.fillRect(0, 0, 64, 36)
    return canvas.toDataURL().split(',')[1]!
  })
  return Buffer.from(png, 'base64')
}
async function read(page: Page, id = project) {
  await page.goto(`/projects/${id}`)
  await page.getByRole('button', { name: '读取长说明与封面' }).click()
}
async function edit(page: Page, id = project) {
  await read(page, id)
  await page.getByRole('button', { name: '编辑项目长说明' }).click()
  await page.getByRole('button', { name: '源码', exact: true }).click()
  await expect(body(page)).toBeEditable()
}
async function local(page: Page, text: string) {
  await body(page).fill(text)
  await expect(page.getByText('未同步云端', { exact: true })).toBeVisible()
  await expect(page.getByText('正在保存到此设备…')).toHaveCount(0)
}
async function submit(page: Page) {
  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: '同步长说明', exact: true }).click()
}

test('real tabs keep server reads separate, signal local conflicts and preserve resources and accounts', async ({ page, context }) => {
  const { state, mutations } = await serve(context)
  const other = await context.newPage()
  await edit(page); await edit(other)
  await local(page, 'Shared local text')
  await expect(body(other)).toHaveText('Shared local text')
  await expect(other.getByText('Cloud introduction', { exact: true })).toBeVisible()
  await Promise.all([body(page).fill('First local writer'), body(other).fill('Second local writer')])
  await expect.poll(async () => (await Promise.all([page, other].map(tab => tab.getByText('存在版本冲突').isVisible()))).filter(Boolean).length).toBe(1)
  await page.goto('/projects')
  await expect(page.getByText('长说明未同步云端')).toBeVisible()
  await expect(page.getByText('First local writer')).toHaveCount(0)
  state.authorized = false
  await read(page)
  await expect(page.getByText('Cloud introduction', { exact: true })).toBeVisible()
  await expect(body(page)).toHaveCount(0)
  state.authorized = true
  await edit(page, secondProject)
  await expect(body(page)).toHaveText('Other project text')
  state.account = stranger
  await edit(page)
  await expect(body(page)).toHaveText('Cloud introduction')
  expect(mutations).toEqual([])
})

test('expiry hides this local draft and confirmed logout clears it without touching another account', async ({ page, context }) => {
  const { state, mutations } = await serve(context)
  await edit(page); await local(page, 'Draft survives expiry')
  state.account = stranger
  await edit(page); await local(page, 'Other account draft')
  state.account = account; state.expired = true
  await page.reload()
  await expect(body(page)).toHaveCount(0)
  state.expired = false
  await edit(page)
  await expect(body(page)).toHaveText('Draft survives expiry')
  const logout = await context.newPage()
  await logout.goto('/me/security')
  logout.once('dialog', dialog => dialog.accept())
  await logout.getByRole('button', { name: '退出此浏览器' }).click()
  await expect(logout).toHaveURL(/signed-out/)
  await expect(body(page)).toHaveCount(0)
  state.expired = false
  await edit(page)
  await expect(body(page)).toHaveText('Cloud introduction')
  state.account = stranger
  await edit(page)
  await expect(body(page)).toHaveText('Other account draft')
  expect(mutations).toEqual([])
})

test('mobile upload failure keeps the blob, stale commit does not publish, and manual retry uses exact stage', async ({ page, context }) => {
  const { state, mutations, reads } = await serve(context)
  await page.setViewportSize({ width: 375, height: 812 })
  await edit(page)
  await local(page, 'Local diagram caption')
  await page.getByLabel('编辑项目长说明本地图片').setInputFiles({ name: 'diagram.png', mimeType: 'image/png', buffer: await raster(page) })
  await page.getByRole('button', { name: '确认插入图片' }).click()
  await expect(body(page)).toHaveText(/laslog-draft-image:/)
  await expect(page.getByText('正在保存到此设备…')).toHaveCount(0)
  expect(mutations).toEqual([])
  state.reject = true
  await submit(page)
  await expect(page.getByRole('alert')).toContainText('未确认云端保存')
  await expect(body(page)).toHaveText(/laslog-draft-image:/)
  state.race = true
  await submit(page)
  await expect(page.getByText('存在版本冲突')).toBeVisible()
  expect(reads).toEqual([])
  await page.getByRole('button', { name: '采用我的修改' }).click()
  await page.getByRole('button', { name: '应用合并结果' }).click()
  await submit(page)
  await expect(page.getByText('项目长说明已同步云端。')).toBeVisible()
  const publishedImage = page.getByRole('article').getByRole('figure')
  await publishedImage.scrollIntoViewIfNeeded()
  await expect(publishedImage.getByRole('img', { name: 'diagram.png' })).toHaveAttribute('src', /^blob:/)
  expect(reads).toContain(`/api/v1/projects/${project}/media/description/${imageId}/content?disposition=inline&variant=preview`)
  expect(mutations.map(value => value.purpose)).toEqual(['stage:description', 'stage:description', 'description', 'description'])
  expect(mutations[2]!.tag).toBe('"v9007199254740993"')
  expect(mutations[3]!.tag).toBe('"v9007199254740994"')
  expect(state.description).not.toContain('laslog-draft-image:')
  expect(state.description).toContain(`/media/description/${imageId}/content?disposition=inline`)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375)
  state.readable = false
  await page.getByRole('button', { name: '重新读取云端内容' }).click()
  await expect(publishedImage).toHaveCount(0)
  await expect(page.getByText('当前授权或图片引用无法确认。没有覆盖云端内容。')).toBeVisible()
  expect(reads.every(path => path.endsWith('&variant=preview'))).toBe(true)
})

test('a failed device write never looks saved and remains available for explicit cloud sync', async ({ page, context }) => {
  const { mutations } = await serve(context)
  await context.addInitScript(() => {
    IDBObjectStore.prototype.put = function () {
      this.transaction.abort()
      throw new DOMException('Storage unavailable', 'QuotaExceededError')
    }
  })
  await edit(page)
  await body(page).fill('Unsaved text after device error')
  await expect(page.getByRole('alert')).toContainText(/本地保存失败|设备空间不足/)
  await expect(body(page)).toHaveText('Unsaved text after device error')
  expect(mutations).toEqual([])
  await submit(page)
  await expect(page.getByText('项目长说明已同步云端。')).toBeVisible()
})

test('cover crop stays local until confirmation and the strict thumbnail only reads the currently attached cover', async ({ page, context }, testInfo) => {
  const { state, mutations, reads } = await serve(context)
  await page.setViewportSize({ width: 375, height: 812 })
  await read(page)
  await page.getByRole('button', { name: '设置封面' }).click()
  // Real decoder and canvas; fixture image comes from the browser rather than a source-text assertion.
  await page.getByLabel('选择封面图片').setInputFiles({ name: 'cover.png', mimeType: 'image/png', buffer: await raster(page) })
  await expect(page.getByRole('img', { name: '裁剪后的封面预览' })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('project-cover-crop-mobile.png'), fullPage: true })
  expect(mutations).toEqual([])
  await page.getByRole('button', { name: '同步此封面' }).click()
  await expect(page.getByText('项目封面已同步云端。')).toBeVisible()
  expect(state.cover).toBe(coverId)
  const thumbnail = `/api/v1/projects/${project}/media/cover/${coverId}/thumbnail`
  const valid = await page.evaluate(url => fetch(url).then(r => r.status), thumbnail)
  expect(valid).toBe(200)
  expect(reads).toContain(thumbnail)
  page.once('dialog', dialog => dialog.accept())
  await page.getByRole('button', { name: '移除封面' }).click()
  await expect(page.getByText('项目封面已移除。')).toBeVisible()
  expect(state.cover).toBeNull()
  const removed = await page.evaluate(url => fetch(url).then(r => r.status), thumbnail)
  expect(removed).toBe(404)
})
