import { expect, test } from '@playwright/test'
import { loginRef } from '../fixtures/browser-login'
import { applicationId } from '../fixtures/whitelist-applications'
import { banId, appealId, appealFixture, banFixture } from '../fixtures/bans'
import { principalId, serverId } from '../fixtures/servers'
import { reviewedFixture, reviewPreviewFixture } from '../fixtures/whitelist-review'
import { queueEntrance, queuePage, queueRecord } from '../fixtures/server-queues'

test.use({ timezoneId: 'Asia/Shanghai' })

const next = '3e254809-8807-48df-b3be-8b849d233bc8'
const last = '4e254809-8807-48df-b3be-8b849d233bc9'
const submittedAt = '2026-10-14T00:02:00.123456Z'
const player = (id: string) => queueRecord(id, 'SUBMITTED', {
  kind: 'INITIAL', at: id === applicationId ? submittedAt : id === next ? '2026-10-14T00:01:00Z' : '2026-10-14T00:00:00Z',
  person: { ...queueRecord(id, 'SUBMITTED').person, displayName: `成员 ${id.slice(0, 2)}` },
})

test('scoped worklists keep exact targets and skip without a write; conflicts stop continuous processing', async ({ page }, info) => {
  await queueEntrance(page)
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({ headers: { 'X-Inbox-Login': loginRef }, json: { data: '2' } }))
  let filtered = false
  let continuation = 0
  let mutations = 0
  const previews: string[] = []
  await page.route(/\/api\/v1\/manage\/servers\/applications(?:\?|$)/, route => {
    const url = new URL(route.request().url())
    filtered ||= url.searchParams.get('serverId') === serverId
    if (url.searchParams.has('cursor')) {
      continuation++
      return route.fulfill({ json: queuePage([player(last)]) })
    }
    return route.fulfill({ json: queuePage([player(applicationId), player(next)], 'SecondPage') })
  })
  await page.route(/\/applications\/[0-9a-f-]+\/review-preview$/, route => {
    const id = new URL(route.request().url()).pathname.split('/').at(-2)!
    previews.push(id)
    const result = reviewPreviewFixture()
    return route.fulfill({ headers: { ETag: '"v0"' }, json: { ...result, application: { ...result.application, applicationId: id } } })
  })
  await page.route(`**/applications/${next}/review`, route => {
    mutations++
    expect(route.request().headers()['if-match']).toBe('"v0"')
    expect(route.request().postDataJSON()).toEqual({ decision: 'REJECT', note: 'individual reason', expiresAt: null, confirmed: true })
    return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } })
  })
  await page.goto('/manage/servers')
  const pending = page.getByRole('link', { name: '待审核 3' })
  await expect(pending).toBeVisible()
  await page.screenshot({ path: info.outputPath('server-queues-desktop.png'), fullPage: true })
  await pending.click()
  await expect(page.getByRole('heading', { name: '申请队列' })).toBeVisible()
  await expect(page.getByRole('button', { name: '下一页' })).toBeEnabled()
  await page.getByRole('button', { name: '下一页' }).click()
  await expect(page.getByText('第 2 页')).toBeVisible()
  await page.getByRole('button', { name: '上一页' }).click()
  await expect(page.getByText('第 1 页')).toBeVisible()
  expect(filtered).toBe(true)
  expect(continuation).toBe(1)
  await page.getByRole('button', { name: '查看详情' }).first().click()
  const dialog = page.getByRole('dialog')
  const continuous = dialog.getByRole('checkbox', { name: /逐条处理/ })
  await expect(continuous).toBeEnabled()
  await expect(continuous).not.toBeChecked()
  await expect(dialog.getByText('当前记录：', { exact: false })).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(continuous).toBeFocused()
  await page.keyboard.press('Space')
  await dialog.getByRole('button', { name: '跳过当前记录' }).click()
  await expect(dialog.getByText('当前记录：', { exact: false })).toBeFocused()
  await expect(dialog.getByText(`申请 ${next}`, { exact: false })).toBeVisible()
  expect(previews).toEqual([applicationId, next])
  expect(mutations).toBe(0)
  await dialog.getByLabel('审核决定', { exact: true }).selectOption('REJECT')
  await dialog.getByLabel('审核意见／理由（最多512字符）').fill('individual reason')
  const confirmation = dialog.getByRole('checkbox', { name: /确认按当前预览/ })
  await expect(confirmation).not.toBeChecked()
  await confirmation.check()
  await dialog.getByRole('button', { name: '明确提交审核决定' }).click()
  await expect(dialog.getByText('连续处理已停止', { exact: false }).first()).toBeVisible()
  await expect(continuous).not.toBeChecked()
  expect(previews).toEqual([applicationId, next])
  expect(mutations).toBe(1)
  await page.setViewportSize({ width: 390, height: 844 })
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  await expect(page.getByRole('link', { name: '消息中心' })).toHaveAccessibleDescription('2 条未读消息')
  await expect(page.getByRole('button', { name: /重试读取未读数/ })).toHaveCount(0)
  const clock = page.locator(`time[datetime="${submittedAt}"]`).getByText('GMT+8 08:02:00.123456', { exact: true })
  await expect(clock).toBeVisible()
  const clockLines = await clock.evaluate((element) => {
    const range = document.createRange()
    range.selectNodeContents(element)
    return new Set(Array.from(range.getClientRects(), rect => Math.round(rect.top))).size
  })
  expect(clockLines).toBe(1)
  await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: info.outputPath('server-queues-mobile.png'), fullPage: true })
})

test('explicit success can advance once with fresh fields; opt-in never launches the next command', async ({ page }) => {
  await queueEntrance(page)
  let writes = 0
  await page.route(/\/api\/v1\/manage\/servers\/applications(?:\?|$)/, route => route.fulfill({ json: queuePage(writes ? [player(next)] : [player(applicationId), player(next)]) }))
  await page.route(/\/applications\/[0-9a-f-]+\/review-preview$/, route => {
    const id = new URL(route.request().url()).pathname.split('/').at(-2)!
    const result = reviewPreviewFixture()
    return route.fulfill({ headers: { ETag: '"v0"' }, json: { ...result, application: { ...result.application, applicationId: id } } })
  })
  await page.route(`**/applications/${applicationId}/review`, route => {
    writes++
    return route.fulfill({ json: { data: { application: reviewedFixture(), alreadyProcessed: false } } })
  })
  await page.goto('/manage/whitelist')
  await page.getByRole('button', { name: '查看详情' }).first().click()
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('checkbox', { name: /逐条处理/ }).check()
  await dialog.getByLabel('审核意见／理由（最多512字符）').fill('do not carry')
  await dialog.getByRole('checkbox', { name: /确认按当前预览/ }).check()
  await dialog.getByRole('button', { name: '明确提交审核决定' }).click()
  await expect(dialog.getByText(`申请 ${next}`, { exact: false })).toBeVisible()
  await expect(dialog.getByLabel('审核意见／理由（最多512字符）')).toHaveValue('')
  await expect(dialog.getByRole('button', { name: '明确提交审核决定' })).toBeDisabled()
  expect(writes).toBe(1)
})

test('deep links intersect the exact holder with server scope without putting search or cursors into the page URL', async ({ page }) => {
  await queueEntrance(page)
  const reads: URLSearchParams[] = []
  await page.route(/\/api\/v1\/manage\/servers\/applications(?:\?|$)/, route => {
    reads.push(new URL(route.request().url()).searchParams)
    return route.fulfill({ json: queuePage([player(applicationId)], 'PrivateContinuation') })
  })
  await page.goto(`/manage/whitelist?serverId=${serverId}&principalId=${principalId}`)
  await expect(page.getByRole('button', { name: '查看详情' })).toBeVisible()
  expect(reads).toHaveLength(1)
  expect(Object.fromEntries(reads[0]!)).toEqual({ serverId, principalId })
  await page.getByRole('searchbox').fill('community keyword')
  await page.getByRole('button', { name: '筛选记录' }).click()
  await expect(page.getByRole('button', { name: '下一页' })).toBeEnabled()
  await page.getByRole('button', { name: '下一页' }).click()
  await expect(page.getByText('第 2 页')).toBeVisible()
  expect(reads.at(-1)?.get('q')).toBe('community keyword')
  expect(reads.at(-1)?.get('cursor')).toBe('PrivateContinuation')
  expect(new URL(page.url()).search).toBe(`?serverId=${serverId}&principalId=${principalId}`)
})

test('moderation switches explicit data types and an appeal reads its exact ban only on open', async ({ page }) => {
  await queueEntrance(page)
  let reads = 0
  await page.route(/\/api\/v1\/manage\/servers\/bans(?:\?|$)/, route => route.fulfill({ json: queuePage([queueRecord(banId, 'ACTIVE')]) }))
  await page.route(/\/api\/v1\/manage\/servers\/appeals(?:\?|$)/, route => route.fulfill({ json: queuePage([queueRecord(appealId, 'SUBMITTED', { relatedId: banId })]) }))
  await page.route(`**/servers/${serverId}/bans/${banId}`, route => { reads++; return route.fulfill({ headers: { ETag: '"v0"' }, json: banFixture() }) })
  await page.route(`**/servers/${serverId}/appeals/${appealId}`, route => { reads++; return route.fulfill({ headers: { ETag: '"v0"' }, json: appealFixture() }) })
  await page.goto(`/manage/server-moderation?serverId=${serverId}`)
  await expect(page.getByRole('heading', { name: '封禁记录' })).toBeVisible()
  const nav = page.getByRole('navigation', { name: '服务器治理记录类型' })
  await nav.getByRole('link', { name: '申诉' }).click()
  await expect(page.getByRole('heading', { name: '申诉队列' })).toBeVisible()
  await expect(page.getByRole('button', { name: '查看详情' })).toBeVisible()
  expect(reads).toBe(0)
  await page.getByRole('button', { name: '查看详情' }).click()
  const details = page.getByRole('dialog')
  await expect(details.getByText(`申诉 ${appealId}`, { exact: false })).toBeVisible()
  await expect(details.getByText(banFixture().reason, { exact: false })).toBeVisible()
  expect(reads).toBe(2)
})
