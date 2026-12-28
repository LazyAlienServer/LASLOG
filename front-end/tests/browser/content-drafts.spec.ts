import { mkdir, readFile, truncate, writeFile } from 'node:fs/promises'
import { crc32 } from 'node:zlib'
import { expect, test } from '@playwright/test'
import type { BrowserContext, Page } from '@playwright/test'
import { markdownSource, openMarkdownSource, selectSourceLines } from '../fixtures/markdown-editor'

const workId = '018f0000-0000-7000-8000-000000000001'
const otherWorkId = '018f0000-0000-7000-8000-000000000002'
const accountA = '018f0000-0000-7000-8000-000000000031'
const accountB = '018f0000-0000-7000-8000-000000000032'
const contextA = '018f0000-0000-7000-8000-000000000033'
const contextB = '018f0000-0000-7000-8000-000000000034'
const fileId = '018f0000-0000-7000-8000-000000000041'
const doneId = '018f0000-0000-7000-8000-000000000051'
const now = '2026-12-20T12:00:00Z'
const proof = 'draft-test-proof-0123456789abcdef'
const workAuthority = (editable: boolean) => ({ readable: true, mutable: editable, edit: editable, publish: false, archive: false, visibilityManage: false, visitorAdmissionManage: false,
  attributionManage: false, draftDelete: false, deletionRequest: false, deletionCancel: false, owner: false, platformReview: false })

async function serve(context: BrowserContext) {
  const state = { account: accountA, expired: false, editable: true, version: '9007199254740993', title: 'Server title', summary: 'Server summary', body: 'Server body', rejectSave: false, raceSave: false, image: '', fileBytes: 0, maxTotalBytes: 50_000_000 }
  const calls: { method: string, path: string, tag: string | undefined, body: string | null }[] = []
  const reads: string[] = []
  const uploads: { id: string, name: string, bytes: Buffer }[] = []
  const work = (id: string) => ({ workId: id, owner: { type: 'PERSONAL', id: state.account }, state: 'DRAFT', everPublished: false, visibility: 'PRIVATE', visitorAdmission: false,
    coverFileId: null, title: id === workId ? state.title : 'Other work', summary: state.summary, body: id === workId ? state.body : 'Other body', version: state.version, createdAt: now, updatedAt: now })
  await context.route('**/api/**', async (route) => {
    const request = route.request()
    const { pathname, search } = new URL(request.url())
    const method = request.method()
    const login = { 'X-Laslog-Login-Context': state.account === accountA ? contextA : contextB }
    const data = (value: unknown, etag?: string) => route.fulfill({ json: { data: value }, headers: etag ? { ETag: etag } : pathname === '/api/v1/entry-state' ? login : {} })
    const fail = (status: number, code: string) => route.fulfill({ status, json: { error: { code } } })
    if (pathname === '/api/auth/session') return state.expired ? fail(401, 'SESSION_EXPIRED') : route.fulfill({ headers: login, json: { authenticated: true, user: { sub: state.account, username: 'Draft editor' } } })
    if (pathname === '/api/auth/csrf') return route.fulfill({ headers: login, json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: proof } })
    if (pathname === '/api/auth/logout' && method === 'POST') {
      state.expired = true
      return route.fulfill({ status: 303, headers: { Location: '/signed-out' } })
    }
    if (pathname === '/api/v1/entry-state') return data({ relationship: 'MEMBER', principalId: state.account, revision: '1', administrator: false, initialization: { state: 'READY', missing: [] } })
    if (pathname === '/api/v1/works/catalogue') {
      const items = new URLSearchParams(search).get('state') === 'DRAFT' ? [work(workId), work(otherWorkId)].map(item => ({
        workId: item.workId, title: item.title, summary: item.summary, state: item.state, updatedAt: item.updatedAt,
        firstPublishedAt: null, ownerType: 'PERSONAL', projectName: null, coverFileId: null, authorCount: 0, authors: [], tags: [],
      })) : []
      return data({ items, nextCursor: null })
    }
    const match = /^\/api\/v1\/works\/([^/]+)(.*)$/.exec(pathname)
    if (!match) return fail(404, 'NOT_FOUND')
    const id = match[1]!, suffix = match[2]
    const tag = `"v${state.version}"`
    if (method !== 'GET') calls.push({ method, path: pathname, tag: request.headers()['if-match'], body: request.postData() })
    if (!suffix) return data(work(id), tag)
    if (suffix === '/authority') return data(workAuthority(state.editable))
    if (suffix === '/files/summary') return data({ filesVersion: '2', fileBytes: String(state.fileBytes), usedBytes: '0', unusedBytes: String(state.fileBytes), maxTotalBytes: String(state.maxTotalBytes) })
    if (suffix === '/files' && method === 'POST') {
      const targetId = uploads.length ? `${fileId.slice(0, -3)}${(41 + uploads.length).toString().padStart(3, '0')}` : fileId
      uploads.push({ id: targetId, name: new URLSearchParams(search).get('fileName')!, bytes: request.postDataBuffer()! })
      return data({ action: 'WORK_FILE_UPLOADED', outcome: 'SUCCEEDED', operationId: doneId, targetId,
        workId: id, acceptedAt: now, workVersion: null, filesVersion: '2', repeated: false })
    }
    if (suffix === `/files/${fileId}`) return data({ fileId, name: 'draft.png', size: '64', sha256: 'a'.repeat(64), uses: [], usageState: 'UNUSED', createdAt: now }, '"v2"')
    if (suffix === `/files/${fileId}/content` && method === 'GET' && state.image) {
      reads.push(pathname + search)
      return route.fulfill({ contentType: 'image/png', body: Buffer.from(state.image, 'base64') })
    }
    if (suffix === '/files' || suffix === '/attributions') return data({ items: [], nextCursor: null })
    if (suffix === '/content' && method === 'PUT') {
      if (state.raceSave) { state.raceSave = false; state.body = 'Racing server body'; state.version = String(BigInt(state.version) + 1n); return fail(412, 'VERSION_CONFLICT') }
      if (request.headers()['if-match'] !== tag || request.postDataJSON().version !== state.version) return fail(412, 'VERSION_CONFLICT')
      if (state.rejectSave) { state.rejectSave = false; return fail(422, 'IMAGE_NOT_DISPLAYABLE') }
      const { title, summary, body } = request.postDataJSON()
      state.title = title; state.summary = summary; state.body = body; state.version = String(BigInt(state.version) + 1n)
      return data({ action: 'WORK_CONTENT_UPDATED', outcome: 'SUCCEEDED', operationId: doneId, targetId: id,
        workId: id, acceptedAt: now, workVersion: state.version, filesVersion: '2', repeated: false })
    }
    return fail(404, 'NOT_FOUND')
  })
  return { state, calls, reads, uploads }
}
function body(page: Page) { return page.getByRole('textbox', { name: '正文', exact: true }) }
async function openWork(page: Page, id = workId) {
  await page.goto(`/works?work=${id}`)
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  await expect(await openMarkdownSource(page)).toBeEditable()
}
async function typeDraft(page: Page, text: string) {
  await body(page).fill(text)
  await expect(page.getByText('未同步云端', { exact: true })).toBeVisible()
  await expect(page.getByText('正在保存到此设备…', { exact: true })).toHaveCount(0)
}

test('local work drafts restore only in authorized editing and mark the server list', async ({ page, context }) => {
  const { state, calls } = await serve(context)
  await openWork(page)
  await typeDraft(page, 'Local rewrite')
  expect(calls).toEqual([])
  await page.goto('/works?state=DRAFT')
  await expect(page.getByRole('listitem').filter({ hasText: 'Server title' }).getByText('未同步云端')).toBeVisible()
  await expect(page.getByText('Local rewrite')).toHaveCount(0)
  state.editable = false
  await page.goto(`/works?work=${workId}`)
  await expect(page.getByText('Server body', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '编辑当前内容' })).toHaveCount(0)
  await expect(body(page)).toHaveCount(0)
  state.editable = true
  await openWork(page, otherWorkId)
  await expect(body(page)).toHaveText('Other body')
  state.account = accountB
  await openWork(page)
  await expect(body(page)).toHaveText('Server body')
  state.account = accountA
  await openWork(page)
  await expect(body(page)).toHaveText('Local rewrite')
})

test('a newer edit is saved when its debounce fires before the previous storage write completes', async ({ page, context }) => {
  await serve(context)
  await page.addInitScript(() => {
    const put = IDBObjectStore.prototype.put
    let hold = true
    IDBObjectStore.prototype.put = function (value, key) {
      if (this.name === 'drafts' && hold && value.data?.fields?.body === 'Earlier draft version') {
        hold = false
        const transaction = this.transaction
        const complete = transaction.oncomplete
        transaction.oncomplete = (event) => {
          document.addEventListener('release-draft-write', () => complete?.call(transaction, event), { once: true })
          document.documentElement.dataset.draftWriteHeld = 'true'
        }
      }
      return put.call(this, value, key)
    }
  })
  await page.clock.install()
  await openWork(page)
  await body(page).fill('Earlier draft version')
  await page.clock.runFor(350)
  await expect(page.locator('html')).toHaveAttribute('data-draft-write-held', 'true')
  await body(page).fill('Latest draft version')
  await page.clock.runFor(350)
  await page.evaluate(() => document.dispatchEvent(new Event('release-draft-write')))
  await expect(page.getByText('正在保存到此设备…')).toHaveCount(0)
  const reopened = await context.newPage()
  await openWork(reopened)
  await expect(body(reopened)).toHaveText('Latest draft version')
  await reopened.close()
  await page.getByRole('link', { name: '返回作品列表' }).click()
  await expect(page).toHaveURL('/works')
  await page.goBack()
  await expect(page).toHaveURL(`/works?work=${workId}`)
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  await expect(await openMarkdownSource(page)).toHaveText('Latest draft version')
})

test('two real tabs share one draft and require resolution before a colliding write', async ({ page, context }) => {
  const { calls } = await serve(context)
  const other = await context.newPage()
  await openWork(page)
  await openWork(other)
  await typeDraft(page, 'Shared starting text')
  await expect(body(other)).toHaveText('Shared starting text')
  await Promise.all([body(page).fill('First tab'), body(other).fill('Second tab')])
  const collision = [page, other]
  await expect.poll(async () => (await Promise.all(collision.map(tab => tab.getByText('存在版本冲突', { exact: true }).isVisible()))).filter(Boolean).length).toBe(1)
  const loser = await page.getByText('存在版本冲突', { exact: true }).isVisible() ? page : other
  const winner = loser === page ? other : page
  await expect(loser.getByRole('button', { name: '保存内容' })).toBeDisabled()
  await loser.getByRole('textbox', { name: '合并结果 · 正文' }).fill('Both tabs manually reconciled')
  await loser.getByRole('button', { name: '应用合并结果' }).click()
  await expect(body(winner)).toHaveText('Both tabs manually reconciled')
  expect(calls).toEqual([])
  await loser.getByRole('button', { name: '保存内容' }).click()
  await expect(loser.getByText('已同步云端', { exact: true })).toBeVisible()
  await expect(winner.getByText('已同步云端', { exact: true })).toBeVisible()
  await expect(body(winner)).toHaveText('Both tabs manually reconciled')
  expect(calls.map(call => call.method)).toEqual(['PUT'])
})

test('cloud conflict compares field changes and preserves strong versions beyond JS integer precision', async ({ page, context }, testInfo) => {
  const { state, calls } = await serve(context)
  await page.setViewportSize({ width: 375, height: 760 })
  await openWork(page)
  await typeDraft(page, 'Edited on this device')
  state.version = '9007199254740994'; state.title = 'New server title'
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByText('不重叠的修改已合并到建议结果。', { exact: false })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('mobile-conflict.png'), fullPage: true })
  await page.getByRole('button', { name: '应用合并结果' }).click()
  await expect(page.getByRole('textbox', { name: '标题（必填）' })).toHaveValue('New server title')
  expect(calls).toEqual([])
  state.raceSave = true
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByRole('button', { name: '应用合并结果' })).toBeDisabled()
  const compare = page.getByRole('region', { name: '正文差异' })
  await expect(compare.locator('.cm-mergeViewEditor .cm-content').first()).toHaveText('Edited on this device')
  await expect(compare.locator('.cm-mergeViewEditor .cm-content').last()).toHaveText('Racing server body')
  await expect(compare.locator('.cm-changedText').first()).toBeVisible()
  await page.getByRole('textbox', { name: '合并结果 · 正文' }).fill('Reviewed final body')
  await page.getByRole('button', { name: '应用合并结果' }).click()
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByText('已同步云端', { exact: true })).toBeVisible()
  expect(calls.map(call => call.tag)).toEqual(['"v9007199254740994"', '"v9007199254740995"'])
  expect(state.body).toBe('Reviewed final body')
  await page.goto('/works')
  await expect(page.getByText('未同步云端', { exact: true })).toHaveCount(0)
})

test('a foreground editor checks the session and current work authority before accepting another tab’s draft', async ({ page, context }) => {
  const { state, calls } = await serve(context)
  await openWork(page)
  const second = await context.newPage()
  await openWork(second)
  const visibility = (visible: boolean) => page.evaluate((show) => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, value: show ? 'visible' : 'hidden' })
    document.dispatchEvent(new Event('visibilitychange'))
  }, visible)
  await visibility(false)
  await typeDraft(second, 'New revision on the other tab')
  const session = Promise.withResolvers<undefined>()
  const authority = Promise.withResolvers<undefined>()
  await page.route('**/api/auth/session', async (route) => {
    await session.promise
    await route.fulfill({ json: { authenticated: true, user: { sub: accountA, username: 'Draft editor' } } })
  }, { times: 1 })
  const authorityRoute = `**/api/v1/works/${workId}/authority`
  await page.route(authorityRoute, async (route) => {
    await authority.promise
    await route.fulfill({ json: { data: workAuthority(state.editable) } })
  }, { times: 1 })
  const sessionRead = page.waitForRequest('**/api/auth/session')
  const authorityRead = page.waitForRequest(authorityRoute)
  await visibility(true)
  try {
    await sessionRead
    await expect(body(page)).toHaveText('Server body')
    session.resolve(undefined)
    await authorityRead
    await expect(body(page)).toHaveText('Server body')
    state.editable = false
  } finally {
    session.resolve(undefined)
    authority.resolve(undefined)
  }
  await expect(body(page)).toHaveCount(0)
  expect(calls).toEqual([])
  state.editable = true
  await openWork(page)
  await expect(body(page)).toHaveText('New revision on the other tab')
})

test('a restored document hides the previous account draft before rechecking identity', async ({ page, context }) => {
  const { state } = await serve(context)
  await openWork(page)
  await typeDraft(page, 'A private draft before tab restore')

  const { promise: held, resolve: release } = Promise.withResolvers<undefined>()
  state.account = accountB
  await page.route('**/api/auth/session', async (route) => {
    await held
    await route.fulfill({ json: { authenticated: true, user: { sub: accountB, username: 'Draft editor B' } } })
  }, { times: 1 })
  const sessionRead = page.waitForRequest('**/api/auth/session')
  await page.evaluate(() => {
    window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: true }))
    window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true }))
  })
  await sessionRead
  try {
    await expect(body(page)).toHaveCount(0)
  } finally {
    release(undefined)
  }
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  await expect(await openMarkdownSource(page)).toHaveText('Server body')

  state.account = accountA
  await openWork(page)
  await expect(body(page)).toHaveText('A private draft before tab restore')
})

test('expiry hides a draft, confirmed logout clears only this account and fences another tab', async ({ page, context }) => {
  const { state } = await serve(context)
  await openWork(page)
  await typeDraft(page, 'A retained on expiry')
  state.expired = true
  await page.evaluate(() => window.dispatchEvent(new PageTransitionEvent('pageshow')))
  await expect(body(page)).toHaveCount(0)
  state.expired = false; state.account = accountB
  await openWork(page)
  await typeDraft(page, 'B remains after A logs out')
  state.account = accountA
  await openWork(page)
  await expect(body(page)).toHaveText('A retained on expiry')
  const logout = await context.newPage()
  await logout.goto('/me/security')
  const control = logout.getByRole('button', { name: '退出此浏览器' })
  logout.once('dialog', dialog => dialog.dismiss())
  await control.click()
  await expect(control).toBeEnabled()
  await expect(body(page)).toHaveText('A retained on expiry')
  logout.once('dialog', dialog => dialog.accept())
  await control.click()
  await expect(logout).toHaveURL(/\/signed-out$/)
  await expect(body(page)).toHaveCount(0)
  state.expired = false
  await openWork(page)
  await expect(body(page)).toHaveText('Server body')
  state.account = accountB
  await openWork(page)
  await expect(body(page)).toHaveText('B remains after A logs out')
})

test('device write failure does not claim persistence; offline editing can still persist', async ({ browser, context, page }) => {
  await serve(context)
  await openWork(page)
  await context.setOffline(true)
  await typeDraft(page, 'Saved while offline')
  await context.setOffline(false)
  await openWork(page)
  await expect(body(page)).toHaveText('Saved while offline')
  const faulty = await browser.newContext({ baseURL: new URL(page.url()).origin })
  await serve(faulty)
  await faulty.addInitScript(() => {
    IDBObjectStore.prototype.put = function () { this.transaction.abort(); throw new DOMException('Storage quota exceeded', 'QuotaExceededError') }
  })
  const tab = await faulty.newPage()
  await openWork(tab)
  await body(tab).fill('Unpersisted working text')
  await expect(tab.getByText('本地保存失败', { exact: false })).toBeVisible()
  await expect(tab.getByText('已同步云端', { exact: true })).toHaveCount(0)
  await expect(body(tab)).toHaveText('Unpersisted working text')
  for (const label of ['关闭编辑', '返回作品列表']) {
    const dialogSeen = tab.waitForEvent('dialog')
    tab.once('dialog', dialog => dialog.dismiss())
    await tab.getByText(label, { exact: true }).click()
    expect((await dialogSeen).message()).toContain('未保存到本地')
    await expect(body(tab)).toHaveText('Unpersisted working text')
  }
  await faulty.close()
})

test('restored staged images preview in place, revoke on permission loss and replace blobs after a retried save', async ({ page, context }, testInfo) => {
  const { state, calls, reads } = await serve(context)
  await openWork(page)
  const png = await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 128; canvas.height = 96
    const graphics = canvas.getContext('2d')!
    graphics.fillStyle = '#15407f'; graphics.fillRect(0, 0, 128, 96)
    return canvas.toDataURL().split(',')[1]!
  })
  const picked = { name: 'draft.png', mimeType: 'image/png', buffer: Buffer.from(png, 'base64') }
  const picker = page.getByLabel('正文本地图片')
  await expect(picker).toBeHidden()
  await picker.setInputFiles(picked)
  await expect(page.getByRole('group', { name: '检查图片大小、分辨率，再确认' })).toBeVisible()
  await page.getByRole('button', { name: '取消', exact: true }).click()
  await expect(body(page)).toHaveText('Server body')
  await picker.setInputFiles(picked)
  await page.getByRole('checkbox', { name: '使用原图' }).check()
  await page.getByRole('button', { name: '确认插入图片' }).click()
  await expect.poll(() => markdownSource(body(page))).toMatch(/laslog-draft-image:/)
  await selectSourceLines(body(page), '![draft.png]')
  await page.getByRole('button', { name: '图片排版' }).click()
  await page.getByLabel('正文宽度').selectOption('50')
  await page.getByLabel('图注（选填）').fill('Locally framed image')
  await page.getByRole('button', { name: '应用图片排版' }).click()
  await expect(page.getByText('未同步云端', { exact: true })).toBeVisible()
  await expect(page.getByText('正在保存到此设备…', { exact: true })).toHaveCount(0)
  expect(calls).toEqual([])
  await openWork(page)
  await page.getByRole('button', { name: '预览', exact: true }).click()
  const figure = page.getByRole('figure', { name: 'Locally framed image' })
  const image = figure.getByRole('img', { name: 'draft.png' })
  await expect(image).toHaveAttribute('src', /^blob:/)
  await expect(page.getByRole('img', { name: 'draft.png' })).toHaveCount(1)
  await expect.poll(() => image.evaluate(node => (node as HTMLImageElement).naturalWidth)).toBe(128)
  expect(reads).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('restored-inline-draft.png'), fullPage: true })
  const revokedSource = (await image.getAttribute('src'))!
  state.editable = false
  await page.getByRole('button', { name: '重新读取', exact: true }).click()
  await expect(page.getByText('Server body', { exact: true })).toBeVisible()
  await expect(page.getByRole('img', { name: 'draft.png' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '编辑当前内容' })).toHaveCount(0)
  expect(await page.evaluate(url => fetch(url).then(response => response.ok, () => false), revokedSource)).toBe(false)
  state.editable = true
  await openWork(page)
  await page.getByRole('button', { name: '预览', exact: true }).click()
  await expect(image).toHaveAttribute('src', /^blob:/)
  const stagedSource = (await image.getAttribute('src'))!
  expect(stagedSource).not.toBe(revokedSource)
  state.image = png
  state.rejectSave = true
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByText('此文件不符合可显示图片要求', { exact: false })).toBeVisible()
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByText('已同步云端', { exact: true })).toBeVisible()
  expect(calls.map(call => call.method)).toEqual(['POST', 'PUT', 'PUT'])
  expect(state.body).toContain(`/api/v1/works/${workId}/files/${fileId}/content?disposition=inline`)
  expect(state.body).not.toContain('laslog-draft-image:')
  await expect(page.getByText('本地图片 · 未同步云端')).toHaveCount(0)
  await figure.scrollIntoViewIfNeeded()
  await expect(image).toHaveCount(1)
  await expect.poll(() => image.getAttribute('src')).not.toBe(stagedSource)
  expect(reads).toEqual([`/api/v1/works/${workId}/files/${fileId}/content?disposition=inline&variant=preview`])
  expect(await page.evaluate(url => fetch(url).then(response => response.ok, () => false), stagedSource)).toBe(false)
})

test('batch can optimize over 50 MB of sources, remove in order and opt out without a partial upload', async ({ page, context }, testInfo) => {
  const { state, calls, uploads } = await serve(context)
  state.maxTotalBytes = 20_000_000
  await openWork(page)
  const raw = Buffer.from(await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 128; canvas.height = 96
    const paint = canvas.getContext('2d')!
    paint.fillStyle = '#1279a3'; paint.fillRect(0, 0, 128, 96)
    return canvas.toDataURL().split(',')[1]!
  }), 'base64')
  const ancillary = Buffer.alloc(26_000_012)
  ancillary.writeUInt32BE(26_000_000, 0)
  ancillary.write('laSp', 4, 'ascii') // Unknown private ancillary chunk; a PNG decoder ignores it.
  ancillary.writeUInt32BE(crc32(ancillary.subarray(4, -4)), ancillary.length - 4)
  const padded = Buffer.concat([raw.subarray(0, 33), ancillary, raw.subarray(33)])
  const first = testInfo.outputPath('first.png'), second = testInfo.outputPath('remove.png')
  const last = testInfo.outputPath('original.png')
  await mkdir(testInfo.outputDir, { recursive: true })
  await writeFile(first, padded)
  await writeFile(second, padded)
  await writeFile(last, raw)
  const confirm = page.getByRole('button', { name: '确认插入图片' })
  await page.getByLabel('正文本地图片').setInputFiles([first, second, last])
  const chosen = page.getByRole('group', { name: 'first.png', exact: true })
  const removal = page.getByRole('group', { name: 'remove.png', exact: true })
  const uncompressed = page.getByRole('group', { name: 'original.png', exact: true })
  await expect(removal.getByRole('checkbox', { name: '使用原图' })).toBeEnabled()
  await chosen.getByRole('checkbox', { name: '使用原图' }).check()
  await expect(confirm).toBeDisabled()
  await expect(page.getByRole('alert').filter({ hasText: /请调整、移除图片或取消/ })).toBeVisible()
  await expect.poll(() => markdownSource(body(page))).not.toMatch(/laslog-draft-image:/)
  expect(calls).toEqual([])
  await removal.getByRole('button', { name: '移除图片：remove.png' }).press('Enter')
  await expect(removal).toHaveCount(0)
  await chosen.getByRole('checkbox', { name: '使用原图' }).uncheck()
  await uncompressed.getByRole('checkbox', { name: '使用原图' }).check()
  await confirm.click()
  await expect.poll(() => markdownSource(body(page))).toMatch(/!\[first\.webp\].*\n\n!\[original\.png\]/)
  expect(calls).toEqual([])
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByText('已同步云端', { exact: true })).toBeVisible()
  expect(uploads.map(upload => upload.name)).toEqual(['first.webp', 'original.png'])
  expect(uploads[0]!.bytes.subarray(8, 12).toString()).toBe('WEBP')
  expect(uploads[0]!.bytes.length).toBeLessThan(padded.length)
  expect(uploads[1]!.bytes).toEqual(raw)
  expect(state.body.indexOf(uploads[0]!.id)).toBeLessThan(state.body.indexOf(uploads[1]!.id))
})

test('APNG upload preserves real PNG bytes and does not bypass the format, size or pixel limits', async ({ page, context }, testInfo) => {
  const { uploads } = await serve(context)
  await openWork(page)
  const picker = page.getByLabel('正文本地图片')
  const gif = await readFile(new URL('../../../back-end/laslog-server/laslog-core/src/unitTest/resources/media/two-frame.gif', import.meta.url))
  const apng = await readFile(new URL('../../../back-end/laslog-server/laslog-core/src/testFixtures/resources/media/separate-poster.png', import.meta.url))
  await picker.setInputFiles({ name: 'not-png.apng', mimeType: 'image/apng', buffer: gif })
  await expect(page.getByRole('alert').filter({ hasText: 'APNG 文件不是有效的 PNG 图片' })).toBeVisible()
  await expect(page.getByRole('button', { name: '确认插入图片' })).toBeDisabled()
  await picker.setInputFiles({ name: 'plain.svg', mimeType: 'image/svg+xml', buffer: Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="24" height="16"/>') })
  await expect(page.getByRole('alert').filter({ hasText: '只接受有效的 JPEG、PNG、WebP 或 GIF 图片' })).toBeVisible()
  const largePixels = Buffer.from(apng)
  largePixels.writeUInt32BE(4_000_001, 16)
  await picker.setInputFiles({ name: 'too-many-pixels.apng', mimeType: 'image/apng', buffer: largePixels })
  await expect(page.getByRole('alert').filter({ hasText: '图片超过 6400 万像素' })).toBeVisible()
  const tooLarge = testInfo.outputPath('too-large.apng')
  await mkdir(testInfo.outputDir, { recursive: true })
  await writeFile(tooLarge, apng)
  await truncate(tooLarge, 50_000_001)
  await picker.setInputFiles(tooLarge)
  await expect(page.getByRole('alert').filter({ hasText: '超过本地处理上限 50 MB' })).toBeVisible()
  expect(uploads).toEqual([])
  await picker.setInputFiles({ name: 'poster.apng', mimeType: 'image/apng', buffer: apng })
  await expect(page.getByText('动图保留原文件，不降低质量或分辨率。')).toBeVisible()
  await page.getByRole('button', { name: '确认插入图片' }).click()
  await expect.poll(() => markdownSource(body(page))).toMatch(/!\[poster\.png\]/)
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByText('已同步云端', { exact: true })).toBeVisible()
  expect(uploads.map(upload => upload.name)).toEqual(['poster.png'])
  expect(uploads[0]!.bytes).toEqual(apng)
})

test('image adjustment is explicit and checked against the actual remaining inventory', async ({ page, context }, testInfo) => {
  const { state, calls } = await serve(context)
  state.fileBytes = 49_999_300
  await openWork(page)
  const source = await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 640; canvas.height = 480
    const graphics = canvas.getContext('2d')!
    graphics.fillStyle = '#1656a3'; graphics.fillRect(0, 0, 640, 480)
    return canvas.toDataURL().split(',')[1]!
  })
  const picker = page.getByLabel('正文本地图片')
  const picked = { name: 'blue.png', mimeType: 'image/png', buffer: Buffer.from(source, 'base64') }
  await picker.setInputFiles(picked)
  const confirm = page.getByRole('button', { name: '确认插入图片' })
  await expect(page.getByText(/原图 640 × 480 ·/)).toBeVisible()
  await expect(page.getByText(/所选 640 × 480 ·/)).toBeVisible()
  await expect(page.getByRole('alert').filter({ hasText: '当前剩余 700 字节' })).toBeVisible()
  await expect(confirm).toBeDisabled()
  await page.getByRole('button', { name: '取消', exact: true }).click()
  await expect(body(page)).toHaveText('Server body')
  await picker.setInputFiles(picked)
  await page.getByLabel('长边（像素，不会放大）').fill('64')
  await page.getByRole('button', { name: '应用调整' }).click()
  await expect(page.getByText(/所选 64 × 48 ·/)).toBeVisible()
  await page.getByRole('button', { name: '对比预览' }).click()
  await expect(page.getByText('所选图片', { exact: true })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('image-budget-and-comparison.png') })
  await page.getByRole('checkbox', { name: '使用原图' }).check()
  await expect(confirm).toBeDisabled()
  await page.getByRole('checkbox', { name: '使用原图' }).uncheck()
  await expect(confirm).toBeEnabled()
  await confirm.click()
  await expect.poll(() => markdownSource(body(page))).toMatch(/!\[blue\.webp\]\(laslog-draft-image:/)
  await page.getByRole('button', { name: '预览', exact: true }).click()
  const selected = page.getByRole('img', { name: 'blue.webp' })
  await expect.poll(() => selected.evaluate(img => (img as HTMLImageElement).naturalWidth)).toBe(64)
  state.fileBytes = 50_000_000
  await page.getByRole('button', { name: '保存内容' }).click()
  await expect(page.getByRole('alert').filter({ hasText: '待上传图片已超限' })).toBeVisible()
  expect(calls).toEqual([])
})

test('local retention ends at 30 days without touching server content', async ({ page, context }) => {
  const { calls } = await serve(context)
  await page.clock.setFixedTime(new Date('2026-11-20T12:00:00Z'))
  await openWork(page)
  await typeDraft(page, 'Time-limited local change')
  await page.clock.setFixedTime(new Date('2026-12-20T11:59:59Z'))
  await openWork(page)
  await expect(body(page)).toHaveText('Time-limited local change')
  await page.clock.setFixedTime(new Date('2026-12-20T12:00:00Z'))
  await openWork(page)
  await expect(body(page)).toHaveText('Server body')
  expect(calls).toEqual([])
})

test('announcement browser restores a correction draft while published readers keep the last revision', async ({ page, context }) => {
  await serve(context)
  let editable = true, version = '1', tag = `"${'a'.repeat(64)}"`, draftBody: string | null = null
  const path = `/api/v1/announcements/${workId}`
  const sent: string[] = []
  const announcement = () => ({ announcementId: workId, scopeKind: 'PLATFORM', scopeId: null, state: 'PUBLISHED', priority: 'NORMAL', requiresAck: false,
    visitorAdmission: false, expiresAt: null, pinPosition: null, version, revisionId: otherWorkId, title: 'Platform notice', body: 'Published notice',
    updatedAt: now, withdrawnAt: null, withdrawalExplanation: null })
  await context.route(/\/api\/v1\/announcements(?:[/?]|$)/, (route) => {
    const request = route.request(), name = new URL(request.url()).pathname
    const fulfill = (data: unknown, etag?: string) => route.fulfill({ json: { data }, headers: etag ? { ETag: etag } : {} })
    if (name === '/api/v1/announcements') return fulfill({ items: [announcement()], nextCursor: null })
    if (name === path) return fulfill(announcement(), tag)
    if (name === `${path}/authority`) return fulfill({ canManage: editable })
    if (name === `${path}/draft`) return fulfill(draftBody === null ? null : { announcementId: workId, baseRevision: otherWorkId, title: 'Platform notice', body: draftBody, updatedAt: now })
    if (name === `${path}/files`) return fulfill([])
    if (name === `${path}/commands` && request.method() === 'POST') {
      const { action, body: text } = request.postDataJSON()
      expect(action).toBe('SAVE_DRAFT')
      sent.push(request.headers()['if-match']!)
      draftBody = text; version = '2'; tag = `"${'b'.repeat(64)}"`
      return fulfill({ announcementId: workId, version, targetId: null, action: 'ANNOUNCEMENT_SAVE_DRAFT', outcome: 'SUCCEEDED', operationId: doneId, acceptedAt: now, repeated: false })
    }
    return route.fallback()
  })
  await page.goto(`/announcements?id=${workId}`)
  const editor = page.getByRole('textbox', { name: '草稿正文' })
  await editor.fill('Local correction')
  await editor.press('Control+a')
  await page.getByRole('group', { name: '草稿正文编辑工具' }).getByRole('button', { name: '加粗', exact: true }).click()
  await expect(editor.locator('strong')).toHaveText('Local correction')
  await expect(page.getByText('正在保存到此设备…')).toHaveCount(0)
  await page.reload()
  await expect(editor).toHaveText('Local correction')
  await expect(page.getByText('Published notice', { exact: true })).toBeVisible()
  expect(sent).toEqual([])
  editable = false
  await page.reload()
  await expect(page.getByText('Published notice', { exact: true })).toBeVisible()
  await expect(editor).toHaveCount(0)
  editable = true
  await page.reload()
  await expect(editor).toHaveText('Local correction')
  await page.getByRole('combobox', { name: '操作', exact: true }).selectOption('SAVE_DRAFT')
  await page.getByRole('checkbox', { name: '我确认保存正文草稿' }).check()
  await page.getByRole('button', { name: '保存正文草稿', exact: true }).click()
  await expect(page.getByText('已同步云端', { exact: true })).toBeVisible()
  await expect(page.getByText('Published notice', { exact: true })).toBeVisible()
  expect(draftBody).toBe('**Local correction**')
  expect(sent).toEqual([`"${'a'.repeat(64)}"`])
})

test('unopened poll restores drafts and compares the owning revision timestamp, not the deadline', async ({ page, context }) => {
  await serve(context)
  await page.clock.setFixedTime(new Date(now))
  const base = `/api/v1/polls/${workId}`
  const deadline = '2027-01-20T18:00:00Z'
  const latestAt = '2026-12-20T13:15:00Z'
  let version = 1, description = 'Server explanation', options = ['One', 'Two'], updatedAt = '2026-12-19T06:00:00Z'
  const writes: string[] = []
  const current = () => ({ effectiveState: 'DRAFT', options: options.map((label, position) => ({ label, position, optionId: position === 0 ? otherWorkId : fileId })),
    poll: { pollId: workId, scopeKind: 'PLATFORM', projectId: null, serverId: null, title: 'Draft poll', description, state: 'DRAFT', archived: false,
      version, privacy: 'PROTECTED', selectionMode: 'SINGLE_CHOICE', maxSelections: 1, abstention: false, resultVisibility: 'AFTER_CLOSE', outcomeType: 'SURVEY',
      quorum: null, ratioNumerator: null, ratioDenominator: null, visitorAdmission: false, visitorVoting: false, deadline, notifyEligible: false,
      cancellationReason: null, cancelledAt: null, cancelledBy: null, updatedAt } })
  await context.route(/\/api\/v1\/polls(?:[/?]|$)/, (route) => {
    const request = route.request(), path = new URL(request.url()).pathname
    const fulfill = (data: unknown, tag?: string) => route.fulfill({ json: { data }, headers: tag ? { ETag: tag } : {} })
    if (path === '/api/v1/polls') return fulfill({ items: [current()], nextCursor: null })
    if (path === base) return fulfill(current(), `"${String(version).repeat(64)}"`)
    if (path === `${base}/authority`) return fulfill({ canManage: true, canIntervene: false })
    if (path === `${base}/files`) return fulfill([])
    if (path === `${base}/draft` && request.method() === 'PUT') {
      const payload = request.postDataJSON()
      writes.push(request.headers()['if-match']!)
      expect(payload.version).toBe('2')
      description = payload.description; options = payload.options; updatedAt = '2026-12-20T14:00:00Z'; version++
      return fulfill({ operationId: doneId, pollId: workId, action: 'POLL_DRAFT_SAVED', outcome: 'SUCCEEDED', version: String(version), acceptedAt: now })
    }
    return route.fallback()
  })
  await page.goto(`/polls?poll=${workId}`)
  const edit = page.getByRole('button', { name: '编辑草稿', exact: true })
  const editor = page.getByRole('textbox', { name: '说明', exact: true })
  await edit.click()
  await editor.fill('Local explanation')
  await page.getByRole('textbox', { name: '选项（每行一项）' }).fill('One\nLocal option')
  await expect(page.getByText('未同步云端', { exact: true })).toBeVisible()
  await expect(page.getByText('正在保存到此设备…')).toHaveCount(0)
  description = 'Revised server explanation'; version = 2; updatedAt = latestAt
  await page.reload()
  await expect(page.getByText('Revised server explanation', { exact: true })).toBeVisible()
  await edit.click()
  const comparison = page.getByRole('region', { name: '说明差异' })
  await expect(comparison.locator('.cm-content').first()).toHaveText('Local explanation')
  await expect(comparison.locator('.cm-content').last()).toHaveText('Revised server explanation')
  const [revisionTime, deadlineTime, localTime] = await page.evaluate(values => {
    const format = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })
    return values.map(value => format.format(new Date(value)))
  }, [latestAt, deadline, now])
  await expect(page.getByText(`我的本地保存时间：${localTime}`, { exact: true })).toBeVisible()
  await expect(page.getByText(`服务器最新内容修改时间：${revisionTime}`, { exact: true })).toBeVisible()
  await expect(page.getByText(`服务器最新内容修改时间：${deadlineTime}`, { exact: true })).toHaveCount(0)
  expect(writes).toEqual([])
  await comparison.getByRole('button', { name: '采用我的修改' }).click()
  await page.getByRole('button', { name: '应用合并结果' }).click()
  await expect(editor).toHaveText('Local explanation')
  await expect(page.getByRole('textbox', { name: '选项（每行一项）' })).toHaveValue('One\nLocal option')
  expect(writes).toEqual([])
  await page.getByRole('checkbox', { name: '确认按以上配置保存草稿，不会自动开放。' }).check()
  await page.getByRole('button', { name: '保存草稿', exact: true }).click()
  await expect(page.getByText('服务已确认 POLL_DRAFT_SAVED', { exact: false })).toBeVisible()
  await expect(page.getByText('Local explanation', { exact: true })).toBeVisible()
  expect(writes).toEqual([`"${'2'.repeat(64)}"`])
})

test('project profile reopens authorized plain text and keeps the versioned manual commit', async ({ page, context }) => {
  await serve(context)
  let summary = 'Current project summary', version = '9'
  const writes: string[] = []
  const profile = () => ({ projectId: workId, name: 'Governed project', summary, lifecycle: 'ACTIVE', visibility: 'MEMBER_VISIBLE', createdAt: now })
  await context.route(/\/api\/v1\/projects(?:[/?]|$)/, (route) => {
    const request = route.request(), path = new URL(request.url()).pathname
    const base = `/api/v1/projects/${workId}`
    const data = (value: unknown, etag?: string) => route.fulfill({ json: { data: value }, headers: etag ? { ETag: etag } : {} })
    if (path === base) return data({ ...profile(), revision: version }, `"v${version}"`)
    if (path === `${base}/governance`) return data({ ...profile(), managementVersion: version, ownerSetVersion: '7',
      archiveReason: null, visitorAdmission: false, suspension: { imposed: false, until: null } }, `"v${version}"`)
    if (path === `${base}/authority`) return data({ projectId: workId, managementVersion: version, ownerSetVersion: '7', relationship: 'OWNER',
      readable: true, mutable: true, memberManage: false, profileUpdate: true, owner: true, platformReview: false })
    if (path === `${base}/profile` && request.method() === 'PUT') {
      const payload = request.postDataJSON()
      expect(payload.ownerSetVersion).toBe('7'); expect(payload.managementVersion).toBe('9')
      writes.push(request.headers()['if-match']!)
      summary = payload.summary; version = '10'
      return data({ operationId: doneId, projectId: workId, targetId: workId, action: 'PROJECT_PROFILE_CHANGED', outcome: 'SUCCEEDED',
        acceptedAt: now, repeated: false, notificationStatus: 'INTENT_RECORDED' })
    }
    return route.fallback()
  })
  const inspect = async () => {
    await page.getByRole('button', { name: '检查所选项目治理与当前权限' }).click()
    await page.getByRole('button', { name: '检查当前项目资料版本' }).click()
  }
  await page.goto(`/manage/projects?project=${workId}`)
  await inspect()
  const editor = page.getByRole('textbox', { name: /项目简介（可选纯文本/ })
  await editor.fill('Local <b>plain text</b>')
  await expect(page.getByText('正在保存到此设备…')).toHaveCount(0)
  await page.reload()
  await inspect()
  await expect(editor).toHaveValue('Local <b>plain text</b>')
  expect(writes).toEqual([])
  await page.getByRole('checkbox', { name: /确认保存已检查项目资料/ }).check()
  await page.getByRole('button', { name: '明确保存项目资料' }).click()
  await expect(page.getByText('原资料保存回执 PROJECT_PROFILE_CHANGED', { exact: false })).toBeVisible()
  expect(summary).toBe('Local <b>plain text</b>')
  expect(writes).toEqual(['"v9"'])
})
