import { expect, test } from '@playwright/test'
import type { Page, Route } from '@playwright/test'

const principal = '00000000-0000-0000-0000-000000000001'
const other = '00000000-0000-0000-0000-000000000002'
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

async function fixture(page: Page, runtime: { body: string, revision?: string, principal?: string, denied?: boolean, expired?: boolean }, image: (route: Route) => Promise<void>) {
  await page.route('**/api/**', async (route) => {
    const url = new URL(route.request().url())
    const account = runtime.principal ?? principal
    const data = (value: unknown) => route.fulfill({ json: { data: value } })
    const entry = { relationship: 'MEMBER', principalId: account, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } }
    if (url.pathname === '/api/auth/session') {
      if (runtime.expired) return route.fulfill({ status: 401, json: { error: { code: 'SESSION_EXPIRED' } } })
      return route.fulfill({ json: { authenticated: true, user: { sub: other, username: 'Fixture account' } } })
    }
    if (url.pathname === '/api/auth/csrf') return route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } })
    if (url.pathname === '/api/auth/logout') {
      runtime.expired = true
      return route.fulfill({ status: 303, headers: { location: '/signed-out' } })
    }
    if (url.pathname === '/api/v1/entry-state') return data(entry)
    if (url.pathname === '/api/v1/overview/home') return data({ entry, sections: {} })
    if (url.pathname === '/api/v1/me/notifications/unread-count') return data('0')
    if (url.pathname.endsWith('/content')) return image(route)
    if (url.pathname === workAPI) {
      if (runtime.denied) return route.fulfill({ status: 404, json: { error: { code: 'RESOURCE_NOT_FOUND' } } })
      const version = runtime.revision ?? '7'
      return route.fulfill({ headers: { ETag: `"v${version}"` }, json: { data: { workId: work, owner: { type: 'PERSONAL', id: principal }, state: 'PUBLISHED', everPublished: true, visibility: 'MEMBER_VISIBLE', visitorAdmission: false, title: 'Reader fixture', summary: null, body: runtime.body, coverFileId: null, version, createdAt: '2026-12-12T12:00:00Z', updatedAt: '2026-12-12T12:00:00Z' } } })
    }
    if (url.pathname === `${workAPI}/authority`) return data(authority)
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
  const editor = page.getByRole('textbox', { name: '正文', exact: true })
  await editor.evaluate((element: HTMLTextAreaElement) => {
    const match = /!\[First\].*\n\n!\[Second\].*/.exec(element.value)!
    element.setSelectionRange(match.index, match.index + match[0].length)
  })
  await page.getByRole('button', { name: '图片排版' }).click()
  await page.getByRole('button', { name: '上移第 2 张' }).click()
  await page.getByRole('textbox', { name: '图注（选填）' }).fill('An independent caption')
  await page.getByRole('button', { name: '应用图片排版' }).click()
  expect(await editor.inputValue()).toContain(`:::laslog-gallery 2\n\n![Second](${file(2)})\n\n![First](${file(1)})`)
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
  expect(await page.evaluate(k => localStorage.getItem(k), key)).toBeNull()
  expect(await page.evaluate(k => localStorage.getItem(k), otherKey)).toMatch(/"chapter":"[a-f0-9]{64}"/)
})
