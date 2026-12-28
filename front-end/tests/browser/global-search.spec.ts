import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, holdReply, newLoginRef } from '../fixtures/browser-login'

const sections = ['PEOPLE', 'SERVERS', 'PROJECTS', 'TASKS', 'WORKS', 'ANNOUNCEMENTS']
const id = '019a0000-0000-7000-8000-000000000120'
const person = { id, title: '车站设计师', handle: 'station-designer', defaultGameName: 'Builder_1', hasAvatar: false }
const peoplePreview = [
  person,
  { id: '019a0000-0000-7000-8000-000000000121', title: '车站调度员', handle: 'station-operator', defaultGameName: 'RailSignal', hasAvatar: false },
  { id: '019a0000-0000-7000-8000-000000000122', title: '车站营造员', handle: 'station-builder', defaultGameName: 'StoneLine', hasAvatar: false },
]
const ordinaryDirectory = {
  data: {
    items: peoplePreview.map(hit => ({
      principalId: hit.id, handle: hit.handle, displayName: hit.title, relationship: 'MEMBER',
      administrator: false, hasAvatar: false,
    })),
    total: peoplePreview.length,
  },
}
const empty = { status: 'EMPTY', items: [], hasMore: false }
const unavailable = { ...empty, status: 'UNAVAILABLE' }
function matches(items: object[], hasMore = false) { return { status: 'DATA', items, hasMore } }
function requested(raw: string | null) { return raw?.split(',') ?? sections }
function reply(raw: string | null, overrides: Record<string, object> = {}) {
  return { data: { sections: Object.fromEntries(requested(raw).map(key => [key, overrides[key] ?? empty])) } }
}
async function setup(page: Page) {
  const login = await browserLoginFixture(page)
  await page.route('**/api/v1/overview/home?**', route => route.fulfill({ status: 503 }))
  await page.route('**/api/v1/me/foreground-visit', route => route.fulfill({ status: 204 }))
  await page.route('**/api/v1/people?**', route => route.fulfill({ json: ordinaryDirectory }))
  return login
}

const inputName = '搜索成员、服务器、项目、任务、作品和公告'

test('opens lazily via keyboard, suppresses composition and automatic single-character queries, and retries only one group', async ({ page }, testInfo) => {
  await setup(page)
  await page.clock.install({ time: new Date('2026-11-14T12:00:00Z') })
  await page.clock.pauseAt(new Date('2026-11-14T12:00:01Z'))
  const captured: { query: string, sections: string | null }[] = []
  await page.route('**/api/v1/overview/search**', (route) => {
    const request = route.request()
    const filter = new URL(request.url()).searchParams.get('sections')
    expect(request.method()).toBe('POST')
    expect(request.headers()['x-csrf-token']).toBe('fixture-proof-123456789012345678901234567890')
    expect(request.headers().referer).toBeUndefined()
    const { q } = request.postDataJSON() as { q: string }
    expect(request.url()).not.toContain(encodeURIComponent(q))
    captured.push({ query: q, sections: filter })
    return route.fulfill({ json: reply(filter, { PEOPLE: matches([person]), WORKS: filter === null && q === '车' ? unavailable : empty }) })
  })
  await page.goto('/people')
  await expect(page.getByRole('link', { name: /车站设计师/ })).toBeVisible()
  const trigger = page.getByRole('button', { name: '全站搜索' })
  await trigger.focus()
  expect(captured).toEqual([])
  await page.keyboard.press('Control+k')
  const dialog = page.getByRole('dialog', { name: '全站搜索' })
  const input = dialog.getByRole('searchbox', { name: inputName })
  await expect(input).toBeFocused()
  await expect(dialog.getByText('请输入名称、标题或摘要关键词。')).toBeVisible()
  await input.dispatchEvent('compositionstart')
  await input.fill('车站')
  await page.clock.runFor(350)
  expect(captured).toEqual([])
  await input.dispatchEvent('compositionend')
  await input.fill('车')
  await page.clock.runFor(350)
  expect(captured).toEqual([])
  await input.press('Enter')
  await expect(dialog.getByRole('link', { name: /车站设计师/ })).toBeVisible()
  expect(captured).toEqual([{ query: '车', sections: null }])
  await expect(dialog.locator('mark').first()).toHaveText('车')
  await dialog.getByRole('button', { name: '重试作品' }).click()
  await expect(dialog.getByText('暂时无法搜索作品。')).toHaveCount(0)
  expect(captured[1]).toEqual({ query: '车', sections: 'WORKS' })
  await input.fill('车站')
  await page.clock.runFor(299)
  expect(captured).toHaveLength(2)
  await page.clock.runFor(1)
  await expect(dialog.getByRole('link', { name: /车站设计师/ })).toBeVisible()
  expect(captured[2]).toEqual({ query: '车站', sections: null })
  await page.screenshot({ path: testInfo.outputPath('global-search-desktop.png') })
  await page.keyboard.press('Escape')
  await expect(trigger).toBeFocused()
  await trigger.click()
  await expect(dialog.getByRole('button', { name: '车', exact: true })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '车站', exact: true })).toHaveCount(0)
})

test('cancels stale responses and cannot recall terms after a same-account login change', async ({ page }) => {
  const login = await setup(page)
  const stale = holdReply()
  const started = holdReply()
  await page.route('**/api/v1/overview/search**', async (route) => {
    const { q } = route.request().postDataJSON() as { q: string }
    if (q === '旧') {
      started.release()
      await stale.wait
      return route.fulfill({ json: reply(null, { PEOPLE: matches([{ ...person, title: '旧响应' }]) }) }).catch(() => {})
    }
    return route.fulfill({ json: reply(null, { PEOPLE: matches([person]) }) })
  })
  await page.goto('/people')
  const trigger = page.getByRole('button', { name: '全站搜索' })
  await trigger.click()
  const dialog = page.getByRole('dialog')
  const input = dialog.getByRole('searchbox')
  await expect(dialog.getByText('请输入名称、标题或摘要关键词。')).toBeVisible()
  await input.fill('旧')
  await input.press('Enter')
  try {
    await started.wait
    await input.fill('新')
    await input.press('Enter')
    await expect(dialog.getByRole('link', { name: /车站设计师/ })).toBeVisible()
    stale.release()
    await expect(dialog.getByText('旧响应')).toHaveCount(0)
    await page.keyboard.press('Escape')
    login.reference = newLoginRef
    await trigger.click()
    await expect(dialog.getByText('请输入名称、标题或摘要关键词。')).toBeVisible()
    await expect(dialog.getByText('最近搜索')).toHaveCount(0)
  } finally { stale.release() }
})

test('hands off once to the mobile owner list without putting the term in browser URLs', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 375, height: 780 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await setup(page)
  await page.route('**/api/v1/overview/search**', route => route.fulfill({ json: reply(null, { PEOPLE: matches(peoplePreview, true) }) }))
  await page.route('**/api/v1/people?**', (route) => {
    const url = new URL(route.request().url())
    if (url.searchParams.get('sort') !== 'RELEVANCE') return route.fulfill({ json: ordinaryDirectory })
    expect(url.searchParams.get('q')).toBe('车站')
    expect(url.searchParams.get('relationship')).toBe('MEMBER')
    return route.fulfill({ json: { data: { total: 1, items: [
      { principalId: id, displayName: person.title, handle: person.handle, defaultGameName: person.defaultGameName, hasAvatar: false },
    ] } } })
  })
  await page.goto('/projects')
  await page.getByRole('button', { name: '全站搜索' }).click()
  const dialog = page.getByRole('dialog', { name: '全站搜索' })
  await expect(dialog.getByText('请输入名称、标题或摘要关键词。')).toBeVisible()
  await expect(dialog).toHaveCSS('width', '375px')
  const categories = dialog.getByRole('navigation', { name: '完整分类结果' }).getByRole('button')
  await expect(categories).toHaveCount(6)
  const categoryRects = await categories.evaluateAll(buttons => buttons.map((button) => {
    const box = button.getBoundingClientRect()
    return { top: box.top, height: box.height }
  }))
  expect(categoryRects.every(box => box.height >= 44)).toBe(true)
  expect(categoryRects.slice(0, 3).map(box => box.top)).toEqual(Array(3).fill(categoryRects[0]!.top))
  expect(categoryRects.slice(3).map(box => box.top)).toEqual(Array(3).fill(categoryRects[3]!.top))
  expect(categoryRects[3]!.top).toBeGreaterThan(categoryRects[0]!.top)
  await dialog.getByRole('searchbox').fill('车站')
  await dialog.getByRole('button', { name: '搜索', exact: true }).click()
  const more = dialog.getByRole('button', { name: '查看更多成员' })
  await expect(more).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('global-search-mobile.png') })
  await more.click()
  await expect(page).toHaveURL(/\/people$/)
  await expect(page.getByRole('heading', { name: '成员搜索结果' })).toBeVisible()
  await expect(page.getByRole('searchbox', { name: '搜索成员' })).toHaveValue('车站')
  await expect(page.getByRole('link', { name: /车站设计师/ })).toHaveAttribute('href', `/profiles/${id}`)
  await page.screenshot({ path: testInfo.outputPath('global-search-owner-mobile.png') })
  await page.reload()
  await expect(page.getByRole('heading', { name: '社区人员' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '成员搜索结果' })).toHaveCount(0)
})
