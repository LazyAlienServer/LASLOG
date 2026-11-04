import { expect, test } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
async function identity(page: import('@playwright/test').Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: false, revision: '0' } } }))
}
test('own profile uses a checked ETag and explicit save without changing SSO identity', async ({ page }) => {
  await identity(page)
  let saved = false; let commands = 0
  await page.route('**/api/v1/me/profile', route => {
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: saved ? '"v1"' : '"v0"' }, json: { data: { principalId: id, displayName: saved ? 'LAS LOG' : null, bio: saved ? '简介' : null, enteredAt: '2026-10-13T00:00:00Z', updatedAt: saved ? '2026-10-13T00:01:00Z' : null, revision: saved ? '1' : '0' } } })
    commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ displayName: 'LAS LOG', bio: '简介', confirmed: true }); saved = true
    return route.fulfill({ headers: { ETag: '"v1"' }, json: { data: { principalId: id, displayName: 'LAS LOG', bio: '简介', enteredAt: '2026-10-13T00:00:00Z', updatedAt: '2026-10-13T00:01:00Z', revision: '1' } } })
  })
  await page.goto('/me/profile')
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  await page.getByLabel('LAS LOG 显示名（可选）').fill('LAS LOG')
  await page.getByLabel('本人简介（可选纯文本）').fill('简介')
  await expect(page.getByRole('button', { name: '明确保存本人资料' })).toBeDisabled()
  await page.getByRole('checkbox', { name: /确认保存本人的显示名与简介/ }).check()
  await page.getByRole('button', { name: '明确保存本人资料' }).click()
  await expect(page.getByText('本人资料已保存', { exact: false })).toBeVisible()
  await expect(page.getByRole('heading', { name: '个人资料', exact: true })).toBeVisible()
  await expect(page.getByText('已保存显示名：LAS LOG')).toBeVisible()
  expect(commands).toBe(1);expect(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`)).toBe('0:0')
})
test('profile conflict preserves draft and never retries the PUT', async ({ page }) => {
  await identity(page);let commands=0
  await page.route('**/api/v1/me/profile', route => {
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: '"v0"' }, json: { data: { principalId: id, displayName: null, bio: null, enteredAt: '2026-10-13T00:00:00Z', updatedAt: null, revision: '0' } } })
    commands++;return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } })
  })
  await page.goto('/me/profile');await page.getByRole('button', { name: '明确读取本人资料' }).click();await page.getByLabel('LAS LOG 显示名（可选）').fill('保留草稿');await page.getByRole('checkbox', { name: '确认保存本人的显示名与简介，空字段将清除。', exact: true }).check();await page.getByRole('button', { name: '明确保存本人资料' }).click()
  await expect(page.getByText('资料或平台关系已变化', { exact: false })).toBeVisible();await expect(page.getByLabel('LAS LOG 显示名（可选）')).toHaveValue('保留草稿');expect(commands).toBe(1);await expect(page.getByRole('button', { name: '明确保存本人资料' })).toBeDisabled()
})
test('profile controls remain readable on mobile large text and input cannot exceed codepoint limit', async ({ page }) => {
  await identity(page);await page.route('**/api/v1/me/profile', route => route.fulfill({ headers: { ETag: '"v0"' }, json: { data: { principalId: id, displayName: null, bio: null, enteredAt: '2026-10-13T00:00:00Z', updatedAt: null, revision: '0' } } }))
  await page.setViewportSize({ width: 375, height: 812 });await page.goto('/me/profile');await page.addStyleTag({ content: ':root { font-size: 24px; }' });await page.getByRole('button', { name: '明确读取本人资料' }).click();await page.getByLabel('LAS LOG 显示名（可选）').fill('😀'.repeat(65));await expect(page.getByText('请将文本改为规定长度', { exact: false })).toBeVisible();expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('profile text renders escaped and explicit clearing sends null with the checked version', async ({ page }) => {
  await identity(page)
  const literal = '<img src=x onerror="window.__profileExecuted=true">'
  let commands = 0
  await page.route('**/api/v1/me/profile', route => {
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: '"v5"' }, json: { data: { principalId: id, displayName: '名字', bio: literal, enteredAt: '2026-10-13T00:00:00Z', updatedAt: '2026-10-13T00:01:00Z', revision: '5' } } })
    commands++
    expect(route.request().headers()['if-match']).toBe('"v5"')
    expect(route.request().postDataJSON()).toEqual({ displayName: null, bio: null, confirmed: true })
    return route.fulfill({ headers: { ETag: '"v6"' }, json: { data: { principalId: id, displayName: null, bio: null, enteredAt: '2026-10-13T00:00:00Z', updatedAt: '2026-10-13T00:02:00Z', revision: '6' } } })
  })
  await page.goto('/me/profile')
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  await expect(page.getByText(`已保存简介：${literal}`, { exact: true })).toBeVisible()
  expect(await page.evaluate(() => Object.hasOwn(window, '__profileExecuted'))).toBe(false)
  await page.getByLabel('LAS LOG 显示名（可选）').fill('')
  await page.getByLabel('本人简介（可选纯文本）').fill('')
  await page.getByRole('checkbox', { name: /确认保存本人的显示名与简介/ }).check()
  await page.getByRole('button', { name: '明确保存本人资料' }).click()
  await expect(page.getByText('已保存显示名：未设置')).toBeVisible()
  await expect(page.getByText('已保存简介：未设置')).toBeVisible()
  expect(commands).toBe(1)
})
test('profile outage or mismatched ETag is unavailable rather than an empty confirmed editor', async ({ page }) => {
  await identity(page)
  let outage = true
  await page.route('**/api/v1/me/profile', route => outage
    ? route.fulfill({ status: 503, json: { error: { code: 'SSO_STATE_UNAVAILABLE' } } })
    : route.fulfill({ headers: { ETag: '"v1"' }, json: { data: { principalId: id, displayName: null, bio: null, enteredAt: '2026-10-13T00:00:00Z', updatedAt: null, revision: '0' } } }))
  await page.goto('/me/profile')
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  await expect(page.getByText('本人资料暂时无法确认', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '明确保存本人资料' })).toBeDisabled()
  outage = false
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  await expect(page.getByText('资料版本尚未确认，不能保存。')).toBeVisible()
  await expect(page.getByText('已保存显示名：未设置')).toHaveCount(0)
})
