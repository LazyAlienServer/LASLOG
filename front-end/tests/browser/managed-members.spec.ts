import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'

const viewer = 'd3254809-8807-48df-b3be-8b849d233bc1'
const first = 'dd254809-8807-48df-b3be-8b849d233bc2'
const second = 'ee254809-8807-48df-b3be-8b849d233bc3'
const serverId = 'ba254809-8807-48df-b3be-8b849d233bc4'
const gameTime = '2026-12-01T12:00:00Z'
const person = (id: string, name: string, handle: string) => ({ principalId: id, displayName: name, handle, hasAvatar: false, administrator: false, relationship: 'MEMBER', suspended: false, initializationState: 'READY' })
const north = person(first, 'North Builder', 'north-builder')
const south = person(second, 'South Builder', 'south-builder')
const event = 'aa254809-8807-48df-b3be-8b849d233bc8'
const window = (items: unknown[], nextCursor: string | null = null) => ({ data: { items, nextCursor } })
const summary = (row: typeof north) => ({ data: { person: row, platformAppointment: false } })

async function authenticated(page: Page, admin = true) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: viewer, username: 'Test Admin' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: { relationship: 'MEMBER', principalId: viewer, administrator: admin, revision: '0', initialization: { state: 'READY', missing: [] } } } }))
}

test('member directory uses a read-only quick drawer and restores its filtered continuation', async ({ page }, testInfo) => {
  await authenticated(page)
  await page.route('**/api/v1/admin/people?*', route => {
    const params = new URL(route.request().url()).searchParams
    return route.fulfill({ json: params.get('cursor') === 'next_member' ? window([south]) : window([north], 'next_member') })
  })
  await page.route(`**/api/v1/admin/people/${second}`, route => route.fulfill({ json: summary(south) }))
  await page.goto('/admin/members')
  const search = page.getByRole('searchbox', { name: '按 @handle 或昵称搜索' })
  await search.fill('Builder')
  await page.getByRole('button', { name: '搜索人员' }).click()
  await page.getByRole('button', { name: '下一页' }).click()
  await page.getByRole('button', { name: '快速查看 South Builder' }).click()
  const drawer = page.getByRole('dialog', { name: '快速查看成员' })
  await expect(drawer.getByRole('heading', { name: 'South Builder' })).toBeVisible()
  await expect(drawer.getByRole('button', { name: '检查治理影响' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('managed-member-drawer.png') })
  await drawer.getByRole('link', { name: '打开管理详情' }).click()
  await expect(page).toHaveURL(new RegExp(`/admin/members/${second}\\?q=Builder$`))
  await expect(page.getByRole('heading', { name: 'South Builder' })).toBeVisible()
  await page.getByRole('link', { name: '返回人员列表' }).click()
  await expect(search).toHaveValue('Builder')
  await expect(page.getByRole('heading', { name: 'South Builder' })).toBeVisible()
})

test('member detail lazily reads seven sections and preserves exact server and typed audit links', async ({ page }, testInfo) => {
  await authenticated(page)
  const calls: string[] = []
  await page.route('**/api/v1/admin/people/**', route => {
    const path = new URL(route.request().url()).pathname
    const section = path.split('/').at(-1)!
    calls.push(section)
    if (section === first) return route.fulfill({ json: summary(north) })
    if (section === 'games') return route.fulfill({ json: window([{ gameName: 'KnownGame', mode: 'PREMIUM', defaultDisplay: true, linkedAt: gameTime, lastObservedAt: gameTime, playtimeSeconds: 120, identityUuid: 'UNAPPROVED_GAME_ID' }]) })
    if (section === 'connections') return route.fulfill({ json: window([{ mode: 'PREMIUM', confirmedAt: gameTime, endedAt: null, remoteAddress: 'PRIVATE_NETWORK' }]) })
    return route.fulfill({ json: window([{ projectId: event, name: 'Build Guild', owner: true, participant: true, lifecycle: 'ACTIVE' }]) })
  })
  await page.route('**/api/v1/manage/servers/*?*', route => {
    const url = new URL(route.request().url())
    const section = url.pathname.split('/').at(-1)!
    calls.push(section)
    expect(url.searchParams.get('principalId')).toBe(first)
    expect(url.searchParams.get('limit')).toBe('5')
    const base = { id: event, serverId, serverName: 'Survival East', principalId: first }
    return route.fulfill({ json: window([section === 'entitlements' ? { ...base, effectiveUntil: null } : { ...base, state: 'LIFTED', at: gameTime, expiresAt: null }]) })
  })
  await page.route('**/api/v1/admin/visitor-assignments?*', route => {
    calls.push('grants')
    expect(new URL(route.request().url()).searchParams.get('principalId')).toBe(first)
    return route.fulfill({ json: window([]) })
  })
  await page.route('**/api/v1/admin/audit/events?*', route => {
    calls.push('audit')
    const q = new URL(route.request().url()).searchParams
    expect(q.get('targetKind')).toBe('MEMBER')
    expect(q.get('targetId')).toBe(first)
    expect(q.has('actorId')).toBe(false)
    expect(q.has('fromAt') && q.has('untilAt')).toBe(true)
    return route.fulfill({ json: q.has('cursor') ? window([{ id: event, action: 'PLATFORM_SUSPEND', occurredAt: gameTime, outcome: 'SUCCEEDED', target: { kind: 'MEMBER', id: first }, actorId: 'PRIVATE_ACTOR' }]) : window([], 'audit_window') })
  })
  await page.emulateMedia({ reducedMotion: 'reduce' }); await page.setViewportSize({ width: 375, height: 812 })
  await page.goto(`/admin/members?principalId=${first}`)
  await expect(page).toHaveURL(new RegExp(`/admin/members/${first}$`))
  await expect(page.getByRole('heading', { name: 'North Builder' })).toBeVisible()
  expect(calls).toEqual([first])
  await page.getByRole('link', { name: '游戏账号' }).click()
  await expect(page.getByText('KnownGame')).toBeVisible()
  expect(calls).not.toContain('connections')
  await page.getByRole('button', { name: '已确认连接记录' }).click()
  await expect(page.getByText('不表示仍在线', { exact: false })).toBeVisible()
  await expect(page.getByText(/PRIVATE_NETWORK|UNAPPROVED_GAME_ID/)).toHaveCount(0)
  await page.getByRole('link', { name: '服务器资格' }).click()
  await expect(page.getByRole('link', { name: 'Survival East' })).toHaveAttribute('href', `/manage/server-entitlements?principalId=${first}&serverId=${serverId}`)
  expect(calls).not.toContain('applications')
  await page.getByRole('link', { name: '处罚记录' }).click()
  await expect(page.getByRole('link', { name: 'Survival East' })).toHaveAttribute('href', `/manage/server-moderation?principalId=${first}&serverId=${serverId}&tab=bans`)
  await page.getByRole('link', { name: '项目与作品' }).click()
  await expect(page.getByRole('link', { name: 'Build Guild' })).toBeVisible()
  expect(calls).not.toContain('works')
  await page.getByRole('link', { name: '权限与授权' }).click()
  await expect(page.getByText('没有可读取的访客授权记录。')).toBeVisible()
  await page.getByRole('link', { name: '治理记录' }).click()
  expect(calls).not.toContain('audit')
  await expect(page.getByRole('link', { name: /筛选此人的在线审计/ })).toHaveAttribute('href', `/admin/audit?targetKind=MEMBER&targetId=${first}`)
  await page.getByRole('button', { name: '明确查询记录' }).click()
  await expect(page.getByText('本次扫描未返回可显示记录；还有后续窗口。')).toBeVisible()
  await page.getByRole('button', { name: '读取下一页' }).click()
  await expect(page.getByText('暂停平台访问', { exact: true })).toBeVisible()
  await expect(page.getByText('PRIVATE_ACTOR')).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('managed-member-audit-mobile.png'), fullPage: true })
})

test('changing person clears a prior contact disclosure and rejects a mismatched exact response', async ({ page }) => {
  await authenticated(page)
  let reads = 0
  await page.route('**/api/v1/admin/people?*', route => route.fulfill({ json: window([north, south]) }))
  await page.route(`**/api/v1/admin/people/${first}`, route => route.fulfill({ json: summary(north) }))
  await page.route(`**/api/v1/admin/people/${second}`, route => route.fulfill({ json: summary(north) }))
  await page.route(`**/api/v1/admin/members/${first}/contact`, route => {
    reads++
    expect(route.request().headers()['x-csrf-token']).toContain('fixture-proof')
    expect(route.request().postDataJSON()).toEqual({ reason: '约定联系', confirmed: true })
    return route.fulfill({ json: { data: { principalId: first, qq: '123456789' } } })
  })
  await page.goto(`/admin/members/${first}`)
  await expect(page.getByRole('heading', { name: 'North Builder' })).toBeVisible()
  expect(reads).toBe(0)
  await page.getByRole('button', { name: '成员联络的受控查阅' }).click()
  await page.getByLabel('联络理由').fill('约定联系')
  await page.getByRole('checkbox', { name: /确认仅为上述成员联络/ }).check()
  await page.getByRole('button', { name: '明确查阅 QQ' }).click()
  await expect(page.getByText('成员 QQ：123456789')).toBeVisible()
  await page.getByRole('link', { name: '返回人员列表' }).click()
  await page.getByRole('link', { name: '管理详情 South Builder' }).click()
  await expect(page.getByRole('alert')).toContainText('暂时无法确认该人员的治理资料')
  await expect(page.getByText(/123456789|North Builder/)).toHaveCount(0)
  expect(reads).toBe(1)
})

test('a regular member visiting a direct management URL cannot request any target projection', async ({ page }) => {
  await authenticated(page, false)
  let requests = 0
  await page.route('**/api/v1/admin/people/**', route => { requests++; return route.abort() })
  await page.goto(`/admin/members/${first}?tab=games`)
  await expect(page.getByRole('heading', { name: '此页面需要平台管理员权限' })).toBeVisible()
  await expect(page.getByRole('navigation', { name: '成员详情标签' })).toHaveCount(0)
  expect(requests).toBe(0)
})
