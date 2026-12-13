import { expect, test } from '@playwright/test'
const id = 'd3254809-8807-48df-b3be-8b849d233bc1'
const profileBase = { principalId: id, enteredAt: '2026-10-13T00:00:00Z', hasAvatar: false, qq: '12345', qqRequired: true, handle: 'test-handle', handleChangeAvailableAt: '2099-11-13T00:00:00Z' }
async function identity(page: import('@playwright/test').Page) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: id, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: id, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}
test('own profile uses a checked ETag and explicit save without changing SSO identity', async ({ page }) => {
  await identity(page)
  let saved = false; let commands = 0
  await page.route('**/api/v1/me/profile', route => {
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: saved ? '"v1"' : '"v0"' }, json: { data: { ...profileBase, displayName: saved ? 'LAS LOG' : null, bio: saved ? '简介' : null, updatedAt: saved ? '2026-10-13T00:01:00Z' : null, revision: saved ? '1' : '0' } } })
    commands++; expect(route.request().headers()['if-match']).toBe('"v0"'); expect(route.request().postDataJSON()).toEqual({ displayName: 'LAS LOG', bio: '简介', confirmed: true }); saved = true
    return route.fulfill({ headers: { ETag: '"v1"' }, json: { data: { ...profileBase, displayName: 'LAS LOG', bio: '简介', updatedAt: '2026-10-13T00:01:00Z', revision: '1' } } })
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
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: '"v0"' }, json: { data: { ...profileBase, displayName: null, bio: null, updatedAt: null, revision: '0' } } })
    commands++;return route.fulfill({ status: 412, json: { error: { code: 'VERSION_CONFLICT' } } })
  })
  await page.goto('/me/profile');await page.getByRole('button', { name: '明确读取本人资料' }).click();await page.getByLabel('LAS LOG 显示名（可选）').fill('保留草稿');await page.getByRole('checkbox', { name: '确认保存本人的显示名与简介，空字段将清除。', exact: true }).check();await page.getByRole('button', { name: '明确保存本人资料' }).click()
  await expect(page.getByText('资料或平台关系已变化', { exact: false })).toBeVisible();await expect(page.getByLabel('LAS LOG 显示名（可选）')).toHaveValue('保留草稿');expect(commands).toBe(1);await expect(page.getByRole('button', { name: '明确保存本人资料' })).toBeDisabled()
})
test('profile controls remain readable on mobile large text and input cannot exceed codepoint limit', async ({ page }) => {
  await identity(page);await page.route('**/api/v1/me/profile', route => route.fulfill({ headers: { ETag: '"v0"' }, json: { data: { ...profileBase, displayName: null, bio: null, updatedAt: null, revision: '0' } } }))
  await page.setViewportSize({ width: 375, height: 812 });await page.goto('/me/profile');await page.addStyleTag({ content: ':root { font-size: 24px; }' });await page.getByRole('button', { name: '明确读取本人资料' }).click();await page.getByLabel('LAS LOG 显示名（可选）').fill('😀'.repeat(65));await expect(page.getByText('请将文本改为规定长度', { exact: false })).toBeVisible();expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
})
test('profile text renders escaped and explicit clearing sends null with the checked version', async ({ page }) => {
  await identity(page)
  const literal = '<img src=x onerror="window.__profileExecuted=true">'
  let commands = 0
  await page.route('**/api/v1/me/profile', route => {
    if (route.request().method() === 'GET') return route.fulfill({ headers: { ETag: '"v5"' }, json: { data: { ...profileBase, displayName: '名字', bio: literal, updatedAt: '2026-10-13T00:00:00Z', revision: '5' } } })
    commands++
    expect(route.request().headers()['if-match']).toBe('"v5"')
    expect(route.request().postDataJSON()).toEqual({ displayName: null, bio: null, confirmed: true })
    return route.fulfill({ headers: { ETag: '"v6"' }, json: { data: { ...profileBase, displayName: null, bio: null, updatedAt: '2026-10-13T00:02:00Z', revision: '6' } } })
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
    : route.fulfill({ headers: { ETag: '"v1"' }, json: { data: { ...profileBase, displayName: null, bio: null, updatedAt: null, revision: '0' } } }))
  await page.goto('/me/profile')
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  await expect(page.getByText('本人资料暂时无法确认', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '明确保存本人资料' })).toBeDisabled()
  outage = false
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  await expect(page.getByText('资料版本尚未确认，不能保存。')).toBeVisible()
  await expect(page.getByText('已保存显示名：未设置')).toHaveCount(0)
})

test('upgraded visitor supplies only missing QQ and retains existing handle and display name', async ({ page }) => {
  await identity(page)
  const before = { ...profileBase, displayName: '保留显示名', bio: null, updatedAt: '2026-10-13T00:01:00Z', revision: '7', qq: null }
  let commands = 0
  await page.route('**/api/v1/me/profile', route => route.fulfill({ headers: { ETag: '"v7"' }, json: { data: before } }))
  await page.route('**/api/v1/me/profile/initialization', route => {
    commands++
    expect(route.request().headers()['if-match']).toBe('"v7"')
    expect(route.request().postDataJSON()).toEqual({ confirmed: true, qq: '54321' })
    return route.fulfill({ headers: { ETag: '"v8"' }, json: { data: { ...before, revision: '8', qq: '54321' } } })
  })
  await page.goto('/me/profile')
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  await expect(page.getByText(/保留当前 handle @test-handle/)).toBeVisible()
  await expect(page.getByLabel('LAS LOG handle（必填）')).toHaveCount(0)
  const qq = page.getByLabel('QQ 号码（成员必填）')
  await qq.fill('01234')
  await expect(page.getByText('请输入符合格式的 QQ 号码。')).toBeVisible()
  await expect(page.getByRole('button', { name: '完成本人资料初始化' })).toBeDisabled()
  await qq.fill('54321')
  await page.getByRole('checkbox', { name: '确认初始化本人资料' }).check()
  await page.getByRole('button', { name: '完成本人资料初始化' }).click()
  await expect(page.getByText(/本人资料初始化已完成/)).toBeVisible()
  await expect(page.getByText('已保存显示名：保留显示名')).toBeVisible()
  await expect(page.getByText(/当前 handle：@test-handle/)).toBeVisible()
  expect(commands).toBe(1)
})

test('new visitor identifies a replacement handle after a collision without replaying the command', async ({ page }) => {
  await identity(page)
  const before = { ...profileBase, displayName: null, bio: null, updatedAt: null, revision: '0', qq: null, qqRequired: false, handle: null, handleChangeAvailableAt: null }
  let commands = 0
  await page.route('**/api/v1/me/profile', route => route.fulfill({ headers: { ETag: '"v0"' }, json: { data: before } }))
  await page.route('**/api/v1/me/profile/initialization', route => {
    commands++
    expect(route.request().headers()['if-match']).toBe('"v0"')
    expect(route.request().postDataJSON()).toEqual({ confirmed: true, handle: commands === 1 ? 'taken-handle' : 'new-handle', displayName: '访客显示名' })
    if (commands === 1) return route.fulfill({ status: 409, json: { error: { code: 'HANDLE_UNAVAILABLE' } } })
    return route.fulfill({ headers: { ETag: '"v1"' }, json: { data: { ...before, revision: '1', displayName: '访客显示名', updatedAt: '2026-10-13T00:01:00Z', handle: 'new-handle', handleChangeAvailableAt: '2099-11-13T00:00:00Z' } } })
  })
  await page.goto('/me/profile')
  await page.getByRole('button', { name: '明确读取本人资料' }).click()
  const handle = page.getByLabel('LAS LOG handle（必填）')
  await handle.fill('Taken-Handle')
  await page.getByLabel('LAS LOG 显示名（可选）').fill('访客显示名')
  const confirmation = page.getByRole('checkbox', { name: '确认初始化本人资料' })
  const submit = page.getByRole('button', { name: '完成本人资料初始化' })
  await confirmation.check()
  await submit.click()
  await expect(page.getByRole('alert')).toContainText('这个 handle 不可用')
  await expect(submit).toBeDisabled()
  expect(commands).toBe(1)
  await handle.fill('New-Handle')
  await confirmation.check()
  await submit.click()
  await expect(page.getByText(/当前 handle：@new-handle/)).toBeVisible()
  expect(commands).toBe(2)
})

test('rereading the profile keeps the local avatar but requires consent for the new revision', async ({ page }) => {
  await identity(page)
  const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=', 'base64')
  const profile = { ...profileBase, displayName: null, bio: null, updatedAt: null }
  let revision = '0'
  const uploads: string[] = []
  await page.route('**/api/v1/me/profile', route => route.fulfill({
    headers: { ETag: `"v${revision}"` }, json: { data: { ...profile, revision } },
  }))
  await page.route('**/api/v1/me/profile/avatar**', route => {
    const request = route.request()
    if (request.method() === 'GET') return route.fulfill({ contentType: 'image/png', body: png })
    expect(request.method()).toBe('PUT')
    expect(request.postDataBuffer()).toEqual(png)
    uploads.push(request.headers()['if-match'] ?? '')
    return route.fulfill({ headers: { ETag: '"v2"' }, json: { data: { ...profile, revision: '2', hasAvatar: true } } })
  })
  await page.goto('/me/profile')
  const load = page.getByRole('button', { name: '明确读取本人资料' })
  await load.click()
  await page.getByLabel('选择头像图片').setInputFiles({ name: 'avatar.png', mimeType: 'image/png', buffer: png })
  const preview = page.getByAltText('所选头像的本地预览')
  await expect(preview).toHaveJSProperty('naturalWidth', 1)
  const confirm = page.getByRole('checkbox', { name: /确认用所选图片设置头像/ })
  const upload = page.getByRole('button', { name: '上传头像' })
  await confirm.check()
  await expect(upload).toBeEnabled()
  revision = '1'
  await load.click()
  await expect(page.getByText(/本人资料引用：.*已检查版本 1/)).toBeVisible()
  await expect(preview).toHaveJSProperty('naturalWidth', 1)
  await expect(confirm).not.toBeChecked()
  await expect(upload).toBeDisabled()
  expect(uploads).toEqual([])
  await confirm.check()
  await upload.click()
  await expect(page.getByText('头像已保存。', { exact: true })).toBeVisible()
  await expect(preview).toHaveCount(0)
  await expect(page.getByAltText('已保存头像')).toHaveJSProperty('naturalWidth', 1)
  expect(uploads).toEqual(['"v1"'])
})
