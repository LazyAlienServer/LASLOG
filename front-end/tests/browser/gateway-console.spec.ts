import { expect, test } from '@playwright/test'
import type { Page, Route } from '@playwright/test'
import { authorizationStamp } from '../fixtures/authorization'
import { managedFixture, principalId, serverFixture, serverId } from '../fixtures/servers'

const gateway = '019a0000-0000-7000-8000-000000000001'
const second = '019a0000-0000-7000-8000-000000000002'
const connection = '019a0000-0000-7000-8000-000000000004'
const prior = '019a0000-0000-7000-8000-000000000003'
const operation = '019a0000-0000-7000-8000-000000000005'
const at = '2026-12-23T10:00:00Z'
const endedAt = '2026-12-23T12:00:00Z'
const ownPath = '**/api/v1/me/minecraft/connections'
const gatewayPath = `**/api/v1/platform/gateways/${gateway}/minecraft/connections`
const serverPath = `**/api/v1/servers/${serverId}/connections`
const detailPath = `**/api/v1/admin/gateways/${gateway}`
const executionPath = `${detailPath}/execution`
const summary = { gatewayId: gateway, name: 'Proxy A', state: 'ACTIVE', revision: '0', serverIds: [serverId] }
const endpoint = { endpointId: second, serverName: 'survival', address: '127.0.0.1', port: 25566, present: true, revision: '7', serverId }
const row = { connectionId: connection, mode: 'OFFLINE', minecraftUuid: prior, exactName: 'FixturePlayer', state: 'IDENTITY_CONFIRMED', stateVersion: '4', createdAt: at, confirmedAt: at, expiresAt: '2026-12-23T10:01:00Z', endedAt: null, physicalState: 'UNKNOWN', physicalClosedAt: null }
const pending = { state: 'ENFORCEMENT_PENDING', pendingCommands: '1', appliedCommands: '0' }
const applied = { state: 'APPLIED', pendingCommands: '0', appliedCommands: '1' }
const scoped = { key: 'server.session.end', source: 'SCOPED_ASSIGNMENT', scopeType: 'SERVER', path: 'SERVER_ADMIN', remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_SPECIFIC_PASSWORD', 'SPECIFIC_REASON', 'CONFIRMATION_VERSION_AUDIT', 'EXACT_NATIVE_ARRIVAL_CLAIM'] }
const investigate = { key: 'platform.minecraft_source.investigate', source: 'SYSTEM_ROLE', scopeType: 'PLATFORM', path: 'PLATFORM_ADMIN', remainingChecks: ['CURRENT_STATE_ON_EXECUTION', 'OPERATION_SPECIFIC_PASSWORD', 'SPECIFIC_REASON', 'EXPLICIT_CONFIRMATION', 'REQUIRED_SUCCESS_AND_DENIAL_AUDIT', 'EXACT_RETAINED_EVIDENCE'] }

function data(route: Route, value: unknown) {
  return route.fulfill({ json: { data: value } })
}

async function enter(page: Page, administrator = true, capability?: typeof scoped, ownerAvailable = true) {
  await page.route('**/api/auth/session', route => route.fulfill({ json: { authenticated: true, user: { sub: principalId, username: 'Fixture' } } }))
  await page.route('**/api/auth/recent-password', route => route.fulfill({ json: { recent: false, authTime: null, expiresAt: null } }))
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'fixture-proof-123456789012345678901234567890' } }))
  const entry = { relationship: 'MEMBER', principalId, administrator, revision: '0', initialization: { state: 'READY', missing: [] } }
  await page.route('**/api/v1/entry-state', route => data(route, entry))
  await page.route('**/api/v1/overview/home*', route => data(route, { entry, sections: { MANAGEMENT: { status: 'DATA', items: [{ id: principalId, title: administrator ? 'PLATFORM' : 'SERVER' }] } } }))
  await page.route('**/api/v1/servers', route => data(route, managedFixture(administrator)))
  await page.route(`**/api/v1/servers/${serverId}`, route => route.fulfill({ json: serverFixture(), headers: { ETag: '"v0"' } }))
  await page.route(`**/api/v1/servers/${serverId}/administrators`, route => data(route, []))
  if (capability) await page.route('**/api/v1/authorization/capabilities', route => data(route, {
    ...authorizationStamp,
    capabilities: [{ ...capability, ownerAvailable, implemented: true, visitorGrantable: false, delegable: false, requiredCapabilities: [] }],
  }))
}

async function fixtures(page: Page) {
  await page.route('**/api/v1/admin/gateways', route => data(route, [summary, { ...summary, gatewayId: second, name: 'Proxy B', serverIds: [] }]))
  await page.route(detailPath, route => route.fulfill({ json: { ...summary, credentialGeneration: '1' }, headers: { ETag: '"v0"' } }))
  await page.route(`${detailPath}/endpoints`, route => data(route, { endpoints: [endpoint] }))
}

async function gatewayDetail(page: Page) {
  await page.goto('/admin/gateways')
  await page.getByRole('button', { name: '读取网关列表' }).click()
  await page.getByRole('button', { name: '检查 Proxy A' }).click()
}

async function serverDetail(page: Page) {
  await page.goto('/manage/servers')
  await page.getByRole('button', { name: '读取服务器管理列表' }).click()
  await page.getByLabel('选择受管服务器').selectOption(serverId)
  await page.getByRole('button', { name: '明确读取服务器详情' }).click()
  await expect(page.getByText('已保存名称：Managed')).toBeVisible()
}

async function bindEndpoint(page: Page) {
  await page.getByRole('button', { name: '端点管理', exact: true }).click()
  await page.getByRole('button', { name: '读取端点与可绑定服务器' }).click()
  await page.getByLabel('连接端点', { exact: true }).selectOption('survival')
  await page.getByLabel('绑定业务服务器', { exact: true }).selectOption('')
  await page.getByLabel('端点绑定原因').fill('maintenance')
  await page.getByRole('checkbox', { name: /确认将已检查的端点/ }).check()
  await page.getByRole('button', { name: '明确提交端点绑定' }).click()
  await expect(page.getByText(/游戏执行待确认/)).toBeVisible()
}

async function tick(page: Page, ms: number, path: string) {
  const response = page.waitForResponse(path)
  await page.clock.fastForward(ms)
  await (await response).finished()
}

const executionButton = (page: Page) => page.getByRole('button', { name: '读取此范围的游戏执行状态' })

test('pending scope reads wait three seconds, do not overlap, and stop on confirmation', async ({ page }) => {
  await page.clock.install()
  await enter(page)
  await fixtures(page)
  let writes = 0
  let reads = 0
  const held = Promise.withResolvers<undefined>()
  await page.route(`${detailPath}/endpoints/survival/binding`, route => {
    writes++
    return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: { ...endpoint, revision: '8', serverId: null } } })
  })
  await page.route(executionPath, async (route) => {
    expect(route.request().method()).toBe('GET')
    expect(route.request().postData()).toBeNull()
    if (++reads === 1) {
      await held.promise
      return data(route, pending)
    }
    return data(route, applied)
  })
  await gatewayDetail(page)
  await page.clock.fastForward(10_000)
  expect(reads).toBe(0)
  await bindEndpoint(page)
  await page.clock.fastForward(2_500)
  expect(reads).toBe(0)
  const started = page.waitForRequest(executionPath)
  await page.clock.fastForward(600)
  await started
  try {
    await page.clock.fastForward(6_000)
    expect(reads).toBe(1)
  } finally {
    held.resolve(undefined)
  }
  await expect(page.getByText(/待执行 1/)).toBeVisible()
  await tick(page, 3_100, executionPath)
  await expect(page.getByText(/此范围已记录的游戏执行指令均有回执/)).toBeVisible()
  await page.clock.fastForward(35_000)
  expect([reads, writes]).toEqual([2, 1])
})

test('gateway pending status times out in flight, remains manually readable, and does not resubmit', async ({ page }) => {
  await page.clock.install()
  await enter(page)
  await fixtures(page)
  let reads = 0
  let writes = 0
  const held = Promise.withResolvers<undefined>()
  await page.route(`${detailPath}/endpoints/survival/binding`, route => {
    writes++
    return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: endpoint } })
  })
  await page.route(executionPath, async (route) => {
    if (++reads === 1) await held.promise
    return data(route, pending)
  })
  await gatewayDetail(page)
  await bindEndpoint(page)
  const starting = page.waitForRequest(executionPath)
  await page.clock.fastForward(3_100)
  await starting
  const cancelled = page.waitForEvent('requestfailed', req => req.url().endsWith('/execution'))
  try {
    await page.clock.fastForward(27_100)
    await cancelled
  } finally {
    held.resolve(undefined)
  }
  await expect(executionButton(page)).toBeEnabled()
  await expect(page.getByText(/待执行时每 3 秒检查/)).toHaveCount(0)
  await executionButton(page).click()
  await expect(page.getByText(/待执行 1/)).toBeVisible()
  await page.clock.fastForward(30_000)
  expect([reads, writes]).toEqual([2, 1])
})

for (const interruption of ['hidden', 'tab', 'route', 'denial'] as const) {
  test(`gateway auto-check stops on ${interruption}`, async ({ page }) => {
    await page.clock.install()
    await enter(page)
    await fixtures(page)
    let reads = 0
    let writes = 0
    await page.route(`${detailPath}/endpoints/survival/binding`, route => {
      writes++
      return route.fulfill({ status: 202, headers: { 'X-Game-Execution': 'ENFORCEMENT_PENDING' }, json: { data: endpoint } })
    })
    await page.route(executionPath, (route) => {
      reads++
      return route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
    })
    await gatewayDetail(page)
    await bindEndpoint(page)
    if (interruption === 'hidden') {
      await page.evaluate(() => {
        Object.defineProperty(document, 'visibilityState', { configurable: true, value: 'hidden' })
        document.dispatchEvent(new Event('visibilitychange'))
      })
    } else if (interruption === 'tab') await page.getByRole('button', { name: '概览', exact: true }).click()
    else if (interruption === 'route') await page.getByRole('link', { name: '返回工作台', exact: true }).click()
    else {
      await tick(page, 3_100, executionPath)
      await expect(page.getByText(/游戏执行状态暂时无法确认/)).toBeVisible()
    }
    await page.clock.fastForward(10_000)
    expect([reads, writes]).toEqual([interruption === 'denial' ? 1 : 0, 1])
  })
}

test('credential tab preserves versioned rotation and discards the one-time secret on leaving it', async ({ page }) => {
  await enter(page)
  await fixtures(page)
  const token = `${gateway}.${'b'.repeat(43)}`
  let rotations = 0
  await page.route(`${detailPath}/credentials/rotate`, (route) => {
    rotations++
    expect(route.request().headers()['if-match']).toBe('"v0"')
    expect(route.request().postDataJSON()).toEqual({ confirmed: true, reason: 'credential rotation' })
    return data(route, { gatewayId: gateway, revision: '1', credentialGeneration: '2', repeated: false, credential: token })
  })
  await gatewayDetail(page)
  await page.getByRole('button', { name: '凭据与安全', exact: true }).click()
  await page.getByRole('button', { name: '读取当前凭据详情' }).click()
  await page.getByLabel('凭据操作原因').fill('credential rotation')
  await page.getByRole('checkbox', { name: /确认轮换已检查版本/ }).check()
  await page.getByRole('button', { name: '明确轮换凭据' }).click()
  await expect(page.getByText(token, { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '概览', exact: true }).click()
  await page.getByRole('button', { name: '凭据与安全', exact: true }).click()
  await expect(page.getByText(token, { exact: true })).toHaveCount(0)
  expect(await page.evaluate(() => [localStorage.length, sessionStorage.length])).toEqual([0, 0])
  expect(rotations).toBe(1)
})

test('platform console uses retained record states, audited full source, and real onboarding facts', async ({ page }, testInfo) => {
  await page.clock.install({ time: new Date('2026-12-24T11:00:00Z') })
  await enter(page, true, investigate)
  await fixtures(page)
  let sourceQueries = 0
  let disconnects = 0
  await page.route(`${gatewayPath}?*`, route => data(route, { items: [{ ...row, gatewayId: gateway }, { ...row, connectionId: prior, exactName: 'FormerPlayer', gatewayId: gateway, state: 'ENDED', endedAt }], nextCursor: null }))
  await page.route(`${gatewayPath}/${connection}`, route => data(route, { ...row, gatewayId: gateway }))
  await page.route(`${gatewayPath}/${connection}/end`, (route) => {
    disconnects++
    expect(route.request().postDataJSON()).toEqual({ expectedRevision: '4', confirmed: true, reason: 'exact target' })
    expect(route.request().headers()['idempotency-key']).toMatch(/^[a-f0-9-]{36}$/)
    return route.fulfill({ headers: { 'X-Game-Execution': 'APPLIED' }, json: { data: { operationRef: operation, gatewayId: gateway, connectionId: connection, state: 'ENDED', revision: '5', endedAt, repeated: false } } })
  })
  await page.route(`**/api/v1/platform/minecraft/connections/${connection}/source-investigations`, (route) => {
    sourceQueries++
    expect(route.request().postDataJSON()).toEqual({ reason: 'incident 17', confirmed: true })
    return sourceQueries === 1 ? route.fulfill({ status: 403, json: { error: { code: 'RECENT_AUTHENTICATION_REQUIRED' } } })
      : data(route, { address: '192.0.2.94', provenance: 'TRUSTED_PROXY', ageAnchor: at, expiresAt: '2027-01-22T10:00:00Z' })
  })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await gatewayDetail(page)
  await expect(page.getByText(/网页无法确认是否已安全保存/)).toBeVisible()
  await expect(page.getByText(/尚未核对绑定/)).toBeVisible()
  await page.getByRole('button', { name: '读取当前网关详情与端点' }).click()
  await expect(page.getByText(/1 个端点有业务绑定/)).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('gateway-onboarding-mobile.png'), fullPage: true })
  await page.getByRole('button', { name: '游戏连接', exact: true }).click()
  await page.getByRole('button', { name: '读取所选网关连接记录' }).click()
  await page.getByLabel('按本页记录状态筛选').selectOption('ENDED')
  await expect(page.getByRole('heading', { name: 'FormerPlayer · OFFLINE' })).toBeVisible()
  await expect(page.getByRole('heading', { name: 'FixturePlayer · OFFLINE' })).toHaveCount(0)
  await page.getByLabel('按本页记录状态筛选').selectOption('IDENTITY_CONFIRMED')
  await page.getByRole('button', { name: `明确读取连接详情 ${connection}` }).click()
  await expect(page.getByText(/不能据领域ENDED或未见关闭记录判断在线／离线/)).toBeVisible()
  await expect(page.getByRole('button', { name: '读取脱敏网络来源' })).toHaveCount(0)
  const run = page.getByRole('button', { name: '提交来源调查' })
  await expect(run).toBeDisabled()
  expect(sourceQueries).toBe(0)
  for (let i = 0; i < 2; i++) {
    await page.getByLabel('本次调查原因').fill('incident 17')
    await page.getByRole('checkbox', { name: '确认调查这条连接并记录审计' }).check()
    await run.click()
    if (!i) await expect(page.getByText(/调查前须在同次登录中完成近期密码认证/)).toBeVisible()
  }
  await expect(page.getByText(/192\.0\.2\.94/)).toBeVisible()
  await page.getByRole('button', { name: '清除本次来源显示' }).click()
  await expect(page.getByText(/192\.0\.2\.94/)).toHaveCount(0)
  await page.getByRole('button', { name: '检查结束这条连接' }).click()
  await page.getByLabel('本次断开原因').fill('exact target')
  await page.getByRole('checkbox', { name: '确认结束这条 Minecraft 连接' }).check()
  await page.getByRole('button', { name: '明确提交断开请求' }).click()
  await expect(page.getByText(/LAS LOG 已记录连接结束/)).toBeVisible()
  await expect(page.getByText('物理关闭证据：尚未确认。')).toBeVisible()
  expect([sourceQueries, disconnects]).toEqual([2, 1])
  expect(await page.evaluate(() => [localStorage.length, sessionStorage.length, document.documentElement.scrollWidth])).toEqual([0, 0, 375])
})

test('own END requires no password and looks up an ambiguous result without submitting again', async ({ page }) => {
  await enter(page, false)
  let writes = 0
  let read = 0
  let commandKey = ''
  await page.route(`${ownPath}?*`, route => data(route, { items: [row], nextCursor: null }))
  await page.route(`${ownPath}/${connection}`, route => data(route, row))
  await page.route(`${ownPath}/${connection}/end`, (route) => {
    writes++
    commandKey = route.request().headers()['idempotency-key']!
    expect(route.request().postDataJSON()).toEqual({ expectedRevision: '4', confirmed: true })
    return route.abort()
  })
  await page.route('**/api/v1/me/minecraft/connection-end-operations/by-key', (route) => {
    read++
    expect(route.request().method()).toBe('GET')
    expect(route.request().headers()['idempotency-key']).toBe(commandKey)
    return data(route, { operationRef: operation, connectionId: connection, state: 'ENDED', revision: '5', endedAt, execution: applied, physical: { state: 'UNKNOWN' } })
  })
  await page.goto('/me/security')
  await page.getByRole('button', { name: '读取本人Minecraft连接记录' }).click()
  await page.getByRole('button', { name: `明确读取连接详情 ${connection}` }).click()
  await expect(page.getByRole('heading', { name: /网络来源/ })).toHaveCount(0)
  await page.getByRole('button', { name: '检查结束这条连接' }).click()
  await expect(page.getByLabel('本次断开原因')).toHaveCount(0)
  await page.getByRole('checkbox', { name: '确认结束这条 Minecraft 连接' }).check()
  await page.getByRole('button', { name: '明确提交断开请求' }).click()
  await page.getByRole('button', { name: '查询本次提交结果' }).click()
  await expect(page.getByText(/LAS LOG 已记录连接结束/)).toBeVisible()
  await expect(page.getByText('物理关闭证据：尚未确认。')).toBeVisible()
  expect([writes, read]).toEqual([1, 1])
})

for (const enabled of [false, true]) {
  test(`scoped manager receives only masked source and respects conditional END ${enabled ? 'owner' : 'feature gate'}`, async ({ page }, testInfo) => {
    await page.clock.install({ time: new Date('2026-12-24T11:00:00Z') })
    await enter(page, false, scoped, enabled)
    const related = { ...row, serverId, lastAllowedAt: at }
    let actions = 0
    let inspections = 0
    await page.route(`${serverPath}?*`, route => data(route, { items: [related], nextCursor: null }))
    await page.route(`${serverPath}/${connection}`, route => data(route, related))
    await page.route(`${serverPath}/${connection}/source`, route => data(route, { source: '192.0.2.0/24', address: '192.0.2.94', provenance: 'TRUSTED_PROXY', ageAnchor: at, expiresAt: '2027-03-23T10:00:00Z' }))
    await page.route(`${serverPath}/${connection}/end-inspection`, (route) => {
      inspections++
      return data(route, { connectionId: connection, serverId, stateVersion: '4', inspectionRef: 'opaque_exact_scope' })
    })
    await page.route(`${serverPath}/${connection}/end`, (route) => {
      actions++
      expect(route.request().postDataJSON()).toEqual({ expectedRevision: '4', confirmed: true, reason: 'for this server', inspectionRef: 'opaque_exact_scope' })
      return data(route, { operationRef: operation, connectionId: connection, serverId, state: 'PENDING', outcome: null, physicalState: 'UNKNOWN', repeated: false })
    })
    await page.route(`**/api/v1/servers/${serverId}/connection-end-operations/${operation}`, route => data(route, { operationRef: operation, connectionId: connection, serverId, state: 'NO_ACTION', outcome: 'OTHER', physicalState: 'UNKNOWN', repeated: false }))
    const leaked: string[] = []
    page.on('request', (request) => { if (/\/gateways|gateway-bindings|source-investigations/.test(request.url())) leaked.push(request.url()) })
    await serverDetail(page)
    await expect(page.getByRole('link', { name: '前往此服务器的网关清单' })).toHaveCount(0)
    await expect(page.getByRole('button', { name: '读取此服务器的网关绑定' })).toHaveCount(0)
    await page.getByRole('button', { name: '连接记录', exact: true }).click()
    await page.getByRole('button', { name: '读取所选服务器连接记录' }).click()
    await page.getByRole('button', { name: `明确读取连接详情 ${connection}` }).click()
    await page.getByRole('button', { name: '读取脱敏网络来源' }).click()
    await expect(page.getByText(/192\.0\.2\.0\/24/)).toBeVisible()
    await expect(page.getByText(/192\.0\.2\.94/)).toHaveCount(0)
    await expect(page.getByRole('button', { name: '提交来源调查' })).toHaveCount(0)
    const prepare = page.getByRole('button', { name: '检查结束这条连接' })
    if (enabled) {
      await prepare.click()
      await page.getByLabel('本次断开原因').fill('for this server')
      await page.getByRole('checkbox', { name: '确认结束这条 Minecraft 连接' }).check()
      await page.getByRole('button', { name: '明确提交断开请求' }).click()
      await page.getByRole('button', { name: '读取本次断开的执行状态' }).click()
      await expect(page.getByText(/本服条件操作没有执行断开/)).toBeVisible()
      await expect(page.getByText('物理关闭证据：尚未确认。')).toBeVisible()
      await page.screenshot({ path: testInfo.outputPath('scoped-end-no-action.png'), fullPage: true })
    } else await expect(prepare).toHaveCount(0)
    expect(leaked).toEqual([])
    expect([actions, inspections]).toEqual(enabled ? [1, 1] : [0, 0])
  })
}

test('platform reads one exact binding summary and deep-links without endpoint fan-out', async ({ page }, testInfo) => {
  await enter(page)
  await fixtures(page)
  const reversePath = `/api/v1/admin/servers/${serverId}/gateway-bindings`
  const reads: string[] = []
  let denied = false
  await page.route(`**${reversePath}`, route => denied
    ? route.fulfill({ status: 403, json: { error: { code: 'ACCESS_DENIED' } } })
    : data(route, { serverId, hasMore: false, items: [
      { gatewayId: gateway, gatewayName: 'Proxy A', endpointName: 'survival', present: true, revision: '7', address: '192.0.2.84' },
      { gatewayId: second, gatewayName: 'Proxy B', endpointName: 'legacy', present: false, revision: '19' },
    ] }))
  page.on('request', (request) => {
    const path = new URL(request.url()).pathname
    if (path.includes('/admin/gateways') || path.endsWith('/gateway-bindings')) reads.push(path)
  })
  await page.setViewportSize({ width: 375, height: 812 })
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await serverDetail(page)
  expect(reads).toEqual([])
  const read = page.getByRole('button', { name: '读取此服务器的网关绑定' })
  await read.click()
  const summary = page.getByRole('link', { name: 'Proxy A · survival' })
  await expect(summary).toBeVisible()
  await expect(page.getByText('已绑定 · 未上报存在 · 端点版本 19')).toBeVisible()
  await expect(page.getByText(/192\.0\.2\.84/)).toHaveCount(0)
  expect(reads).toEqual([reversePath])
  await summary.scrollIntoViewIfNeeded()
  await page.screenshot({ path: testInfo.outputPath('server-gateway-bindings-mobile.png') })
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(375)
  denied = true
  await read.click()
  await expect(page.getByText(/无法确认此服务器的网关绑定/)).toBeVisible()
  await expect(summary).toHaveCount(0)
  denied = false
  await read.click()
  await summary.click()
  await expect(page.getByRole('heading', { name: 'Proxy A · 网关详情' })).toBeVisible()
  await expect(page.getByRole('button', { name: '端点管理', exact: true })).toHaveAttribute('aria-pressed', 'true')
  expect(reads).toEqual([reversePath, reversePath, reversePath, `/api/v1/admin/gateways/${gateway}`])
  await page.getByRole('button', { name: '读取端点与可绑定服务器' }).click()
  await expect(page.getByLabel('连接端点', { exact: true })).toHaveValue('survival')
  await expect(page.getByRole('button', { name: '明确提交端点绑定' })).toBeDisabled()
})

test('platform settings link filters the permitted gateway inventory without endpoint fan-out', async ({ page }) => {
  await enter(page)
  await fixtures(page)
  const reads: string[] = []
  page.on('request', (request) => { if (request.url().includes('/api/v1/admin/gateways')) reads.push(new URL(request.url()).pathname) })
  await serverDetail(page)
  await page.getByRole('link', { name: '前往此服务器的网关清单' }).click()
  await expect(page.getByLabel(/只查看已登记范围/)).toBeChecked()
  expect(reads).toEqual([])
  await page.getByRole('button', { name: '读取网关列表' }).click()
  await expect(page.getByRole('button', { name: '检查 Proxy A' })).toBeVisible()
  await expect(page.getByRole('button', { name: '检查 Proxy B' })).toHaveCount(0)
  expect(reads).toEqual(['/api/v1/admin/gateways'])
})
