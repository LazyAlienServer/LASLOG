import { createHash } from 'node:crypto'
import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'
import { browserLoginFixture, holdReply } from '../fixtures/browser-login'
import { principalId, serverId } from '../fixtures/servers'

const after = '2027-06-15T10:00:00.123456Z'
const theme = (page: Page) => page.getByRole('combobox', { name: '外观主题' })
const root = (page: Page) => page.locator('html')
const fits = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)

async function identity(page: Page, administrator = false) {
  const login = await browserLoginFixture(page)
  const entry = { relationship: 'MEMBER', principalId, administrator, revision: '0', initialization: { state: 'READY', missing: [] } }
  await page.route('**/api/v1/entry-state', route => route.fulfill({ json: { data: entry } }))
  const empty = { status: 'EMPTY', items: [] }
  const row = (title: string, detail: string | null = null, id = serverId) => ({ status: 'DATA', items: [{ id, title, detail, at: after }] })
  const sections = {
    PROFILE: row('林间工坊', 'guild-builder', principalId),
    IDENTITIES: { status: 'DATA', items: [{ id: serverId, title: 'PREMIUM', gameName: 'GuildBuilder', defaultDisplay: true }] },
    SERVERS: row('琉璃生存服', 'OPEN'), PROJECTS: row('主城扩建', 'ACTIVE'), WORKS: row('港口工程记录', 'PUBLISHED'),
    ANNOUNCEMENTS: row('本周建设计划', 'NORMAL'), MANAGEMENT: administrator ? row('PLATFORM', null, principalId) : empty,
  }
  const groups = ['PROJECT_INVITATION', 'OWNER_PROPOSAL', 'WORK_CREDIT', 'BUNDLE_CONSENT', 'ANNOUNCEMENT_ACK', 'POLL_VOTE']
    .map(kind => ({ kind, ...empty, nextCursor: null }))
  await page.route('**/api/v1/overview/home*', (route) => {
    const requested = new URL(route.request().url()).searchParams.get('sections')
    const actions = requested?.split(',').includes('ACTIONS') ? {
      business: { principalId, groups },
      taskStatus: 'DATA',
      tasks: {
        total: 1, dueSoon: 0, overdue: 0,
        items: [{ projectId: serverId, taskId: '019a0000-0000-7000-8000-000000000014', title: '核对工坊材料',
          projectName: '主城扩建', state: 'IN_PROGRESS', deadline: null, bucket: 'UNDATED_IN_PROGRESS', hasUnfinishedPrerequisite: false }],
      },
      checkedAt: after, validUntil: null,
    } : undefined
    return route.fulfill({ json: { data: { entry, sections: requested === 'ACTIONS' ? {} : sections, actions } } })
  })
  await page.route('**/api/v1/me/action-items?*', route => route.fulfill({ json: { data: { principalId, groups } } }))
  await page.route('**/api/v1/me/notifications/unread-count', route => route.fulfill({ headers: { 'X-Inbox-Login': login.reference }, json: { data: '3' } }))
  await page.route('**/api/v1/minecraft/activity/overview?*', route => route.fulfill({ json: { data: {
    overall: { status: 'COMPLETE', count: 12, roleCount: 15, observedAt: after },
    servers: [{ serverId, name: '琉璃生存服', population: { status: 'COMPLETE', count: 4, observedAt: after } }],
  } } }))
}

test.use({ locale: 'en-US', timezoneId: 'Asia/Shanghai' })

test('appearance follows the device, persists only an override and applies before the app under CSP', async ({ page }, testInfo) => {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: false, user: null } }))
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.emulateMedia({ colorScheme: 'light' })
  await page.goto('/')
  await expect(page.getByRole('link', { name: '探索 LAS LOG' })).toBeVisible()
  await expect(root(page)).toHaveCSS('background-color', 'rgb(244, 245, 250)')
  await expect(theme(page)).toHaveValue('system')
  await page.screenshot({ path: testInfo.outputPath('portal-desktop-light.png') })
  await page.emulateMedia({ colorScheme: 'dark' })
  await expect(root(page)).toHaveCSS('background-color', 'rgb(27, 24, 40)')
  await theme(page).selectOption('light')
  await expect(root(page)).toHaveCSS('background-color', 'rgb(244, 245, 250)')
  await theme(page).selectOption('dark')
  await page.emulateMedia({ colorScheme: 'light' })
  await expect(root(page)).toHaveCSS('background-color', 'rgb(27, 24, 40)')
  expect(await page.evaluate(() => ({ local: { ...localStorage }, session: { ...sessionStorage } }))).toEqual({ local: { 'laslog-theme': 'dark' }, session: {} })

  // Allow Nuxt's existing exact runtime and import-map blocks, but no unsafe-inline.
  // Pausing the application entirely ensures the saved color does not rely on Vue mounting.
  await page.route('**/_nuxt/*.js', route => route.abort())
  await page.route('**/login', async route => {
    const response = await route.fetch()
    const html = await response.text()
    const hashes = [...html.matchAll(/<script(?: type="importmap")?>([^<]+)<\/script>/g)]
      .filter(([, script]) => script!.startsWith('{"imports"') || script!.startsWith('window.__NUXT__='))
      .map(([, script]) => `'sha256-${createHash('sha256').update(script!).digest('base64')}'`)
    await route.fulfill({ response, headers: { ...response.headers(), 'content-security-policy': `script-src 'self' ${hashes.join(' ')}; object-src 'none'; base-uri 'self'` } })
  })
  await page.goto('/login')
  await expect(theme(page)).toHaveCount(0)
  await expect(root(page)).toHaveCSS('background-color', 'rgb(27, 24, 40)')
  await page.unroute('**/login')
  await page.unroute('**/_nuxt/*.js')
  await page.reload()
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toHaveAttribute('href', '/api/auth/login?returnTo=%2Fworkspace&persist=true')
  await expect(theme(page)).toHaveValue('dark')
  await page.screenshot({ path: testInfo.outputPath('login-desktop-dark.png') })
  await theme(page).selectOption('system')
  await expect(root(page)).toHaveCSS('background-color', 'rgb(244, 245, 250)')
  expect(await page.evaluate(() => localStorage.length)).toBe(0)
})

test('the busy session check keeps a readable disabled control in light and dark on a phone', async ({ page }, testInfo) => {
  const response = holdReply()
  await page.route('**/api/auth/session', async route => {
    await response.wait
    await route.fulfill({ json: { authenticated: false, user: null } })
  })
  await page.setViewportSize({ width: 375, height: 812 })
  try {
    await page.goto('/login')
    const check = page.getByRole('button', { name: '重新检查' })
    await expect(check).toBeDisabled()
    for (const mode of ['light', 'dark'] as const) {
      await theme(page).selectOption(mode)
      await expect(check).toHaveCSS('opacity', '1')
      await expect(check).toHaveCSS('color', mode === 'light' ? 'rgb(97, 96, 117)' : 'rgb(198, 189, 216)')
      await expect(check).toHaveCSS('background-color', mode === 'light' ? 'rgb(244, 241, 251)' : 'rgb(49, 41, 65)')
      expect(await fits(page)).toBe(true)
      await page.screenshot({ path: testInfo.outputPath(`login-checking-375-${mode}.png`), fullPage: true })
    }
  } finally { response.release() }
  await expect(page.getByRole('button', { name: '刷新会话' })).toBeEnabled()
})

test('storage denial leaves a usable theme selector and cannot interfere with the session guard', async ({ page }, testInfo) => {
  await page.addInitScript(() => Object.defineProperty(window, 'localStorage', { get() { throw new DOMException('Denied', 'SecurityError') } }))
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: false, user: null } }))
  await page.emulateMedia({ colorScheme: 'dark' })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.goto('/workspace')
  await expect(page).toHaveURL(/\/login\?returnTo=\/workspace$/)
  await expect(theme(page)).toHaveValue('system')
  await theme(page).selectOption('light')
  await expect(root(page)).toHaveCSS('background-color', 'rgb(244, 245, 250)')
  const refresh = page.getByRole('button', { name: '刷新会话' })
  await expect(refresh).toBeEnabled()
  await expect(refresh).toHaveCSS('color', 'rgb(73, 54, 170)')
  await expect(refresh).toHaveCSS('background-color', 'rgb(244, 241, 251)')
  await page.screenshot({ path: testInfo.outputPath('login-375-light.png'), fullPage: true })
  await page.reload()
  await expect(theme(page)).toHaveValue('system')
  await expect(root(page)).toHaveCSS('background-color', 'rgb(27, 24, 40)')
  await expect(page.getByRole('link', { name: '使用 SSO 登录' })).toBeVisible()
  await expect(refresh).toBeEnabled()
  await expect(refresh).toHaveCSS('color', 'rgb(222, 211, 255)')
  await expect(refresh).toHaveCSS('background-color', 'rgb(49, 41, 65)')
  await page.screenshot({ path: testInfo.outputPath('login-375-dark.png'), fullPage: true })
  expect(await fits(page)).toBe(true)
})

test('workspace stays compact across desktop and mobile; the dock never covers keyboard focus', async ({ page }, testInfo) => {
  await identity(page)
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce' })
  for (const [width, height] of [[1440, 900], [2560, 1000], [375, 812]] as const) {
    await page.setViewportSize({ width, height })
    await page.goto('/workspace')
    await expect(page.getByRole('heading', { name: '欢迎，林间工坊' })).toBeVisible()
    await expect(page.getByText('12 人 · 15 个角色')).toBeVisible()
    await expect(page.getByRole('link', { name: '港口工程记录' })).toBeVisible()
    await expect(page.getByRole('region', { name: '项目任务' }).getByRole('link', { name: '核对工坊材料' })).toBeVisible()
    await page.evaluate(() => document.fonts.ready)
    expect(await fits(page)).toBe(true)
    if (width > 1000) {
      const { width: headerWidth } = (await page.getByRole('banner').boundingBox())!
      expect(headerWidth).toBeCloseTo(Math.min(width * 0.87, 1920), 0)
      const tasks = await page.getByRole('heading', { name: '我的待办' }).locator('xpath=../..').boundingBox()
      const servers = await page.getByRole('heading', { name: '服务器', exact: true }).locator('xpath=../..').boundingBox()
      expect(servers!.y - (tasks!.y + tasks!.height)).toBeLessThanOrEqual(32)
      await expect(page.getByRole('button', { name: /本周建设计划/ })).toBeInViewport({ ratio: 1 })
    }
    if (width === 1440) await page.screenshot({ path: testInfo.outputPath('workspace-1440-fold.png') })
    await page.screenshot({ path: testInfo.outputPath(`workspace-${width}-light.png`), fullPage: true })
  }
  const skip = page.getByRole('link', { name: '跳到主要内容' })
  await expect(skip).toHaveCSS('clip-path', 'inset(50%)')
  await page.keyboard.press('Tab')
  await expect(skip).toBeFocused()
  await expect(skip).toHaveCSS('clip-path', 'none')
  await page.keyboard.press('Enter')
  await expect(page.getByRole('main')).toBeFocused()
  await page.setViewportSize({ width: 812, height: 375 })
  const dock = page.getByRole('navigation', { name: '主要导航' })
  await expect(dock).toHaveCSS('transition-duration', '0s')
  const last = page.getByRole('button', { name: '重新检查会话' })
  await last.focus()
  await expect(last).toBeInViewport({ ratio: 1 })
  await expect(last).toHaveCSS('outline-width', '3px')
  await expect(dock).not.toBeInViewport()
  await page.screenshot({ path: testInfo.outputPath('workspace-landscape-keyboard.png') })
  await page.keyboard.press('Tab')
  const home = dock.getByRole('link', { name: '工作台' })
  await expect(home).toBeFocused()
  await expect(home.getByText('工作台')).toHaveCSS('opacity', '1')
  await expect(dock).toBeInViewport({ ratio: 1 })
})

test('administrator keeps a separate sidebar, exact UTC and a reachable landscape form', async ({ page }, testInfo) => {
  await identity(page, true)
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce' })
  await page.setViewportSize({ width: 1440, height: 900 })
  const capabilities = [
    ['server.content.read', 'SERVER'], ['project.content.read', 'PROJECT'], ['work.read', 'WORK'],
    ['announcement.read', 'ANNOUNCEMENT'], ['poll.read', 'POLL'], ['poll.vote', 'POLL'], ['server.access.qualify', 'SERVER'],
  ]
  await page.route('**/api/v1/visitor-capabilities', route => route.fulfill({ json: { data: capabilities.map(([key, scopeType]) => ({ key, scopeType, ownerAvailable: true })) } }))
  await page.route('**/api/v1/admin/invitations', route => {
    expect(route.request().postDataJSON()).toEqual({
      kind: 'SCOPED_VISITOR', maxRedemptions: 1, lifetimeDays: 7,
      grants: [{ capability: 'poll.read', scopeId: serverId, expiresAt: null }], confirmed: true,
    })
    return route.fulfill({ json: { data: { invitationId: serverId, expiresAt: after, token: null, repeated: true } } })
  })
  await page.goto('/admin/invitations')
  const sidebar = page.getByRole('complementary', { name: '管理空间导航' })
  await expect(sidebar.getByRole('link', { name: '邀请管理' })).toHaveAttribute('aria-current', 'page')
  await expect(page.getByRole('navigation', { name: '主要导航' })).toHaveCount(0)
  await page.getByLabel('邀请身份').selectOption('BASIC_VISITOR')
  await page.getByRole('checkbox', { name: '附带指定资源的访客授权' }).check()
  await page.screenshot({ path: testInfo.outputPath('admin-desktop-light.png'), fullPage: true })

  await page.setViewportSize({ width: 812, height: 375 })
  await page.getByLabel('探索', { exact: true }).click()
  await theme(page).selectOption('dark')
  await page.keyboard.press('Escape')
  const system = sidebar.getByRole('button', { name: '系统管理' })
  await expect(system).toHaveAttribute('aria-expanded', 'false')
  await system.focus()
  await page.keyboard.press('Enter')
  await expect(system).toHaveAttribute('aria-expanded', 'true')
  await expect(sidebar.getByRole('link', { name: '审计与保留' })).toBeVisible()
  await page.getByRole('button', { name: '检查邀请可用能力' }).click()
  await page.getByLabel('快照能力 1').selectOption('poll.read')
  await page.getByLabel('快照资源引用 1').fill(serverId)
  await page.getByRole('checkbox', { name: /确认保存上述不可变授权快照/ }).focus()
  await page.keyboard.press('Space')
  await page.keyboard.press('Tab')
  const submit = page.getByRole('button', { name: '明确签发授权访客邀请' })
  await expect(submit).toBeFocused()
  await expect(submit).toBeInViewport({ ratio: 1 })
  await expect(submit).toHaveCSS('outline-color', 'rgb(227, 212, 255)')
  await page.screenshot({ path: testInfo.outputPath('admin-landscape-keyboard.png') })
  await page.keyboard.press('Enter')
  await expect(page.locator(`time[datetime="${after}"]`)).toHaveText(/2027年6月15日.*18:00:00\.123456/)
  await expect(page.getByText(`UTC ${after}`, { exact: false })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('admin-landscape-dark.png'), fullPage: true })
  await page.addStyleTag({ content: ':root { font-size: 24px; }' })
  expect(await fits(page)).toBe(true)
  await page.setViewportSize({ width: 375, height: 812 })
  expect(await fits(page)).toBe(true)
})

test('dark reader keeps Markdown links and code legible and the original timestamp precise', async ({ page }, testInfo) => {
  await identity(page)
  await page.emulateMedia({ colorScheme: 'dark' })
  await page.setViewportSize({ width: 1440, height: 900 })
  await page.route(`**/api/v1/works/${serverId}`, route => route.fulfill({ headers: { ETag: '"v2"' }, json: { data: {
    workId: serverId, owner: { type: 'PERSONAL', id: principalId }, state: 'PUBLISHED', everPublished: true, visibility: 'MEMBER_VISIBLE', visitorAdmission: false,
    coverFileId: null, version: '2', createdAt: after, updatedAt: after, title: '港口工程记录', summary: '整理港口建设与材料清单。',
    body: '## 施工日志\n\n初步完成南区码头。参考[仓储文档](https://example.org/notes)。\n\n> 下次工作重点：照明和通行。\n\n```text\nDock A · 192 blocks\n```',
  } } }))
  await page.route(`**/api/v1/works/${serverId}/authority`, route => route.fulfill({ json: { data: {
    readable: true, mutable: false, edit: false, publish: false, archive: false, visibilityManage: false, visitorAdmissionManage: false, attributionManage: false,
    draftDelete: false, deletionRequest: false, deletionCancel: false, owner: false, platformReview: false,
  } } }))
  await page.route(`**/api/v1/works/${serverId}/files?*`, route => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  await page.goto(`/works?work=${serverId}`)
  await expect(page.getByRole('heading', { name: '施工日志' })).toBeVisible()
  await expect(page.locator(`time[datetime="${after}"]`)).toHaveText(/18:00:00\.123456/)
  await expect(page.getByRole('link', { name: '仓储文档' })).toHaveCSS('text-decoration-line', 'underline')
  await expect(page.locator('.content-markdown pre')).not.toHaveCSS('background-color', 'rgb(255, 255, 255)')
  await expect(page.getByRole('button', { name: '编辑当前内容' })).toHaveCount(0)
  await page.screenshot({ path: testInfo.outputPath('reader-desktop-dark.png'), fullPage: true })
})

test('an ordinary form remains reachable past the mobile dock', async ({ page }, testInfo) => {
  await identity(page)
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce' })
  await page.route('**/api/v1/works?*', route => route.fulfill({ json: { data: { items: [], nextCursor: null } } }))
  await page.goto('/works')
  const dock = page.getByRole('navigation', { name: '主要导航' })
  await expect(dock).toBeInViewport()
  await page.getByRole('button', { name: '新建草稿', exact: true }).click()
  await page.getByLabel('标题（必填）').fill('新工程记录')
  await page.getByRole('textbox', { name: '正文' }).fill('准备材料和人员分工。')
  const confirm = page.getByRole('checkbox', { name: '确认按所选归属创建草稿' })
  await confirm.focus()
  await page.keyboard.press('Space')
  await expect(confirm).toBeChecked()
  await page.keyboard.press('Tab')
  const submit = page.getByRole('button', { name: '创建草稿', exact: true })
  await expect(submit).toBeFocused()
  await expect(submit).toBeInViewport({ ratio: 1 })
  await expect(dock).not.toBeInViewport()
  expect(await submit.evaluate(button => {
    const { x, y, width, height } = button.getBoundingClientRect()
    return button.contains(document.elementFromPoint(x + width / 2, y + height / 2))
  })).toBe(true)
  await page.screenshot({ path: testInfo.outputPath('work-form-375-keyboard.png') })
})
