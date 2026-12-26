import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { readFile, stat, writeFile } from 'node:fs/promises'
import { request as upstreamRequest } from 'node:http'
import { createServer } from 'node:https'
import { extname, resolve, sep } from 'node:path'
import { createInterface } from 'node:readline'
import { chromium, expect } from '../../front-end/node_modules/@playwright/test/index.mjs'

const env = process.env
const origin = new URL(env.LASLOG_HUMAN_PUBLIC_ORIGIN)
const backend = new URL(env.LASLOG_HUMAN_BACKEND_ORIGIN)
const root = resolve(env.LASLOG_HUMAN_STATIC_ROOT)
const fixtureKey = env.LASLOG_HUMAN_FIXTURE_KEY
assert.equal(origin.origin, 'https://127.0.0.1:18214')
assert.equal(backend.protocol, 'http:')
assert.equal(backend.hostname, '127.0.0.1')
const types = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon', '.woff2': 'font/woff2' }
const fixturePaths = new Set(['/__fixture/human/login', '/__fixture/human/metadata'])
const edge = createServer({ pfx: await readFile(env.LASLOG_HUMAN_EDGE_PFX), passphrase: env.LASLOG_HUMAN_EDGE_PASSPHRASE }, async (request, response) => {
  response.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin')
  response.setHeader('X-Content-Type-Options', 'nosniff')
  if (request.headers.host !== origin.host || !request.url?.startsWith('/') || request.url.startsWith('//')) {
    response.writeHead(421).end(); return
  }
  const url = new URL(request.url, origin)
  const fixture = fixturePaths.has(url.pathname)
  if (fixture && request.headers['x-laslog-human-fixture'] !== fixtureKey) {
    response.writeHead(403).end(); return
  }
  if (fixture || url.pathname.startsWith('/api/') || url.pathname === '/logged-out'
    || ['/oauth2/authorization/', '/login/oauth2/', '/internal/oidc/'].some(path => url.pathname.startsWith(path))) {
    const headers = { ...request.headers, 'x-forwarded-proto': 'https', 'x-forwarded-host': origin.host, 'x-forwarded-port': origin.port }
    delete headers.forwarded
    delete headers['x-forwarded-for']
    if (!fixture) delete headers['x-laslog-human-fixture']
    const proxy = upstreamRequest({ hostname: backend.hostname, port: backend.port, method: request.method, path: request.url, headers }, result => {
      response.writeHead(result.statusCode, result.headers)
      result.pipe(response)
    })
    proxy.setTimeout(15_000, () => proxy.destroy())
    proxy.on('error', () => { if (!response.headersSent) response.writeHead(502); response.end() })
    request.on('aborted', () => proxy.destroy())
    request.pipe(proxy)
    return
  }
  if (!['GET', 'HEAD'].includes(request.method)) { response.writeHead(405).end(); return }
  try {
    const path = decodeURIComponent(url.pathname)
    let file = resolve(root, `.${path}`)
    if (file !== root && !file.startsWith(root + sep)) { response.writeHead(404).end(); return }
    if (!extname(path)) file = resolve(file, 'index.html')
    if (!(await stat(file).catch(() => null))?.isFile() && !extname(path) && !path.startsWith('/__fixture/')) file = resolve(root, '200.html')
    const bytes = await readFile(file)
    response.writeHead(200, { 'Content-Type': types[extname(file)] ?? 'application/octet-stream', 'Cache-Control': 'no-store' })
    response.end(request.method === 'HEAD' ? undefined : bytes)
  } catch { response.writeHead(404).end() }
})

const send = (event, fields = {}) => console.log(JSON.stringify({ event, ...fields }))
const report = resolve(env.LASLOG_HUMAN_OUTPUT, 'community.json')
const checks = []
async function check(name, run) {
  try { await run(); checks.push({ name, passed: true }) }
  catch (error) {
    // Do not serialize exceptions: Playwright can include request headers and bodies.
    checks.push({ name, passed: false, errorType: error.name, ...(error instanceof UnexpectedStatus ? { step: error.step, status: error.status } : {}) })
    throw error
  }
}
class UnexpectedStatus extends Error {
  constructor(step, status) {
    super('Unexpected HTTP status')
    this.step = step
    this.status = status
  }
}
async function data(response, status, name) {
  if (response.status() !== status) throw new UnexpectedStatus(name, response.status())
  return (await response.json()).data
}
async function mutation(context, path, method, body, headers = {}) {
  const csrf = await context.request.get('/api/auth/csrf')
  assert.equal(csrf.status(), 200, 'read CSRF')
  const { headerName, token } = await csrf.json()
  return context.request.fetch(path, { method, data: body, headers: { Origin: origin.origin, [headerName]: token, ...headers } })
}
async function login(browser, actor, handle, qq) {
  const context = await browser.newContext({ baseURL: origin.origin, ignoreHTTPSErrors: true, viewport: { width: 375, height: 812 }, reducedMotion: 'reduce' })
  context.setDefaultTimeout(10_000)
  const response = await context.request.post('/__fixture/human/login', {
    headers: { Origin: origin.origin, 'X-LASLOG-Human-Fixture': fixtureKey },
    data: { actor, recentPassword: false },
  })
  assert.equal(response.status(), 200, 'fixture session')
  assert.ok((await context.cookies()).some(cookie => cookie.secure && cookie.httpOnly), 'secure managed session')
  const current = await context.request.get('/api/v1/me/profile')
  const tag = current.headers().etag
  assert.equal(current.status(), 200, 'read own profile')
  assert.ok(tag, 'profile ETag')
  assert.equal((await mutation(context, '/api/v1/me/profile/initialization', 'PUT', {
    confirmed: true, handle, displayName: handle, qq,
  }, { 'If-Match': tag })).status(), 200, 'initialize fixture profile')
  const profile = await data(await context.request.get('/api/v1/entry-state'), 200, 'read entry')
  assert.equal(profile.initialization.state, 'READY')
  return context
}

async function pollFlow(admin, member) {
  const title = 'Community browser decision'
  const receipt = await data(await mutation(admin, '/api/v1/polls', 'POST', {
    scopeKind: 'PLATFORM', scopeId: null, title, description: 'Community browser vote', privacy: 'PROTECTED',
    selectionMode: 'SINGLE_CHOICE', maxSelections: '1', abstention: false, resultVisibility: 'AFTER_VOTE',
    outcomeType: 'DECISION', quorum: null, ratioNumerator: null, ratioDenominator: null,
    visitorAdmission: false, visitorVoting: false, deadline: null, options: ['APPROVE', 'REJECT'],
    notifyEligible: false, confirmed: true,
  }, { 'Idempotency-Key': randomUUID() }), 201, 'create decision')
  const path = `/api/v1/polls/${receipt.pollId}`
  const draft = await admin.request.get(path)
  await data(draft, 200, 'inspect draft')
  await data(await mutation(admin, `${path}/commands`, 'POST', {
    action: 'OPEN', version: receipt.version, deadline: null, reason: null, confirmed: true,
  }, { 'Idempotency-Key': randomUUID(), 'If-Match': draft.headers().etag }), 200, 'open decision')

  const page = await member.newPage()
  try {
    assert.equal((await page.goto('/polls')).status(), 200)
    const pending = page.locator('section').filter({ has: page.getByRole('heading', { name: '我的待决策' }) })
    await pending.getByRole('button', { name: '读取待决策', exact: true }).click()
    await pending.getByRole('link', { name: title }).press('Enter')
    await expect(page.getByText('服务未披露汇总结果。', { exact: false })).toBeVisible()
    await page.getByRole('radio', { name: '赞成' }).check()
    await page.getByRole('checkbox', { name: '确认提交本次选票。' }).check()
    await page.getByRole('button', { name: '提交选票', exact: true }).click()
    await expect(page.getByText('当前选票：赞成', { exact: false })).toBeVisible()
    await expect(pending.getByText('目前没有待决策。')).toBeVisible()
    await page.reload()
    await expect(page.getByText('当前选票：赞成', { exact: false })).toBeVisible()
    await expect(page.getByText('有效参与：1 人', { exact: false })).toBeVisible()
  } finally { await page.close() }
}

async function displayedColors(card) {
  const images = card.getByRole('img', { name: /^动态图片 [12]$/ })
  await expect(images).toHaveCount(2)
  await expect.poll(() => images.evaluateAll(elements => elements.map(image => image.naturalWidth > 0))).toEqual([true, true])
  return images.evaluateAll(elements => elements.map(image => {
    const canvas = new OffscreenCanvas(1, 1)
    const ctx = canvas.getContext('2d')
    ctx.drawImage(image, 0, 0, 1, 1)
    return Array.from(ctx.getImageData(0, 0, 1, 1).data)
  }))
}

async function postFlow(author, other, project) {
  const listing = `/projects/${project}?tab=activity`
  const posts = `/api/v1/projects/${project}/posts`
  const body = 'Two ordered images from the community browser'
  const page = await author.newPage()
  try {
    assert.equal((await page.goto(listing)).status(), 200)
    await page.getByLabel('发布成员动态', { exact: true }).fill(body)
    const images = await page.evaluate(() => Promise.all(['#295afe', '#fb4239'].map(async (color) => {
      const canvas = new OffscreenCanvas(32, 32)
      const ctx = canvas.getContext('2d')
      ctx.fillStyle = color
      ctx.fillRect(0, 0, 32, 32)
      const png = await canvas.convertToBlob()
      return Array.from(new Uint8Array(await png.arrayBuffer()))
    })))
    await page.locator('input[aria-label="发布成员动态本地图片"]').setInputFiles(images.map((bytes, i) => ({ name: `bridge-${i + 1}.png`, mimeType: 'image/png', buffer: Buffer.from(bytes) })))
    await page.getByRole('button', { name: '确认添加图片' }).click()
    const created = page.waitForResponse(response => new URL(response.url()).pathname === posts && response.request().method() === 'POST')
    await page.getByRole('button', { name: '发布动态', exact: true }).click()
    const { postId } = await data(await created, 201, 'publish two images')
    const postPath = `${posts}/${postId}`
    const versioned = `${postPath}?representation=versioned`
    const original = await data(await author.request.get(versioned), 200, 'read original image order')
    assert.equal(original.imageIds.length, 2)
    assert.notEqual(original.imageIds[0], original.imageIds[1])
    const card = page.getByRole('article').filter({ hasText: body })
    const originalColors = await displayedColors(card)
    assert.notDeepEqual(originalColors[0], originalColors[1])
    await card.getByRole('button', { name: '编辑动态', exact: true }).click()
    await page.getByRole('button', { name: '上移图片 2', exact: true }).press('Enter')
    const saved = page.waitForResponse(response => new URL(response.url()).pathname === postPath && response.request().method() === 'PUT')
    await page.getByRole('button', { name: '保存编辑', exact: true }).click()
    const update = await saved
    const reversed = [...original.imageIds].reverse()
    assert.equal(update.status(), 200, 'save reordered images')
    assert.equal(await update.request().headerValue('if-match'), original.etag, 'UI must send post edit token')
    assert.deepEqual(update.request().postDataJSON().imageIds, reversed)
    await page.reload()
    assert.deepEqual(await displayedColors(card), [...originalColors].reverse())
    const reordered = await data(await other.request.get(versioned), 200, 'other project member reads committed order')
    assert.deepEqual(reordered.imageIds, reversed)
    assert.ok(reordered.etag, 'post edit token')
    const refused = await mutation(other, postPath, 'PUT', { body: 'Unauthorized change', imageIds: original.imageIds }, { 'If-Match': reordered.etag })
    assert.equal(refused.status(), 404, 'non-author edit must be concealed')
    assert.equal((await refused.json()).error.code, 'RESOURCE_NOT_FOUND')
    const unchanged = await data(await author.request.get(versioned), 200, 'verify denied edit made no change')
    assert.deepEqual(unchanged.imageIds, reversed)
    assert.equal(unchanged.body, body)
  } finally { await page.close() }
}

const commands = createInterface({ input: process.stdin, crlfDelay: Infinity })
try {
  await new Promise((ready, reject) => { edge.once('error', reject); edge.listen(Number(origin.port), origin.hostname, ready) })
  send('READY')
  for await (const line of commands) {
    const { command, mode } = JSON.parse(line)
    if (command === 'STOP') { send('STOPPED'); break }
    assert.equal(command, 'RUN')
    assert.equal(mode, 'COMMUNITY')
    let browser, admin, member, project, passed = false
    try {
      await check('managed fixture sessions and initialized profiles', async () => {
        browser = await chromium.launch({ headless: true })
        admin = await login(browser, 'A1', 'community_author', '123456789')
        member = await login(browser, 'B1', 'community_member', '123456780')
        const metadata = await admin.request.get('/__fixture/human/metadata', { headers: { 'X-LASLOG-Human-Fixture': fixtureKey } })
        assert.equal(metadata.status(), 200)
        project = (await metadata.json()).t09.projectId
      })
      await check('pending decision, UI vote and durable result disclosure', () => pollFlow(admin, member))
      await check('two real post images reordered by keyboard; non-author edit refused', () => postFlow(admin, member, project))
      passed = true
    } catch { process.exitCode = 1 }
    finally { await browser?.close() }
    await writeFile(report, JSON.stringify({ passed, realSsoAcceptance: false, scenarios: { COMMUNITY: { status: passed ? 'PASSED' : 'FAILED' } }, checks }))
    send('RESULT', { passed, report })
  }
} finally {
  commands.close()
  edge.closeAllConnections()
  await new Promise(done => edge.close(done))
}
