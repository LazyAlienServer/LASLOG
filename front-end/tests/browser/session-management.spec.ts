import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, captureCommand, holdReply, lostLoginCases, otherLoginRef, pauseTabRecheck, restoreFixtureLogin } from '../fixtures/browser-login'
import type { CapturedCommand } from '../fixtures/browser-login'

const readLabel = '读取本人浏览器登录'
const retryLabel = '明确重试原其他登录结束'
const originalLabel = /保留的原其他登录命令/

async function interruptedEnd(page: Page, outcome: 'committed' | 'not-committed') {
  const login = await browserLoginFixture(page)
  const sends: CapturedCommand[] = []
  await page.route('**/api/v1/me/browser-sessions/*/end', (route) => {
    sends.push(captureCommand(route))
    // A lost response does not tell the browser whether the command reached the server.
    login.otherAvailable = outcome === 'not-committed'
    if (sends.length === 1) return route.abort('connectionreset')
    return route.fulfill({ json: { data: { sessionRef: otherLoginRef, current: false, revision: '8', endedAt: '2026-11-14T12:00:00Z', repeated: true, localState: 'ENDED', remoteTokenCleanup: 'NOT_ASSERTED' } } })
  })
  await page.goto('/me/security')
  await page.getByRole('button', { name: readLabel }).click()
  await page.getByRole('button', { name: `选择结束其他登录 ${otherLoginRef}` }).click()
  await page.getByRole('checkbox', { name: /确认仅结束这条已检查的LASLOG本地登录/ }).check()
  await page.getByRole('button', { name: '明确结束所选本地登录' }).click()
  await expect(page.getByRole('alert')).toContainText('其他登录的结束结果未确认')
  return { login, sends }
}

test('the same login can reread and explicitly retry the exact interrupted end command', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 375, height: 812 })
  const { login, sends } = await interruptedEnd(page, 'committed')
  const retry = page.getByRole('button', { name: retryLabel })
  const read = page.getByRole('button', { name: readLabel })
  const original = page.getByText(originalLabel)
  const check = page.getByRole('checkbox', { name: /确认用相同原引用、版本与操作键/ })
  const [first] = sends
  expect(first).toEqual({ path: `/api/v1/me/browser-sessions/${otherLoginRef}/end`, body: { confirmed: true, expectedRevision: '7' }, key: expect.stringMatching(/^[0-9a-f-]{36}$/) })
  await expect(retry).toBeDisabled()

  const resumeAuth = await pauseTabRecheck(page, login)
  await expect(page.getByText(otherLoginRef, { exact: false })).toHaveCount(0)
  await expect(retry).toHaveCount(0)
  const inventory = holdReply()
  login.inventoryReply = inventory.wait
  resumeAuth()
  await expect(page.getByText('正在只读确认是否仍是原浏览器登录。')).toBeVisible()
  await expect(original).toHaveCount(0)
  await expect(read).toBeDisabled()
  await page.screenshot({ path: testInfo.outputPath('session-rechecking-mobile.png'), fullPage: true })
  expect(sends).toEqual([first])
  inventory.release()

  await expect(original).toContainText(`${otherLoginRef} · 原版本 7`)
  await expect(check).toBeDisabled()
  await expect(retry).toBeDisabled()
  await page.screenshot({ path: testInfo.outputPath('session-recovery-mobile.png'), fullPage: true })
  await read.click()
  await expect(page.getByText(/本页没有其他可读的可用登录/)).toBeVisible()
  await expect(check).not.toBeChecked()
  await expect(retry).toBeDisabled()
  expect(sends).toEqual([first])
  await check.check(); await retry.click()
  await expect(page.getByText(/已取得原结束操作回执/)).toBeVisible()
  await expect(retry).toHaveCount(0)
  expect(sends).toEqual([first, first])
})

for (const { label, change } of lostLoginCases) {
  test(`an interrupted end command is erased on ${label}`, async ({ page }) => {
    const { login, sends } = await interruptedEnd(page, 'not-committed')
    const read = page.getByRole('button', { name: readLabel })
    const retry = page.getByRole('button', { name: retryLabel })
    const original = page.getByText(originalLabel)
    await expect(original).toBeVisible()
    const resume = await pauseTabRecheck(page, login)
    Object.assign(login, change)
    await expect(original).toHaveCount(0)
    resume()
    if (login.expired) await expect(page.getByRole('heading', { name: '当前登录已失效' })).toBeVisible()
    else await expect(read).toBeEnabled()
    await expect(retry).toHaveCount(0)
    await expect(original).toHaveCount(0)

    await restoreFixtureLogin(page, login)
    await expect(read).toBeEnabled()
    await read.click()
    await expect(page.getByRole('button', { name: `选择结束其他登录 ${otherLoginRef}` })).toBeEnabled()
    await expect(original).toHaveCount(0)
    await expect(retry).toHaveCount(0)
    expect(sends).toHaveLength(1)
  })
}
