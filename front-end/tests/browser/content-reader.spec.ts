import { createHash } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { devices, expect, test } from '@playwright/test'
import type { Locator, Page, Route } from '@playwright/test'
import { markdownSource, openMarkdownSource, selectSourceLines } from '../fixtures/markdown-editor'

const principal = '00000000-0000-0000-0000-000000000001'
const other = '00000000-0000-0000-0000-000000000002'
const login = { 'X-Laslog-Login-Context': '00000000-0000-0000-0000-000000000004' }
const work = '00000000-0000-0000-0000-000000000003'
const readURL = `/works?work=${work}`
const workAPI = `/api/v1/works/${work}`
const file = (n: number, owner = work) => `/api/v1/works/${owner}/files/00000000-0000-0000-0000-${String(n).padStart(12, '0')}/content?disposition=inline`
const png = [
  'iVBORw0KGgoAAAANSUhEUgAAACQAAAAYCAIAAAAd2sgZAAAAPElEQVR4nGNoyv8ER2nB1+CIFuIMo5ZRxTJaW4AsPmoZdSwbvqlx+Fo2fFPj8LVs+KbG4WvZ8E2Nw9YyAGKW0KwbekXpAAAAAElFTkSuQmCC',
  'iVBORw0KGgoAAAANSUhEUgAAABgAAAAYCAIAAABvFaqvAAAAN0lEQVR4nGMw6SqDI4m8KDgiVZxhGBtEiWZk8eFs0OCLtcFn0OCLtcFn0OCLtcFn0OCLtUFnEADoSVafVVF6RwAAAABJRU5ErkJggg==',
  'iVBORw0KGgoAAAANSUhEUgAAABgAAAAkCAIAAAAcrW15AAAASUlEQVR4nGM4UOICR0siNOCIVHGGYWwQJZqRxYezQYMv1gafQYMv1gafQYMv1gafQYMv1gafQYMv1gafQYMv1gafQYMv1gadQQBU92d97YBhKQAAAABJRU5ErkJggg==',
]
const authority = { readable: true, mutable: true, edit: true, publish: false, archive: false, owner: false, platformReview: false, visibilityManage: false, visitorAdmissionManage: false, attributionManage: false, draftDelete: false, deletionRequest: false, deletionCancel: false }

async function fixture(page: Page, runtime: { body: string, revision?: string, principal?: string, denied?: boolean, expired?: boolean, downloadable?: number }, image: (route: Route) => Promise<void>) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const account = runtime.principal ?? principal
    const data = (value: unknown) => route.fulfill({ headers: url.pathname === '/api/v1/entry-state' ? login : {}, json: { data: value } })
    const entry = { relationship: 'MEMBER', principalId: account, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } }
    if (url.pathname === '/api/auth/session') {
      if (runtime.expired) return route.fulfill({ status: 401, json: { error: { code: 'SESSION_EXPIRED' } } })
      return route.fulfill({ headers: login, json: { authenticated: true, user: { sub: other, username: 'Fixture account' } } })
    }
    if (url.pathname === '/api/auth/csrf') return route.fulfill({ headers: login, json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } })
    if (url.pathname === '/api/auth/logout') {
      runtime.expired = true
      return route.fulfill({ status: 303, headers: { location: '/signed-out' } })
    }
    if (url.pathname === '/api/v1/entry-state') return data(entry)
    if (url.pathname === '/api/v1/overview/home') return data({ entry, sections: {} })
    if (url.pathname === '/api/v1/me/notifications/unread-count') return data('0')
    if (url.pathname.endsWith('/content')) return image(route)
    if (url.pathname.startsWith(`${workAPI}/files/`) && !url.pathname.endsWith('/summary')) {
      const id = url.pathname.split('/').at(-1)!
      const uses = Number(id.slice(-12)) === runtime.downloadable ? ['INLINE_IMAGE', 'DOWNLOAD_ATTACHMENT'] : ['INLINE_IMAGE']
      return route.fulfill({ headers: { ETag: '"v7"' }, json: { data: { fileId: id, name: 'source.gif', size: '100', uses, usageState: 'USED', sha256: '0'.repeat(64), createdAt: '2026-12-12T12:00:00Z' } } })
    }
    if (url.pathname === workAPI) {
      if (runtime.denied) return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
      const version = runtime.revision ?? '7'
      return route.fulfill({ headers: { ETag: `"v${version}"` }, json: { data: { workId: work, owner: { type: 'PERSONAL', id: principal }, state: 'PUBLISHED', everPublished: true, visibility: 'MEMBER_VISIBLE', visitorAdmission: false, title: 'Reader fixture', summary: null, body: runtime.body, coverFileId: null, version, createdAt: '2026-12-12T12:00:00Z', updatedAt: '2026-12-12T12:00:00Z' } } })
    }
    if (url.pathname === `${workAPI}/authority`) {
      return runtime.denied ? route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } }) : data(authority)
    }
    if (url.pathname === `${workAPI}/files` || url.pathname === `${workAPI}/attributions`) return data({ items: [], nextCursor: null })
    return route.fulfill({ status: 404 })
  })
}

test('protected gallery deduplicates, rejects injected sources, and opens original only on an explicit keyboard action', async ({ page }, testInfo) => {
  const requests: string[] = []
  const referrers: (string | undefined)[] = []
  const external: string[] = []
  await page.route('https://example.invalid/**', async (route) => { external.push(route.request().url()); await route.abort() })
  const body = [
    '# Frame', ':::laslog-gallery 3', `![Landscape](${file(1)})`, `![Square](${file(2)})`, `![Portrait](${file(3)})`, ':::laslog-end Three%20protected%20views',
    `:::laslog-image right 50`, `![Duplicate](${file(1)})`, ':::laslog-end A%20separate%20caption',
    `![Other work](${file(4, other)})`, `![Extra query](${file(5)}&variant=thumbnail)`, '![External](https://example.invalid/no-image)',
    '<img src="https://example.invalid/no-html" onerror="alert(1)">', '[Email](mailto:private@example.invalid) · [External link](https://example.invalid/voluntary)', '## Frame {#frame}', '### Frame {#frame}',
  ].join('\n\n')
  await fixture(page, { body }, async (route) => {
    const url = new URL(route.request().url())
    requests.push(url.pathname + url.search)
    referrers.push((await route.request().allHeaders()).referer)
    const slot = Number(url.pathname.split('/').at(-2)!.at(-1)) - 1
    await route.fulfill({ contentType: 'image/png', body: Buffer.from(png[slot]!, 'base64') })
  })
  await page.setViewportSize({ width: 1440, height: 1000 })
  await page.goto(readURL)
  const landscape = page.getByRole('button', { name: '查看图片：Landscape' })
  const square = page.getByRole('img', { name: 'Square' }), portrait = page.getByRole('img', { name: 'Portrait' })
  await expect(landscape).toBeVisible()
  await expect(square).toBeVisible()
  await expect(portrait).toBeVisible()
  const sameRow = async () => page.locator('.gallery img').evaluateAll((images: HTMLImageElement[]) => {
    const bounds = images.map(el => el.getBoundingClientRect())
    return bounds.length === 3 && bounds[0]!.width > bounds[1]!.width && bounds[1]!.width > bounds[2]!.width
      && bounds.every(rect => Math.abs(rect.top - bounds[0]!.top) < 1 && Math.abs(rect.height - bounds[0]!.height) < 1)
  })
  await expect.poll(sameRow).toBe(true)
  await expect(page.getByRole('button', { name: '查看图片：Duplicate' })).toBeVisible()
  expect(requests).toEqual([1, 2, 3].map(n => `${file(n)}&variant=preview`))
  expect(referrers.filter(Boolean)).toEqual([])
  await expect(page.getByText('Other work · 图片不可用')).toBeVisible()
  await expect(page.getByText('Extra query · 图片不可用')).toBeVisible()
  await expect(page.getByText('External · 图片不可用')).toBeVisible()
  await expect(page.getByRole('link', { name: 'Email' })).toHaveCount(0)
  await expect(page.getByRole('link', { name: 'External link' })).toHaveAttribute('referrerpolicy', 'no-referrer')
  expect(external).toEqual([])
  await landscape.focus()
  await page.keyboard.press('Enter')
  const dialog = page.getByRole('dialog', { name: '图片查看器' })
  await expect(dialog.getByRole('button', { name: '关闭' })).toBeFocused()
  await expect(dialog.getByText('Three protected views')).toBeVisible()
  await expect(dialog.getByRole('img', { name: 'Landscape' })).toBeVisible()
  expect(requests).toHaveLength(3)
  await dialog.getByRole('button', { name: '显示原图' }).press('Enter')
  await expect(dialog.getByText('正在显示原图')).toBeVisible()
  expect(requests.at(-1)).toBe(file(1))
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  await expect(landscape).toBeFocused()
  await page.screenshot({ path: testInfo.outputPath('reader-desktop.png'), fullPage: true })
  await page.setViewportSize({ width: 375, height: 812 })
  await expect.poll(async () => (await portrait.boundingBox())!.y > (await square.boundingBox())!.y).toBe(true)
  const gallery = page.locator('.gallery')
  expect((await square.boundingBox())!.width / (await gallery.boundingBox())!.width).toBeGreaterThan(.9)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('reader-mobile.png'), fullPage: true })
})

const fixtureRaster = (name: string) => readFile(new URL(`../../../back-end/laslog-server/laslog-core/src/unitTest/resources/media/${name}`, import.meta.url))

async function imagePixel(image: Locator) {
  const screenshot = await image.screenshot()
  return image.page().evaluate(async (encoded) => {
    const screen = new Image()
    screen.src = `data:image/png;base64,${encoded}`
    await screen.decode()
    const canvas = document.createElement('canvas')
    canvas.width = canvas.height = 1
    const context = canvas.getContext('2d')!
    // A fractional screenshot boundary can include the viewer background. Sample the image interior.
    context.drawImage(screen, Math.floor(screen.naturalWidth / 2), Math.floor(screen.naturalHeight / 2), 1, 1, 0, 0, 1, 1)
    return [...context.getImageData(0, 0, 1, 1).data]
  }, screenshot.toString('base64'))
}

test('animated entries stay on the first frame until Play and discard the previous original and download authority', async ({ page }, testInfo) => {
  const calls: string[] = []
  const gif = await fixtureRaster('two-frame.gif'), webp = await fixtureRaster('compact-animation.webp')
  const frame = await fixtureRaster('first-frame.png'), webpFrame = await fixtureRaster('compact-first-frame.png')
  let warm = false
  let permit = true
  const runtime = { body: `:::laslog-gallery 2\n\n![GIF](${file(11)})\n\n![WebP](${file(12)})\n\n:::laslog-end Clips`, downloadable: 11 }
  await fixture(page, runtime, async (route) => {
    const url = new URL(route.request().url())
    calls.push(url.pathname + url.search)
    const second = url.pathname.endsWith('0012/content')
    if (url.searchParams.has('variant')) {
      if (second && !warm) return route.fulfill({ status: 503 })
      return route.fulfill({ contentType: 'image/png', headers: { 'X-Image-Animated': 'true' }, body: second ? webpFrame : frame })
    }
    if (url.searchParams.get('disposition') === 'attachment') {
      if (!permit || !url.searchParams.has('purpose') || second) return route.fulfill({ status: 404 })
      return route.fulfill({ contentType: 'application/octet-stream', body: gif })
    }
    return route.fulfill({ contentType: second ? 'image/webp' : 'image/gif', body: second ? webp : gif })
  })
  await page.goto(readURL)
  const launch = page.getByRole('button', { name: '查看图片：GIF' })
  await expect(launch).toBeEnabled()
  await expect(page.getByRole('button', { name: '重试预览' })).toBeVisible()
  warm = true
  await page.getByRole('button', { name: '重试预览' }).click()
  await expect(page.getByRole('button', { name: '查看图片：WebP' })).toBeEnabled()
  expect(calls).toEqual([`${file(11)}&variant=preview`, `${file(12)}&variant=preview`, `${file(12)}&variant=preview`])
  await launch.click()
  const dialog = page.getByRole('dialog', { name: '图片查看器' })
  const image = dialog.getByRole('img', { name: 'GIF' })
  await expect(dialog.getByText('动图 · 静态预览')).toBeVisible()
  await expect.poll(() => imagePixel(image)).toEqual([255, 0, 0, 255])
  expect(calls).toHaveLength(3)
  await dialog.getByRole('button', { name: '播放动图' }).click()
  await expect(dialog.getByText('正在播放动图')).toBeVisible()
  await expect.poll(async () => (await imagePixel(image))[1], { intervals: [30, 30, 30] }).toBe(255)
  const original = (await image.getAttribute('src'))!
  expect(calls.at(-1)).toBe(file(11))
  const download = dialog.getByRole('button', { name: '下载原图' })
  const downloaded = page.waitForEvent('download')
  await download.click()
  expect((await downloaded).suggestedFilename()).toBe('source.gif')
  expect(calls.at(-1)).toMatch(/disposition=attachment&purpose=DOWNLOAD_ATTACHMENT$/)
  permit = false
  await download.click()
  await expect(dialog.getByText('无法下载原图')).toBeVisible()
  await expect(image).toHaveAttribute('src', original)
  await dialog.getByRole('button', { name: '下一张' }).click()
  await expect(dialog.getByRole('img', { name: 'WebP' })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '下载原图' })).toHaveCount(0)
  expect(await page.evaluate(url => fetch(url).then(() => true, () => false), original)).toBe(false)
  expect(calls.filter(path => path === file(12))).toHaveLength(0)
  await page.screenshot({ path: testInfo.outputPath('viewer-desktop-static-webp.png') })
  await dialog.getByRole('button', { name: '播放动图' }).click()
  await expect(dialog.getByText('正在播放动图')).toBeVisible()
  await expect.poll(async () => (await imagePixel(dialog.getByRole('img', { name: 'WebP' })))[1], { intervals: [30, 30, 30] }).toBeGreaterThan(200)
  expect(calls.at(-1)).toBe(file(12))
  const webpOriginal = (await dialog.getByRole('img', { name: 'WebP' }).getAttribute('src'))!
  await page.keyboard.press('Escape')
  await expect(launch).toBeFocused()
  expect(await page.evaluate(url => fetch(url).then(() => true, () => false), webpOriginal)).toBe(false)
})

test('mobile APNG poster, explicit keyboard Play without a poster, and hidden owner denial', async ({ browser, baseURL }, testInfo) => {
  const context = await browser.newContext({ ...devices['Pixel 5'], baseURL, reducedMotion: 'reduce' })
  try {
    const page = await context.newPage()
    const originals = await Promise.all(['default-frame.png', 'separate-poster.png'].map(name => readFile(
      new URL(`../../../back-end/laslog-server/laslog-core/src/testFixtures/resources/media/${name}`, import.meta.url),
    )))
    const poster = await page.evaluate(() => {
      const canvas = document.createElement('canvas')
      canvas.width = 24; canvas.height = 16
      const paint = canvas.getContext('2d')!
      paint.fillStyle = '#0000ff'; paint.fillRect(0, 0, 24, 16)
      return canvas.toDataURL().split(',')[1]!
    })
    const calls: string[] = []
    let missingFile = false
    const runtime = { body: [`![First frame](${file(11)})`, `![Separate poster](${file(12)})`, `![Unknown image](${file(13)})`].join('\n\n'), denied: false }
    await fixture(page, runtime, async (route) => {
      const url = new URL(route.request().url())
      calls.push(url.pathname + url.search)
      if (runtime.denied || (missingFile && url.pathname.endsWith('0013/content'))) return route.fulfill({ status: 404 })
      const second = url.pathname.endsWith('0012/content')
      if (!url.searchParams.has('variant')) return route.fulfill({ contentType: 'image/png', body: originals[second ? 1 : 0] })
      if (second) return route.fulfill({ contentType: 'image/png', headers: { 'X-Image-Animated': 'true' }, body: Buffer.from(poster, 'base64') })
      return route.fulfill({ status: 503, json: { error: { code: url.pathname.endsWith('0011/content') ? 'ANIMATED_PREVIEW_UNAVAILABLE' : 'FILE_STORAGE_UNAVAILABLE' } } })
    })
    await page.goto(readURL)
    const missing = page.getByRole('button', { name: '打开动图播放选项：First frame' })
    const ready = page.getByRole('button', { name: '查看图片：Separate poster' })
    await expect(ready).toBeEnabled()
    await expect(page.getByText('Unknown image · 静态预览暂不可用')).toBeVisible()
    await expect(page.getByRole('button', { name: '打开动图播放选项：Unknown image' })).toHaveCount(0)
    expect(calls.every(call => call.includes('&variant=preview'))).toBe(true)
    missingFile = true
    const fileOnly = page.waitForResponse(response => response.url().endsWith(`${workAPI}/authority`) && response.status() === 200)
    await page.locator('.work-image-frame').filter({ hasText: 'Unknown image' }).getByRole('button', { name: '重试预览' }).tap()
    await fileOnly
    await expect(page.getByText('Unknown image · 图片不可用')).toBeVisible()
    await expect(ready).toBeEnabled()
    await missing.press('Enter')
    const dialog = page.getByRole('dialog', { name: '图片查看器' })
    await expect(dialog.getByText(/选择播放动图才会请求原图/)).toBeVisible()
    expect(calls).not.toContain(file(11))
    await dialog.getByRole('button', { name: '播放动图' }).press('Enter')
    const firstImage = dialog.getByRole('img', { name: 'First frame' })
    await expect(firstImage).toBeVisible()
    await expect(dialog.getByRole('button', { name: '停止播放' })).toBeFocused()
    const original = (await firstImage.getAttribute('src'))!
    expect(calls.at(-1)).toBe(file(11))
    await page.keyboard.press('ArrowRight')
    const secondImage = dialog.getByRole('img', { name: 'Separate poster' })
    await expect(secondImage).toBeVisible()
    await expect.poll(() => imagePixel(secondImage)).toEqual([0, 0, 255, 255])
    expect(await page.evaluate(url => fetch(url).then(() => true, () => false), original)).toBe(false)
    expect(calls).not.toContain(file(12))
    await page.screenshot({ path: testInfo.outputPath('apng-mobile-poster.png') })
    const preview = (await secondImage.getAttribute('src'))!
    runtime.denied = true
    const checked = page.waitForResponse(response => response.url().endsWith(`${workAPI}/authority`) && response.status() === 404)
    // Deny a different image so the remaining poster can only disappear via owner recheck.
    await page.keyboard.press('ArrowLeft')
    await dialog.getByRole('button', { name: '播放动图' }).tap()
    await checked
    await expect(dialog).toHaveCount(0)
    await expect(ready).toHaveCount(0)
    expect(await page.evaluate(url => fetch(url).then(() => true, () => false), preview)).toBe(false)
  } finally { await context.close() }
})

test('viewer fits a long image and supports desktop wheel, drag, double-click, keyboard and ordered navigation', async ({ page }) => {
  const tall = Buffer.from(await page.evaluate(() => {
    const canvas = document.createElement('canvas')
    canvas.width = 120; canvas.height = 2400
    const context = canvas.getContext('2d')!
    context.fillStyle = '#1d69b1'; context.fillRect(0, 0, 120, 2400)
    return canvas.toDataURL().split(',')[1]!
  }), 'base64')
  const body = `:::laslog-gallery 2\n\n![Tall](${file(1)})\n\n![Square](${file(2)})\n\n:::laslog-end`
  await fixture(page, { body }, route => route.fulfill({ contentType: 'image/png', body: route.request().url().includes('000000000001/content') ? tall : Buffer.from(png[1]!, 'base64') }))
  await page.setViewportSize({ width: 1000, height: 700 })
  await page.goto(readURL)
  const square = page.getByRole('button', { name: '查看图片：Square' })
  await square.scrollIntoViewIfNeeded()
  await square.click()
  const dialog = page.getByRole('dialog'), stage = dialog.locator('.viewer-stage')
  const fit = dialog.getByRole('button', { name: '还原适合窗口' })
  await page.keyboard.press('ArrowLeft')
  const image = dialog.getByRole('img', { name: 'Tall' })
  await expect(image).toBeVisible()
  const bounds = (await stage.boundingBox())!, picture = (await image.boundingBox())!
  expect(picture.height).toBeGreaterThan(bounds.height - 2)
  expect(picture.height).toBeLessThanOrEqual(bounds.height + 1)
  const cx = bounds.x + bounds.width / 2, cy = bounds.y + bounds.height / 2
  await page.mouse.move(cx, cy)
  await page.mouse.wheel(0, -370)
  await expect(fit).not.toHaveText('100%')
  const before = (await image.boundingBox())!.y
  await page.mouse.down(); await page.mouse.move(cx, cy + 90, { steps: 5 }); await page.mouse.up()
  await expect.poll(async () => (await image.boundingBox())!.y).toBeGreaterThan(before + 40)
  await page.mouse.dblclick(cx, cy)
  await expect(fit).toHaveText('100%')
  await page.mouse.dblclick(cx, cy)
  await expect(fit).toHaveText('250%')
  await page.keyboard.press('0')
  await expect(fit).toHaveText('100%')
  await page.keyboard.press('ArrowRight')
  await expect(dialog.getByRole('img', { name: 'Square' })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '下一张' })).toBeDisabled()
  await page.keyboard.press('Escape')
  await expect(square).toBeFocused()
})

test('touch pinch and swipe in Chromium switch only between visible, authorized body images', async ({ browser, baseURL }, testInfo) => {
  const context = await browser.newContext({ ...devices['Pixel 5'], baseURL, reducedMotion: 'reduce' })
  try {
    const page = await context.newPage()
    await fixture(page, { body: [`![One](${file(1)})`, `![Two](${file(2)})`, `![Forbidden](${file(3, other)})`].join('\n\n') },
      route => route.fulfill({ contentType: 'image/png', body: Buffer.from(png[0]!, 'base64') }))
    await page.goto(readURL)
    await expect(page.getByRole('button', { name: '查看图片：Two' })).toBeEnabled()
    await page.getByRole('button', { name: '查看图片：One' }).tap()
    const dialog = page.getByRole('dialog'), stage = dialog.locator('.viewer-stage')
    const ready = dialog.getByRole('button', { name: '还原适合窗口' })
    const rect = (await stage.boundingBox())!, x = rect.x + rect.width / 2, y = rect.y + rect.height / 2
    const client = await context.newCDPSession(page)
    await client.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: x - 18, y, id: 1 }, { x: x + 18, y, id: 2 }] })
    await client.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x: x - 75, y, id: 1 }, { x: x + 75, y, id: 2 }] })
    await client.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    await expect(ready).not.toHaveText('100%')
    await ready.tap()
    await client.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: x + 95, y, id: 1 }] })
    await client.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x: x - 95, y, id: 1 }] })
    await client.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    await expect(dialog.getByRole('img', { name: 'Two' })).toBeVisible()
    await expect(dialog.getByRole('button', { name: '下一张' })).toBeDisabled()
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
    await page.screenshot({ path: testInfo.outputPath('viewer-mobile-touch.png') })
  } finally { await context.close() }
})

test('revocation on a protected fetch removes visible bytes without a speculative original request', async ({ page }) => {
  const calls: string[] = []
  const body = [`![Visible](${file(1)})`, 'Spaced paragraph. '.repeat(160), `![Revoked](${file(2)})`].join('\n\n')
  await fixture(page, { body }, async (route) => {
    const url = new URL(route.request().url())
    calls.push(url.pathname + url.search)
    if (url.pathname.endsWith('0002/content')) return route.fulfill({ status: 403 })
    return route.fulfill({ contentType: 'image/png', body: Buffer.from(png[0]!, 'base64') })
  })
  await page.setViewportSize({ width: 600, height: 640 })
  await page.goto(readURL)
  await expect(page.getByRole('img', { name: 'Visible' })).toBeVisible()
  expect(calls).toEqual([`${file(1)}&variant=preview`])
  await page.locator('.markdown-figure').last().scrollIntoViewIfNeeded()
  await expect(page.getByText('Revoked · 图片不可用')).toBeVisible()
  await expect(page.getByText('Visible · 图片不可用')).toBeAttached()
  await expect(page.getByRole('img', { name: 'Visible' })).toHaveCount(0)
  expect(calls).toEqual([`${file(1)}&variant=preview`, `${file(2)}&variant=preview`])
})

test('chapters honor stable hashes, editor order, and an opt-in isolated reading position', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  const runtime = { body: ['# Beginning', `![First](${file(1)})`, `![Second](${file(2)})`, 'Text. '.repeat(260), '## Middle {#stable}', 'Text. '.repeat(260), '### End {#stable}', 'Text. '.repeat(220)].join('\n\n'), revision: '7', principal }
  await fixture(page, runtime, async route => route.fulfill({ contentType: 'image/png', body: Buffer.from(png[0]!, 'base64') }))
  await page.setViewportSize({ width: 1280, height: 800 })
  await page.goto(readURL)
  const toc = page.getByRole('navigation', { name: '文章目录' })
  await expect(toc.getByRole('link', { name: 'Middle' })).toHaveAttribute('href', '#stable')
  await expect(toc.getByRole('link', { name: 'End' })).toHaveAttribute('href', '#end')
  await page.getByRole('button', { name: '复制章节链接：Beginning' }).click()
  expect(await page.evaluate(() => navigator.clipboard.readText())).toContain(`${readURL}#beginning`)
  await page.getByRole('checkbox', { name: /记住这部作品/ }).check()
  await toc.getByRole('link', { name: 'Middle' }).click()
  await expect(page.getByRole('heading', { name: 'Middle' })).toBeFocused()
  await expect(toc.getByRole('link', { name: 'Middle' })).toHaveAttribute('aria-current', 'location')
  const key = `laslog:work-reading:v1:${principal}:${work}`
  await expect.poll(() => page.evaluate(k => localStorage.getItem(k), key)).toMatch(/"chapter":"[a-f0-9]{64}"/)
  await page.goto(`${readURL}#end`)
  await expect(toc.getByRole('link', { name: 'End' })).toHaveAttribute('aria-current', 'location')
  await expect(page.getByRole('button', { name: '继续上次阅读' })).toHaveCount(0)
  await page.goto(readURL)
  await expect(page.getByRole('button', { name: '继续上次阅读' })).toBeVisible()
  await page.getByRole('button', { name: '继续上次阅读' }).click()
  await expect(page.locator('.markdown-article [data-markdown-heading]:focus')).toHaveCount(1)
  runtime.principal = other
  await page.goto(readURL)
  await expect(page.getByRole('checkbox', { name: /记住这部作品/ })).not.toBeChecked()
  await expect(page.getByRole('button', { name: '继续上次阅读' })).toHaveCount(0)
  await page.getByRole('checkbox', { name: /记住这部作品/ }).check()
  await toc.getByRole('link', { name: 'End' }).click()
  const otherKey = `laslog:work-reading:v1:${other}:${work}`
  await expect.poll(() => page.evaluate(k => localStorage.getItem(k), otherKey)).toMatch(/"chapter":"[a-f0-9]{64}"/)

  await page.getByRole('button', { name: '编辑当前内容' }).click()
  const editor = await openMarkdownSource(page)
  await selectSourceLines(editor, '![First]', '![Second]')
  await page.getByRole('button', { name: '图片排版' }).click()
  await page.getByRole('button', { name: '上移第 2 张' }).click()
  await page.getByRole('textbox', { name: '图注（选填）' }).fill('An independent caption')
  await page.getByRole('button', { name: '应用图片排版' }).click()
  expect(await markdownSource(editor)).toContain(`:::laslog-gallery 2\n\n![Second](${file(2)})\n\n![First](${file(1)})`)
  await page.getByRole('button', { name: '章节标识', exact: true }).click()
  await expect(page.getByText(/固定标识重复/)).toBeVisible()
  await page.getByRole('button', { name: '预览', exact: true }).click()
  await expect(page.getByText('An independent caption')).toBeVisible()
  await expect(page.locator('#stable')).toHaveCount(1)
  await expect(page.getByRole('checkbox', { name: /记住这部作品/ })).toHaveCount(0)
  runtime.principal = principal
  const readerTab = await context.newPage()
  await fixture(readerTab, runtime, async route => route.fulfill({ contentType: 'image/png', body: Buffer.from(png[0]!, 'base64') }))
  await readerTab.goto(readURL)
  await expect(readerTab.getByRole('button', { name: '继续上次阅读' })).toBeVisible()
  await readerTab.getByRole('button', { name: '查看图片：First' }).click()
  const protectedDialog = readerTab.getByRole('dialog', { name: '图片查看器' })
  await protectedDialog.getByRole('button', { name: '显示原图' }).click()
  await expect(protectedDialog.getByText('正在显示原图')).toBeVisible()
  const previousOriginal = (await protectedDialog.getByRole('img', { name: 'First' }).getAttribute('src'))!
  await page.getByRole('link', { name: /会话与安全：Fixture account/ }).click()
  const control = page.getByRole('button', { name: '退出此浏览器' })
  page.once('dialog', dialog => dialog.dismiss())
  await control.click()
  await expect(control).toBeEnabled()
  expect(await page.evaluate(k => localStorage.getItem(k), key)).not.toBeNull()
  await expect(readerTab.getByRole('heading', { name: 'Reader fixture' })).toBeVisible()
  page.once('dialog', dialog => dialog.accept())
  await control.click()
  await expect(page).toHaveURL(/\/signed-out$/)
  await expect(readerTab.getByRole('heading', { name: 'Reader fixture' })).toHaveCount(0)
  await expect(protectedDialog).toHaveCount(0)
  expect(await readerTab.evaluate(url => fetch(url).then(() => true, () => false), previousOriginal)).toBe(false)
  expect(await page.evaluate(k => localStorage.getItem(k), key)).toBeNull()
  expect(await page.evaluate(k => localStorage.getItem(k), otherKey)).toMatch(/"chapter":"[a-f0-9]{64}"/)
})

test('owner-qualified resources stay opaque until authorized and can be inserted directly in visual mode', async ({ page }) => {
  const target = '00000000-0000-0000-0000-000000000017'
  const denied = '00000000-0000-0000-0000-000000000018'
  const allowedToken = `:user[]{id="${target}"}`
  const deniedToken = `:user[Confidential alias]{id="${denied}"}`
  const canonical = `# Indexed reader\n\nOne ${allowedToken} and ${deniedToken}.\n\nNext paragraph.`
  const requests: string[] = []
  const projection = { kind: 'user', id: target, title: 'Authorized person' }
  let backlinksAllowed = true
  let version = '7'
  let saved = canonical
  await fixture(page, { body: '' }, async route => route.abort())
  await page.route(`**${workAPI}`, route => route.fulfill({ headers: { ETag: `"v${version}"` }, json: { data: {
    workId: work, owner: { type: 'PERSONAL', id: principal }, state: 'PUBLISHED', everPublished: true,
    visibility: 'MEMBER_VISIBLE', visitorAdmission: false, title: 'Reference fixture', summary: null, body: '',
    referenceContent: true, coverFileId: null, version, createdAt: '2026-12-12T12:00:00Z', updatedAt: '2026-12-12T12:00:00Z',
  } } }))
  await page.route(`**${workAPI}/content?**`, (route) => {
    const view = new URL(route.request().url()).searchParams.get('view')!
    requests.push(view)
    return route.fulfill({ json: { data: { version, markdown: view === 'author' ? saved : saved.replace(deniedToken, '资源不可用'), resources: view === 'author' ? null : [projection] } } })
  })
  await page.route(`**${workAPI}/publication-mentions`, route => route.fulfill({ json: { data: [] } }))
  await page.route(`**${workAPI}/content`, (route) => {
    const request = route.request()
    expect(request.method()).toBe('PUT')
    expect(request.headers()['if-match']).toBe('"v7"')
    const body = request.postDataJSON()
    expect(body).toEqual({ version: '7', title: 'Reference fixture', summary: null, body: expect.any(String), confirmed: true })
    saved = body.body
    version = '8'
    return route.fulfill({ json: { data: {
      action: 'WORK_CONTENT_UPDATED', outcome: 'SUCCEEDED', operationId: other, targetId: work,
      workId: work, acceptedAt: '2026-12-12T12:00:00Z', workVersion: version, filesVersion: '2', repeated: false,
    } } })
  })
  await page.route(`**${workAPI}/reference-targets`, async (route) => {
    requests.push('qualify')
    expect(route.request().method()).toBe('POST')
    expect(await route.request().headerValue('x-csrf-token')).toMatch(/^fixture-proof/)
    const body = route.request().postDataJSON()
    expect(body).toEqual({ targets: [{ kind: 'user', id: target }] })
    return route.fulfill({ json: { data: [projection] } })
  })
  await page.route(`**${workAPI}/referenced-by`, (route) => {
    requests.push('backlinks')
    return backlinksAllowed
      ? route.fulfill({ json: { data: { items: [{ field: 'ANNOUNCEMENT_BODY', id: other, title: 'Shared bulletin' }], nextCursor: null } } })
      : route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
  })

  await page.goto(readURL)
  await expect(page.getByRole('link', { name: 'Authorized person' })).toHaveAttribute('href', `/profiles/${target}`)
  await expect(page.getByText(/One .*资源不可用/)).toBeVisible()
  await expect(page.locator('body')).not.toContainText('Confidential alias')
  await expect(page.locator(`a[href*="${denied}"]`)).toHaveCount(0)
  expect(requests).toEqual(['reader'])

  const backlinks = page.getByText('被引用', { exact: true })
  await backlinks.click()
  await expect(page.getByRole('link', { name: 'Shared bulletin' })).toHaveAttribute('href', `/announcements?id=${other}`)
  await backlinks.click()
  backlinksAllowed = false
  await backlinks.click()
  await expect(page.getByText('当前无法读取引用。')).toBeVisible()
  await expect(page.getByRole('link', { name: 'Shared bulletin' })).toHaveCount(0)

  await page.getByRole('button', { name: '编辑当前内容' }).click()
  const visual = page.locator('.ProseMirror[role="textbox"]')
  await expect(visual.getByText('站内资源', { exact: true })).toHaveCount(2)
  await expect(visual).not.toContainText('Confidential alias')
  await expect(visual.locator('a[href], img[src]')).toHaveCount(0)
  expect(await markdownSource(await openMarkdownSource(page))).toBe(canonical)
  await page.getByRole('button', { name: '可视化', exact: true }).click()
  await visual.press('Control+End')
  await page.getByRole('button', { name: '插入', exact: true }).click()
  await page.getByRole('button', { name: '插入站内资源', exact: true }).click()
  const picker = page.getByRole('dialog', { name: '插入站内资源' })
  await picker.getByRole('searchbox', { name: '搜索资源' }).fill(target)
  await picker.getByRole('button', { name: '搜索', exact: true }).click()
  await picker.getByRole('button', { name: 'Authorized person' }).click()
  await picker.getByRole('button', { name: '插入', exact: true }).click()
  await expect(visual.getByText('站内资源', { exact: true })).toHaveCount(3)
  const updated = await markdownSource(await openMarkdownSource(page))
  expect(updated.split(allowedToken)).toHaveLength(3)
  expect(updated).toContain(`One ${allowedToken} and ${deniedToken}.`)
  expect(requests).toEqual(['reader', 'backlinks', 'backlinks', 'author', 'qualify', 'qualify'])

  await page.getByRole('button', { name: '可视化', exact: true }).click()
  await page.getByRole('button', { name: '保存内容' }).click()
  const confirmation = page.getByRole('dialog', { name: '确认保存已发布作品' })
  await expect(confirmation).toBeVisible()
  expect(saved).toBe(canonical)
  await confirmation.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page.getByText('已同步云端', { exact: true })).toBeVisible()
  expect(saved).toBe(updated)
  await page.reload()
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  await expect(visual.getByText('站内资源', { exact: true })).toHaveCount(3)
  expect(await markdownSource(await openMarkdownSource(page))).toBe(updated)
})

test('Crepe edits and round-trips real Markdown without loading image or link targets', async ({ page }, testInfo) => {
  const external: string[] = []
  await page.route('https://example.invalid/**', (route) => { external.push(route.request().url()); return route.abort() })
  const source = ['Setext title', '============', '', 'Rich words', '', '![Remote](https://example.invalid/image.png)', '', '[Safe link](https://example.invalid/link)', '', '~~~js', 'const value = 1', '~~~'].join('\n')
  await fixture(page, { body: source }, async (route) => { throw new Error(`Unexpected protected media request ${route.request().url()}`) })
  await page.goto(readURL)
  await expect(page.getByRole('heading', { name: 'Setext title' })).toBeVisible()
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  const visual = page.locator('.ProseMirror[role="textbox"]')
  await expect(visual).toBeEditable()
  await expect(visual.getByText('Remote', { exact: true })).toBeVisible()
  await expect(visual.locator('img[src], img[srcset], img[onerror], a[href]')).toHaveCount(0)
  expect(external).toEqual([])
  const initialSource = await openMarkdownSource(page)
  await expect.poll(() => markdownSource(initialSource)).toBe(source)
  await page.getByRole('button', { name: '预览', exact: true }).click()
  await expect(page.locator('.editor .content-markdown').getByRole('link', { name: 'Safe link' })).toHaveAttribute('referrerpolicy', 'no-referrer')
  await expect(page.locator('.editor .content-markdown img')).toHaveCount(0)
  await page.getByRole('button', { name: '可视化', exact: true }).click()
  const words = visual.getByText('Rich words', { exact: true })
  await words.click()
  await page.keyboard.press('Home')
  await page.keyboard.press('Shift+End')
  const floating = page.getByRole('group', { name: '选中文字的格式' })
  await expect(floating).toBeVisible()
  await floating.getByRole('button', { name: '加粗' }).click()
  await expect(visual.locator('strong')).toHaveText('Rich words')
  await page.getByRole('button', { name: '撤销' }).click()
  await expect(visual.locator('strong')).toHaveCount(0)
  await page.getByRole('button', { name: '重做' }).click()
  await expect(visual.locator('strong')).toHaveText('Rich words')
  const raw = await openMarkdownSource(page)
  expect(await markdownSource(raw)).toBe(source.replace('Rich words', '**Rich words**'))
  await page.getByRole('button', { name: '可视化', exact: true }).click()
  await expect(visual.locator('strong')).toHaveText('Rich words')
  await page.getByRole('button', { name: '全屏', exact: true }).click()
  await expect(page.getByRole('button', { name: '退出全屏' })).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('button', { name: '全屏', exact: true })).toBeVisible()
  expect(external).toEqual([])
  await page.screenshot({ path: testInfo.outputPath('rich-editor-desktop.png'), fullPage: true })
})

test('visual input keeps Markdown destinations inert across toolbar, clipboard, and drop', async ({ page, context }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  const outbound: string[] = []
  await page.route('https://example.invalid/**', (route) => { outbound.push(route.request().url()); return route.abort() })
  await fixture(page, { body: 'Author text' }, (route) => { outbound.push(route.request().url()); return route.abort() })
  await page.goto(readURL)
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  const visual = page.locator('.ProseMirror[role="textbox"]')
  await visual.getByText('Author text').click()
  await visual.press('Control+a')
  await expect.poll(() => page.evaluate(() => window.getSelection()?.toString().trim())).toBe('Author text')
  await page.getByRole('button', { name: '插入', exact: true }).click()
  await page.getByRole('button', { name: '链接', exact: true }).click()
  const link = page.getByLabel('链接地址')
  await link.fill('javascript:alert(1)')
  await page.getByRole('button', { name: '应用链接' }).click()
  await expect(page.getByRole('alert').filter({ hasText: /安全的 HTTPS/ })).toBeVisible()
  await link.fill('https://example.invalid/toolbar')
  await page.getByRole('button', { name: '应用链接' }).click()
  await expect(visual.locator('.author-link-token')).toHaveText('Author text')

  await visual.press('Control+End')
  await page.keyboard.press('Enter')
  await visual.evaluate((element, destination) => {
    const data = new DataTransfer()
    data.setData('text/plain', `![Pasted](${destination})`)
    data.setData('text/html', '<img src="https://example.invalid/ignored-html"><a href="https://example.invalid/ignored-link">Do not parse HTML</a>')
    element.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }))
  }, file(1))
  await expect(visual.locator('.author-image-token')).toHaveText('Pasted')
  await visual.press('Control+End')
  await page.keyboard.press('Enter')
  await visual.evaluate((element) => {
    const data = new DataTransfer()
    data.setData('text/plain', '[Dropped](https://example.invalid/drop)')
    element.dispatchEvent(new DragEvent('drop', { dataTransfer: data, bubbles: true, cancelable: true, clientX: -1, clientY: -1 }))
  })
  await expect(visual.locator('.author-link-token').last()).toHaveText('Dropped')
  await expect(visual.locator('img[src], img[srcset], img[onerror], a[href]')).toHaveCount(0)

  // ProseMirror serializes a second HTML document for copy. That document
  // must be inert too, and its plain-text representation must keep the URLs.
  await visual.press('Control+a')
  await visual.press('Control+c')
  const clipboard = await page.evaluate(async () => {
    const [item] = await navigator.clipboard.read()
    return {
      markdown: await (await item!.getType('text/plain')).text(),
      html: await (await item!.getType('text/html')).text(),
    }
  })
  expect(clipboard.markdown).toContain(`![Pasted](${file(1)})`)
  expect(clipboard.markdown).toContain('[Author text](https://example.invalid/toolbar)')
  expect(clipboard.markdown).toContain('[Dropped](https://example.invalid/drop)')
  expect(clipboard.html).not.toMatch(/<img\b[^>]*\b(?:src|srcset|onerror)\s*=|\bhref=/i)

  await visual.press('Control+End')
  await page.keyboard.press('Enter')
  const directive = `:user[]{id="${principal}"}`
  await visual.evaluate((element, value) => {
    const data = new DataTransfer()
    data.setData('text/plain', value)
    element.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }))
  }, directive)
  const raw = await openMarkdownSource(page)
  const retained = await markdownSource(raw)
  expect(retained).toContain(directive)
  expect(retained).toContain(`![Pasted](${file(1)})`)
  expect(retained).toContain('[Dropped](https://example.invalid/drop)')
  expect(outbound).toEqual([])
})

test('unsupported Markdown remains byte-exact and safe preview renders bounded extensions', async ({ page }) => {
  const external: string[] = []
  await page.route('https://example.invalid/**', (route) => { external.push(route.request().url()); return route.abort() })
  const source = [
    '## العربية', '', `:user[]{id="${principal}"}`, '', 'Math $x^2$.[^note]', '', '[^note]: Footnote text', '',
    ':::note', 'A **callout**.', ':::', '', ':::details Expand details', 'Hidden passage.', ':::', '',
    '```mermaid', 'flowchart TD', 'A[Start] --> B[End]', '```', '',
    '```mermaid', 'flowchart TD', 'A --> B', 'click A "https://example.invalid/exfiltrate"', '```', '',
    '~~~txt', 'literal ``` and $not rendered$', '~~~', '',
  ].join('\n')
  await fixture(page, { body: source }, async route => route.abort())
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto(readURL)
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  const editor = await openMarkdownSource(page)
  await expect(page.getByRole('button', { name: '可视化' })).toBeDisabled()
  expect(await markdownSource(editor)).toBe(source)
  await page.getByRole('button', { name: '预览', exact: true }).click()
  const preview = page.locator('.editor .content-markdown')
  await expect(preview.locator('math')).toHaveCount(1)
  await preview.getByRole('link', { name: '脚注 note' }).click()
  await expect(preview.locator('.markdown-footnote')).toBeFocused()
  await expect(preview.locator('.markdown-footnote')).toContainText('Footnote text')
  await expect(preview.locator('strong').filter({ hasText: 'callout' })).toBeVisible()
  await expect(preview.getByText('Hidden passage.')).not.toBeVisible()
  await preview.getByText('Expand details').click()
  await expect(preview.getByText('Hidden passage.')).toBeVisible()
  await expect(preview.getByRole('img', { name: '流程图' })).toHaveCount(1)
  await expect(preview.getByText(/此图不符合安全 Mermaid 语法/)).toBeVisible()
  await expect(preview.locator('foreignObject, iframe, a[href^="https://example.invalid"]')).toHaveCount(0)
  expect(external).toEqual([])
  expect(await markdownSource(await openMarkdownSource(page))).toBe(source)
})

test('shared Markdown parity renders sequence diagrams, exact highlighted code, rich footnotes and block math under CSP', async ({ page, context }, testInfo) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  // CodeMirror only mounts visible lines. Copy the whole selected document as an author would.
  const copiedSource = async () => {
    const sourceEditor = await openMarkdownSource(page)
    await sourceEditor.press('Control+a')
    await sourceEditor.press('Control+c')
    return page.evaluate(async () => (await navigator.clipboard.readText()).replace(/\r\n/g, '\n'))
  }
  const javascript = 'const label = "<button>Only code</button>";\n  // keep this indentation\n'
  const json = '{\n  "count": 2\n}\n'
  const passive = 'echo <img src="https://example.invalid/code.png">\n'
  const source = [
    '## Rendered notes', '', 'See the details[^notes].', '',
    '[^notes]: A **strong** note with `inline code`.',
    '    The first continuation.',
    '',
    '    A second *paragraph* and [reference][help].', '',
    '[help]: https://example.invalid/help', '',
    '$$', '\\frac{1}{2} + x^2', '$$', '',
    '```mermaid', 'sequenceDiagram', 'participant A as Author', 'A->>B: Request', 'B-->>A: Response', '```', '',
    '```mermaid', 'sequenceDiagram', 'A->>B: <img src="https://example.invalid/diagram.png">', '```', '',
    '```js', javascript.trimEnd(), '```', '', '```json', json.trimEnd(), '```', '', '```shell', passive.trimEnd(), '```', '',
  ].join('\n')
  const external: string[] = []
  await page.route('https://example.invalid/**', (route) => { external.push(route.request().url()); return route.abort() })
  await page.route(url => url.pathname === '/works', async (route) => {
    const response = await route.fetch()
    const html = await response.text()
    const hashes = [...html.matchAll(/<script(?: type="importmap")?>([^<]+)<\/script>/g)]
      .filter(([, script]) => script!.startsWith('{"imports"') || script!.startsWith('window.__NUXT__='))
      .map(([, script]) => `'sha256-${createHash('sha256').update(script!).digest('base64')}'`)
    await route.fulfill({ response, headers: { ...response.headers(), 'content-security-policy': `script-src 'self' ${hashes.join(' ')}; object-src 'none'; base-uri 'self'` } })
  })
  await fixture(page, { body: source }, async (route) => { throw new Error(`Unexpected media request ${route.request().url()}`) })
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.goto(readURL)
  const article = page.locator('.markdown-article').first()
  const sequence = article.getByRole('img', { name: '时序图' })
  await expect(sequence).toBeVisible()
  await expect(sequence.locator('desc')).toHaveText('Author → B：Request；B → Author：Response')
  await expect(article.getByText(/此图不符合安全 Mermaid 语法/)).toHaveCount(1)
  await expect(article.locator('div.markdown-math math[display="block"]')).toBeVisible()
  const js = article.locator('pre code').filter({ hasText: 'Only code' })
  const data = article.locator('pre code').filter({ hasText: '"count"' })
  await expect(js.locator('.syntax-keyword')).toHaveText('const')
  await expect(data.locator('.syntax-literal')).toHaveText('2')
  expect(await js.textContent()).toBe(javascript)
  expect(await data.textContent()).toBe(json)
  const plain = article.locator('pre code').filter({ hasText: 'echo' })
  expect(await plain.textContent()).toBe(passive)
  await expect(plain.locator('span')).toHaveCount(0)
  await expect(article.locator('img, foreignObject, iframe, svg a, code button')).toHaveCount(0)
  const notes = article.locator('.markdown-footnote')
  const offlineRequests: string[] = []
  const recordRequest = (request: { url: () => string }) => { offlineRequests.push(request.url()) }
  page.on('request', recordRequest)
  await page.context().setOffline(true)
  try {
    await article.getByRole('link', { name: '脚注 notes' }).press('Enter')
    await expect(notes).toBeFocused()
    expect(offlineRequests).toEqual([])
  } finally {
    page.off('request', recordRequest)
    await page.context().setOffline(false)
  }
  await expect(notes.locator('p')).toHaveCount(2)
  await expect(notes.locator('strong').last()).toHaveText('strong')
  await expect(notes.getByRole('link', { name: 'reference' })).toHaveAttribute('referrerpolicy', 'no-referrer')
  await page.screenshot({ path: testInfo.outputPath('markdown-parity-desktop.png'), fullPage: true })
  await page.emulateMedia({ colorScheme: 'dark' })
  await page.setViewportSize({ width: 375, height: 812 })
  const scroll = article.getByRole('figure', { name: 'Mermaid 时序图' })
  await scroll.focus()
  await expect(scroll).toBeFocused()
  await scroll.press('ArrowRight')
  await expect.poll(() => scroll.evaluate(el => el.scrollLeft)).toBeGreaterThan(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  expect(await js.locator('.syntax-keyword').evaluate(el => getComputedStyle(el).color)).not.toBe(await js.evaluate(el => getComputedStyle(el).color))
  await page.screenshot({ path: testInfo.outputPath('markdown-parity-mobile-dark.png'), fullPage: true })
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  expect(await copiedSource()).toBe(source)
  await page.getByRole('button', { name: '预览', exact: true }).click()
  const editor = page.locator('.editor .content-markdown')
  await expect(editor.getByRole('img', { name: '时序图' })).toBeVisible()
  await expect(editor.locator('div.markdown-math math[display="block"]')).toBeVisible()
  await expect(editor.locator('pre code .syntax-keyword')).toHaveText('const')
  expect(await copiedSource()).toBe(source)
  expect(external).toEqual([])
})

test('mobile visual editing supports dark mode, slash insertion, RTL and IME', async ({ page, context }, testInfo) => {
  await fixture(page, { body: 'العربية' }, async route => route.abort())
  await page.emulateMedia({ colorScheme: 'dark' })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto(readURL)
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  const visual = page.locator('.ProseMirror[role="textbox"]')
  await expect(visual).toHaveAttribute('dir', 'auto')
  await expect(page.locator('.editor-surface .milkdown')).toHaveCSS('background-color', 'rgb(38, 34, 54)')
  await visual.press('Control+End')
  await page.keyboard.press('Enter')
  const device = await context.newCDPSession(page)
  await device.send('Input.imeSetComposition', { text: 'shang', selectionStart: 5, selectionEnd: 5 })
  await device.send('Input.insertText', { text: '上海' })
  await expect(visual).toContainText('上海')
  await page.keyboard.press('Enter')
  await page.keyboard.press('/')
  await expect(page.getByRole('button', { name: '无序列表' })).toBeVisible()
  await page.getByRole('button', { name: '无序列表' }).press('Enter')
  await expect(visual.locator('ul')).toHaveCount(1)
  await page.keyboard.insertText('条目')
  const editor = await openMarkdownSource(page)
  expect(await markdownSource(editor)).toMatch(/العربية[\s\S]*上海[\s\S]*条目/)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  await page.screenshot({ path: testInfo.outputPath('rich-editor-mobile.png'), fullPage: true })
})
