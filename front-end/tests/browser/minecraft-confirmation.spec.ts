import { expect, test } from '@playwright/test'
const id = '019a0000-0000-7000-8000-000000000001'
const token = `${id}.${'x'.repeat(43)}`
async function setup(page: import('@playwright/test').Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
}
function inspected() { return { challengeId: id, purpose: 'BIND_IDENTITY', mode: 'OFFLINE', exactName: 'Steve', expiresAt: new Date(Date.now() + 300000).toISOString(), bindingStatus: 'UNBOUND', routeEffect: 'ESTABLISH_MISSING_ROUTE' } }
test('opening and inspecting never bind and explicit checkbox confirms only once without secret storage', async ({ page }) => {
  await setup(page); let inspect = 0; let confirm = 0
  await page.route('**/api/v1/minecraft/challenges/inspect', route => { inspect++; expect(route.request().postDataJSON()).toEqual({ token }); return route.fulfill({ json: { data: inspected() } }) })
  await page.route('**/api/v1/minecraft/challenges/confirm', route => { confirm++; expect(route.request().postDataJSON()).toEqual({ token, confirmed: true }); return route.fulfill({ json: { data: { challengeId: id, bindingStatus: 'CREATED', connectionState: 'IDENTITY_CONFIRMED', linkId: id, repeated: false } } }) })
  await page.goto(`/minecraft-confirm#token=${token}`)
  await expect(page.getByLabel('当前游戏连接的确认凭据')).toHaveValue(token); expect(page.url()).not.toContain(token); expect(inspect).toBe(0); expect(confirm).toBe(0)
  await page.getByRole('button', { name: '检查连接信息' }).click(); await expect(page.getByText('Steve', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '明确确认这条连接' })).toBeDisabled(); expect(confirm).toBe(0)
  await page.getByRole('checkbox').check(); await page.getByRole('button', { name: '明确确认这条连接' }).click()
  await expect(page.getByText('身份绑定或当前所有者确认已完成。', { exact: false })).toBeVisible(); expect(confirm).toBe(1)
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('explicit owner conflict is shown as a refusal, not successful binding', async ({ page }) => {
  await setup(page); let confirms = 0
  await page.route('**/api/v1/minecraft/challenges/inspect', route => route.fulfill({ json: { data: inspected() } }))
  await page.route('**/api/v1/minecraft/challenges/confirm', route => { confirms++; return route.fulfill({ status: 409, json: { error: { code: 'IDENTITY_UNAVAILABLE' } } }) })
  await page.goto(`/minecraft-confirm#token=${token}`); await page.getByRole('button', { name: '检查连接信息' }).click(); await page.getByRole('checkbox').check(); await page.getByRole('button', { name: '明确确认这条连接' }).click()
  await expect(page.getByRole('alert')).toContainText('当前绑定者'); await expect(page.getByRole('button', { name: '明确确认这条连接' })).toHaveCount(0); expect(confirms).toBe(1)
})
test('an interrupted confirmation reply requires a fresh inspection and confirmation', async ({ page }) => {
  await setup(page)
  let inspections = 0; let confirmations = 0
  const inspect = page.getByRole('button', { name: '检查连接信息' })
  const confirm = page.getByRole('button', { name: '明确确认这条连接' })
  const acknowledged = page.getByRole('checkbox', { name: /我确认这是我正在使用的游戏连接/ })
  await page.route('**/api/v1/minecraft/challenges/inspect', route => { inspections++; return route.fulfill({ json: { data: inspected() } }) })
  await page.route('**/api/v1/minecraft/challenges/confirm', route => { confirmations++; return route.abort('connectionreset') })
  await page.goto(`/minecraft-confirm#token=${token}`)
  await inspect.click(); await acknowledged.check(); await confirm.click()
  await expect(page.getByRole('alert')).toContainText('本次结果尚未确认')
  await expect(page.getByText(/身份绑定或当前所有者确认已完成/)).toHaveCount(0)
  await expect(acknowledged).toHaveCount(0)
  await expect(confirm).toHaveCount(0)
  expect({ inspections, confirmations }).toEqual({ inspections: 1, confirmations: 1 })
  await inspect.click()
  await expect(acknowledged).not.toBeChecked()
  await expect(confirm).toBeDisabled()
  expect({ inspections, confirmations }).toEqual({ inspections: 2, confirmations: 1 })
})
test('confirmation remains keyboard readable at mobile large text and landscape', async ({ page }) => {
  await setup(page); await page.route('**/api/v1/minecraft/challenges/inspect', route => route.fulfill({ json: { data: inspected() } }))
  await page.setViewportSize({ width: 375, height: 812 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await page.goto(`/minecraft-confirm#token=${token}`)
  await page.addStyleTag({ content: ':root { font-size: 24px; }' }); await page.getByRole('button', { name: '检查连接信息' }).click()
  await page.getByRole('checkbox').focus(); await page.keyboard.press('Space'); await expect(page.getByRole('button', { name: '明确确认这条连接' })).toBeEnabled()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.setViewportSize({ width: 812, height: 375 }); expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('a new fragment in the same confirmed tab resets success without automatically inspecting or confirming', async ({ page }) => {
  await setup(page); let inspections = 0; let confirmations = 0
  await page.route('**/api/v1/minecraft/challenges/inspect', route => { inspections++; return route.fulfill({ json: { data: inspected() } }) })
  await page.route('**/api/v1/minecraft/challenges/confirm', route => { confirmations++; return route.fulfill({ json: { data: { challengeId: id, bindingStatus: 'CREATED', connectionState: 'IDENTITY_CONFIRMED', linkId: id, repeated: false } } }) })
  await page.goto(`/minecraft-confirm#token=${token}`)
  await page.getByRole('button', { name: '检查连接信息' }).click(); await page.getByRole('checkbox').check(); await page.getByRole('button', { name: '明确确认这条连接' }).click()
  await expect(page.getByText('身份绑定或当前所有者确认已完成。', { exact: false })).toBeVisible()
  const next = `${id}.${'y'.repeat(43)}`
  await page.evaluate(value => { window.location.hash = `token=${value}` }, next)
  await expect(page.getByLabel('当前游戏连接的确认凭据')).toHaveValue(next)
  await expect(page.getByText('身份绑定或当前所有者确认已完成。', { exact: false })).toHaveCount(0)
  expect(page.url()).not.toContain(next); expect(inspections).toBe(1); expect(confirmations).toBe(1)
})
test('a late inspection cannot populate a replacement fragment in the same tab', async ({ page }) => {
  await setup(page)
  let release!: () => void
  let entered!: () => void
  const held = new Promise<void>(resolve => { release = resolve })
  const started = new Promise<void>(resolve => { entered = resolve })
  await page.route('**/api/v1/minecraft/challenges/inspect', async route => { entered(); await held; return route.fulfill({ json: { data: inspected() } }) })
  await page.goto(`/minecraft-confirm#token=${token}`)
  await page.getByRole('button', { name: '检查连接信息' }).click(); await started
  const next = `${id}.${'z'.repeat(43)}`
  await page.evaluate(value => { window.location.hash = `token=${value}` }, next); release()
  await expect(page.getByLabel('当前游戏连接的确认凭据')).toHaveValue(next)
  await expect(page.getByRole('checkbox')).toHaveCount(0)
  await expect(page.getByRole('button', { name: '检查连接信息' })).toBeEnabled()
  expect(page.url()).not.toContain(next)
})
