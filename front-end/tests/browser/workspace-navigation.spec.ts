import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { principalId, serverId } from '../fixtures/servers'
import { acceptanceFixture, availableFixture, previewFixture } from '../fixtures/server-rules'

async function identity(page: Page, administrator = false) {
  const entry = { relationship: 'MEMBER', principalId, administrator, revision: '0', initialization: { state: 'READY', missing: [] } }
  const empty = { status: 'EMPTY', items: [] }
  const sections = {
    PROFILE: { status: 'DATA', items: [{ id: principalId, title: 'Fixture', detail: 'builder', at: '2026-10-01T00:00:00Z' }] },
    SERVERS: { status: 'DATA', items: [{ id: serverId, title: 'Managed' }] },
    MANAGEMENT: administrator ? { status: 'DATA', items: [{ id: principalId, title: 'PLATFORM' }] } : empty,
    PROJECTS: empty, WORKS: empty, IDENTITIES: empty, ANNOUNCEMENTS: empty,
  }
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ json: { data: { entry, sections } } }))
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({ json: { data: '102' } }))
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture', businessPermissions: { admin: true } } } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId, administrator, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}
test('workspace exposes people and activity without adding an activity tab or business forms', async ({ page }) => {
  await identity(page)
  await page.goto('/workspace')
  const navigation = page.getByRole('navigation', { name: '主要导航', exact: true })
  await expect(page.getByRole('link', { name: /人员目录/ })).toHaveAttribute('href', '/people')
  await expect(navigation.getByRole('link', { name: '活动', exact: true })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '我的', exact: true })).toHaveAttribute('href', '/me/profile')
  await expect(navigation.getByRole('link', { name: '管理', exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '明确提交平台治理' })).toHaveCount(0)
  await expect(page.getByRole('button', { name: '读取服务器管理列表' })).toHaveCount(0)
  await page.getByRole('link', { name: /Minecraft 活动/ }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Minecraft 活动' })).toBeVisible()
  await navigation.getByRole('link', { name: '我的', exact: true }).click()
  await expect(page).toHaveURL(/\/me\/profile$/)
  await expect(page.getByRole('navigation', { name: '个人空间导航' })).toBeVisible()
})
test('home uses confirmed management scope and opens current rules without accepting them', async ({ page }) => {
  await identity(page, true)
  let writes = 0
  page.on('request', request => { if (request.method() !== 'GET') writes++ })
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => route.fulfill({ headers: { ETag: '"v3"' }, json: previewFixture() }))
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: acceptanceFixture() } }))
  await page.goto('/workspace')
  await expect(page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '管理' })).toHaveAttribute('href', '/manage/servers')
  await expect(page.getByText('99+', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '查看规则与申请' }).click()
  await expect(page.getByRole('dialog').getByText(/禁止破坏他人建筑/)).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(writes).toBe(0)
  await page.route('**/api/v1/overview/home*', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }))
  await page.getByRole('button', { name: '重新检查入站状态' }).click()
  await expect(page.getByText(/入站状态尚未确认/)).toBeVisible()
  await expect(page.getByText('Managed')).toHaveCount(0)
  await expect(page.getByRole('link', { name: '管理', exact: true })).toHaveCount(0)
})

test('content pages distinguish empty windows and render formatted text without loading remote images', async ({ page }) => {
  await identity(page)
  const empty = { data: { items: [], nextCursor: null } }
  for (const path of ['announcements', 'polls', 'works', 'me/pending-decisions']) {
    await page.route('**/api/v1/' + path + '?*', route => route.fulfill({ json: empty }))
  }
  await page.goto('/announcements')
  await expect(page.getByText('本页没有可读公告。')).toBeVisible()
  await page.goto('/polls')
  await expect(page.getByText('目前没有待决策。')).toBeVisible()
  await expect(page.getByText('此作用域没有当前账号可读的投票。')).toBeVisible()
  await page.goto('/works')
  await expect(page.getByText('当前范围没有可显示的作品。')).toBeVisible()
  await page.getByRole('button', { name: '新建草稿' }).click()
  await page.getByRole('textbox', { name: '正文' }).fill('**正文预览**\n\n![remote](https://example.org/track)\n\n<img src=x onerror=alert(1)> [外部](javascript:alert(1))')
  await page.getByRole('button', { name: '预览', exact: true }).click()
  await expect(page.locator('.content-markdown strong')).toHaveText('正文预览')
  await expect(page.locator('.content-markdown img, .content-markdown a')).toHaveCount(0)
  await expect(page.locator('.content-markdown')).toContainText('<img src=x onerror=alert(1)>')
})
test('identity token claims never open platform administration and entry outages remain unknown', async ({ page }) => {
  await identity(page)
  let commands = 0
  page.on('request', request => { if (request.method() === 'POST') commands++ })
  await page.goto('/admin/members')
  await expect(page.getByRole('heading', { name: '此页面需要平台管理员权限' })).toBeVisible()
  await expect(page.getByLabel('治理目标的 LAS LOG 主体引用')).toHaveCount(0)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }))
  await page.reload()
  await expect(page.getByRole('heading', { name: '访问状态暂不可用' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '先完成平台入站' })).toHaveCount(0)
  expect(commands).toBe(0)
})
test('unentered identity sees onboarding instead of fabricated empty server results', async ({ page }) => {
  await identity(page)
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'UNENTERED', principalId: null, administrator: false, revision: null, initialization: { state: 'NOT_APPLICABLE', missing: [] } } } }))
  await page.goto('/servers')
  await expect(page.getByRole('heading', { name: '先完成平台入站' })).toBeVisible()
  await expect(page.getByRole('link', { name: '前往入站', exact: true })).toHaveAttribute('href', '/onboarding')
  await expect(page.getByRole('button', { name: '读取服务器列表' })).toHaveCount(0)
})
test('participant tile opens checked dynamic details without accepting rules or submitting applications', async ({ page }) => {
  await identity(page)
  let previews = 0; let commands = 0
  page.on('request', request => { if (request.method() === 'POST') commands++ })
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: availableFixture() } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => { previews++; return route.fulfill({ headers: { ETag: '"v3"' }, json: previewFixture() }) })
  await page.route(`**/api/v1/servers/${serverId}/rule-acceptance`, route => route.fulfill({ json: { data: acceptanceFixture() } }))
  await page.goto('/servers')
  await page.getByRole('button', { name: '读取服务器列表', exact: true }).click()
  await page.locator('.server-tile').click()
  await expect(page).toHaveURL(new RegExp(`/servers/${serverId}$`))
  await expect(page.getByText('禁止破坏他人建筑。', { exact: false })).toBeVisible()
  expect(previews).toBe(1); expect(commands).toBe(0)
})
test('unknown or invalid detail selection never fetches arbitrary server private data', async ({ page }) => {
  await identity(page)
  let reads = 0
  await page.route('**/api/v1/servers/available', route => route.fulfill({ json: { data: { qualificationOwnerAvailable: false, items: [] } } }))
  await page.route(`**/api/v1/servers/${serverId}/preview`, route => { reads++; return route.abort() })
  await page.goto(`/servers/${serverId}`)
  await expect(page.getByRole('button', { name: '读取可预览服务器' })).toBeVisible()
  expect(reads).toBe(0)
  await page.goto('/servers/not-a-uuid')
  await expect(page.getByRole('heading', { name: '服务器引用无效' })).toBeVisible()
  expect(reads).toBe(0)
})
test('gateway and reconciliation pages show actual read-only results and outage is never healthy', async ({ page }) => {
  await identity(page, true)
  let reads = 0; let commands = 0
  page.on('request', request => { if (request.method() === 'POST') commands++ })
  await page.route('**/api/v1/admin/gateways', route => { reads++; return route.fulfill({ json: { data: [{ gatewayId: serverId, name: '<script>gateway</script>', state: 'ACTIVE', revision: '3', serverIds: [serverId] }] } }) })
  await page.route('**/api/v1/admin/sso-reconciliation/status', route => route.fulfill({ json: { data: {
    active: '7', inactive: '2', dueActive: '1', dueInactive: '0', leased: '0', terminal: '0', stopped: '0',
    overdueActive: '0', overdueInactive: '0', unavailable: '0', budgetDeferred: '0', lastDiscoveredAt: null,
    capacityExceeded: false, epochBlocked: false, rateLimited: true, discoveryUnavailable: false,
  } } }))
  await page.goto('/admin/gateways')
  await page.getByRole('button', { name: '读取网关列表' }).click()
  await page.getByRole('button', { name: '检查 <script>gateway</script>', exact: true }).click()
  await expect(page.getByText('已读版本 3', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '读取此范围的游戏执行状态' })).toBeVisible()
  expect(reads).toBe(1)
  await page.goto('/admin/operations')
  await page.getByRole('button', { name: '检查 SSO 对账状态' }).click()
  await expect(page.getByText('最近发现时间：尚未确认')).toBeVisible()
  await expect(page.getByRole('status').filter({ hasText: '存在容量、epoch、限流或发现异常' })).toBeVisible()
  await page.route('**/api/v1/admin/sso-reconciliation/status', route => route.fulfill({ status: 503, json: { error: { code: 'AUTHORIZATION_STATE_UNAVAILABLE' } } }))
  await page.getByRole('button', { name: '检查 SSO 对账状态' }).click()
  await expect(page.getByText('SSO 对账状态暂不可用', { exact: false })).toBeVisible()
  await expect(page.getByText('本次读取未报告上述异常', { exact: false })).toHaveCount(0)
  await expect(page.getByRole('status').filter({ hasText: '存在容量、epoch、限流或发现异常' })).toHaveCount(0)
  expect(commands).toBe(0)
})
test('split workspace remains readable on mobile and desktop with keyboard and reduced motion', async ({ page }, testInfo) => {
  await identity(page)
  await page.emulateMedia({ reducedMotion: 'reduce' })
  for (const [width, height] of [[1440, 1000], [375, 812], [812, 375]]) {
    await page.setViewportSize({ width: width!, height: height! })
    await page.goto('/workspace')
    await expect(page.getByRole('heading', { name: '欢迎，Fixture' })).toBeVisible()
    await expect(page.getByRole('link', { name: /Minecraft 活动/ })).toBeVisible()
    await page.screenshot({ path: testInfo.outputPath(`workspace-${width}.png`), fullPage: true })
    await page.addStyleTag({ content: ':root { font-size: 24px; }' })
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  }
})
