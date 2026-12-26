import { expect, test } from '@playwright/test'
import { browserLoginFixture, newSubject, returnToTab } from '../fixtures/browser-login'

const ids = Array.from({ length: 60 }, (_, i) => `019a0000-0000-7000-8000-${String(i + 1).padStart(12, '0')}`)
const at = '2026-12-20T10:00:00Z'
const list = ids.map((workId, i) => ({
  workId, ownerType: 'PERSONAL', projectName: null, title: `轨道作品 ${i + 1}`,
  summary: '中文简介', state: 'PUBLISHED', firstPublishedAt: at, updatedAt: at, coverFileId: null,
  authors: [{ handle: 'builder-one', displayName: '建造者' }], authorCount: 1, tags: [{ key: 'mc', label: 'ＭＣ' }],
}))

for (const viewport of [{ width: 1240, height: 800 }, { width: 375, height: 760 }]) {
  const mobile = viewport.width < 500
  const chromium = test.extend({ viewport, isMobile: mobile, hasTouch: mobile })
  chromium(`work catalogue scrolls, filters and restores an authorized anchor at ${viewport.width}px`, async ({ page }) => {
    const login = await browserLoginFixture(page)
    const requests: URLSearchParams[] = []
    await page.route('**/api/v1/works/catalogue?*', (route) => {
      const query = new URL(route.request().url()).searchParams
      requests.push(query)
      const anchor = query.get('anchor')
      const pageNumber = Number(query.get('cursor')?.split('-')[1] ?? 0)
      const offset = anchor ? ids.indexOf(anchor) : pageNumber * 20
      const items = login.subject === newSubject ? [] : list.slice(offset, offset + 20)
      return route.fulfill({ json: { data: { items, nextCursor: items.length === 20 && offset + 20 < list.length ? `batch-${pageNumber + 1}` : null } } })
    })
    await page.route('**/api/v1/works/catalogue/tags?*', route => route.fulfill({ json: { data: { items: [{ key: 'rail', label: 'Rail', uses: 31 }] } } }))
    await page.route(url => ids.some(id => url.pathname === `/api/v1/works/${id}`), (route) => {
      const workId = new URL(route.request().url()).pathname.split('/').at(-1)
      return route.fulfill({ headers: { ETag: '"v0"' }, json: { data: {
        workId, title: '作品详情正文', owner: { type: 'PERSONAL', id: login.subject }, summary: null,
        body: '正文', state: 'PUBLISHED', everPublished: true, visibility: 'MEMBER_VISIBLE',
        visitorAdmission: false, coverFileId: null, version: '0', createdAt: at, updatedAt: at,
      } } })
    })
    await page.goto('/works')
    await expect(page.getByRole('link', { name: '轨道作品 1', exact: true })).toBeVisible()
    await expect(page.getByRole('list', { name: '作品结果' }).locator('img')).toHaveCount(0)
    const search = page.getByRole('searchbox')
    await search.fill('轨道')
    await search.press('Enter')
    await expect.poll(() => requests.filter(query => query.get('q') === '轨道' && !query.has('cursor')).length).toBe(1)
    await page.getByText('作者、项目与标签').click()
    await page.getByLabel('查找标签').fill('rail')
    await page.getByRole('button', { name: 'Rail', exact: true }).click()
    await expect.poll(() => requests.at(-1)?.get('tags')).toBe('["rail"]')
    await page.getByText('作者、项目与标签').click()
    await page.getByRole('button', { name: '列表', exact: true }).click()
    await expect(page.getByRole('link', { name: '轨道作品 1', exact: true })).toBeVisible()
    await page.getByRole('button', { name: '读取更多' }).scrollIntoViewIfNeeded()
    await expect.poll(() => requests.some(query => query.get('cursor') === 'batch-1')).toBe(true)
    expect(await page.getByRole('listitem').count()).toBeLessThan(40)
    const catalogue = page.getByRole('list', { name: '作品结果' })
    const workLinks = catalogue.getByRole('link', { name: /^轨道作品/ })
    const selection: { work?: { name: string; href: string } } = {}
    await expect.poll(async () => {
      selection.work = await workLinks.evaluateAll((links) => {
        const visible = links.find((link) => {
          const { top, bottom, height } = link.getBoundingClientRect()
          return height > 0 && bottom > 0 && top < window.innerHeight
        })
        if (visible) return { name: visible.textContent?.trim() ?? '', href: visible.getAttribute('href') ?? '' }
      })
      return selection.work?.href ?? ''
    }).toMatch(/^\/works\/[0-9a-f-]+$/)
    const { name, href } = selection.work!
    const opened = catalogue.getByRole('link', { name, exact: true })
    const expectedUrl = new URL(href, page.url())
    const workId = expectedUrl.pathname.split('/').at(-1)
    await expect(opened).toHaveAttribute('href', href)
    await opened.click()
    await expect(page).toHaveURL(expectedUrl.toString())
    await expect(page.getByRole('heading', { name: '作品详情正文' })).toBeVisible()
    await page.getByRole('link', { name: '返回作品列表' }).click()
    await expect(search).toHaveValue('轨道')
    await expect.poll(() => requests.some(query => query.get('anchor') === workId && query.get('tags') === '["rail"]')).toBe(true)
    await expect(opened).toBeFocused()
    await expect(page).toHaveURL(/\/works$/)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(viewport.width)
    login.subject = newSubject
    await returnToTab(page)
    await expect(search).toHaveValue('')
    await expect(page.getByText('此范围暂无可查看的作品。')).toBeVisible()
    await expect(page.getByRole('list', { name: '作品结果' })).toHaveCount(0)
  })
}
