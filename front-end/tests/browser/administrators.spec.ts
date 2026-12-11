import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
const actor = 'd3254809-8807-48df-b3be-8b849d233bc1'
const target = 'dd254809-8807-48df-b3be-8b849d233bc2'
const profile = { principalId: target, issuer: 'https://auth.example', subject: target, active: false, member: true, suspended: false, usable: false }
async function identity(page: Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: actor, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: actor, administrator: true, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
  await page.route(`**/api/v1/admin/administrators/targets/${target}`, route => route.fulfill({ json: { data: { revision: '9007199254740993', target: profile } } }))
}
async function inspect(page: Page) {
  await page.getByLabel('已知成员的 LAS LOG 主体引用').fill(target)
  await page.getByRole('button', { name: '检查任免目标' }).click()
  await expect(page.getByText('已验证 issuer：', { exact: false })).toBeVisible()
}
test('administrator appointment uses exact preview and explicit confirmation without auto execution', async ({ page }) => {
  await identity(page)
  let submitted = 0
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: actor, administrator: submitted === 0, revision: String(submitted), initialization: { state: 'READY', missing: [] } } } }))
  await page.route(`**/api/v1/admin/administrators/${target}/assignment`, route => {
    submitted++
    expect(route.request().postDataJSON()).toEqual({ active: true, reason: '独立管理账号', confirmed: true, expectedRevision: '9007199254740993' })
    expect(route.request().headers()['x-csrf-token']).toContain('fixture-proof')
    return route.fulfill({ json: { data: { principalId: target, active: true, changed: true, revision: '9007199254740994' } } })
  })
  await page.goto('/admin/administrators')
  await inspect(page)
  expect(submitted).toBe(0)
  await page.getByLabel('任免原因').fill('独立管理账号')
  await expect(page.getByRole('button', { name: '明确提交管理员任免' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认以当前账号对上述主体执行任命/ }).check()
  await page.getByRole('button', { name: '明确提交管理员任免' }).click()
  await expect(page.getByRole('heading', { name: '此页面需要平台管理员权限' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '平台管理员任免' })).toHaveCount(0)
  expect(submitted).toBe(1)
  expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('stale revision refuses one command and requires a new target inspection', async ({ page }) => {
  await identity(page)
  let submitted = 0
  await page.route(`**/api/v1/admin/administrators/${target}/assignment`, route => { submitted++; return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } }) })
  await page.goto('/admin/administrators')
  await inspect(page)
  await page.getByLabel('任免原因').fill('明确原因')
  await page.getByRole('checkbox', { name: /确认以当前账号对上述主体执行任命/ }).check()
  await page.getByRole('button', { name: '明确提交管理员任免' }).click()
  await expect(page.getByText('管理员或目标状态已变化', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '明确提交管理员任免' })).toHaveCount(0)
  expect(submitted).toBe(1)
})
test('action changes clear preview and revoke requires its own current-account confirmation', async ({ page }) => {
  await identity(page)
  await page.goto('/admin/administrators')
  await inspect(page)
  await page.getByLabel('任免原因').fill('移除分配')
  await page.getByLabel('管理员动作').selectOption({ label: '撤销平台管理员' })
  await expect(page.getByRole('button', { name: '明确提交管理员任免' })).toHaveCount(0)
  await page.getByRole('button', { name: '检查任免目标' }).click()
  await expect(page.getByText('将立即结束此管理员分配', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '明确提交管理员任免' })).toBeDisabled()
})
test('administrator governance wraps identity references on mobile at large text size', async ({ page }) => {
  await identity(page)
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/admin/administrators')
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  await inspect(page)
  await expect(page.getByRole('heading', { name: '平台管理员任免' })).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
