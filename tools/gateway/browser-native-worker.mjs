// Isolated browser confirmation fixture: static artifact, HTTPS edge, Chromium and LASLOG HTTP.
// The LASLOG_W09_* variables below are test-harness inputs, not deployment settings.
// JSON control uses stdin/stdout; challenge secrets are never written to evidence, traces or screenshots.
import { createServer } from 'node:https'
import { request as upstreamRequest } from 'node:http'
import { readFile } from 'node:fs/promises'
import { resolve, sep, extname, dirname } from 'node:path'
import { fileURLToPath } from 'node:url'
import { createInterface } from 'node:readline'
import assert from 'node:assert/strict'
import { chromium } from '../../front-end/node_modules/playwright/index.mjs'
import { expect } from '../../front-end/node_modules/@playwright/test/index.mjs'

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../../front-end/.output/public')
const origin = process.env.LASLOG_W09_CONFIRMATION_ORIGIN
const edge = new URL(origin)
const backend = new URL(process.env.LASLOG_W09_BACKEND_URI)
const fixtureHeaders = { 'X-Fixture-Key': process.env.LASLOG_W09_FIXTURE_KEY }
assert.equal(edge.hostname, '127.0.0.1'); assert.equal(backend.hostname, '127.0.0.1')
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml' }
const requests = []
const server = createServer({ pfx: await readFile(process.env.LASLOG_W09_EDGE_PFX), passphrase: 'fixture-only' }, async (request, response) => {
  const url = new URL(request.url, origin)
  if (url.pathname.startsWith('/api/') || url.pathname.startsWith('/__fixture/')) {
    const headers = { ...request.headers, host: backend.host, 'x-forwarded-proto': 'https', 'x-forwarded-host': edge.host, 'x-forwarded-port': edge.port }
    delete headers.forwarded; delete headers['x-forwarded-for']
    const proxy = upstreamRequest({ host: backend.hostname, port: backend.port, method: request.method, path: request.url, headers }, result => {
      requests.push({ path: url.pathname, method: request.method, status: result.statusCode })
      response.writeHead(result.statusCode, result.headers); result.pipe(response)
    })
    proxy.on('error', () => { response.writeHead(502); response.end() }); request.pipe(proxy); return
  }
  try {
    let file = resolve(root, `.${decodeURIComponent(url.pathname)}`)
    assert(file === root || file.startsWith(root + sep))
    if (!extname(file)) file = resolve(file, 'index.html')
    const body = await readFile(file)
    response.writeHead(200, { 'Content-Type': types[extname(file)] ?? 'application/octet-stream', 'Referrer-Policy': 'no-referrer' }); response.end(body)
  } catch { response.writeHead(404); response.end() }
})
await new Promise(resolve => server.listen(Number(edge.port), '127.0.0.1', resolve))
let browser
try { browser = await chromium.launch({ headless: true }) }
catch (error) { await new Promise(resolve => server.close(resolve)); throw error }
const contexts = new Map()
const secrets = []
let unsafe = false
function reply(value) { process.stdout.write(JSON.stringify(value) + '\n') }
function redact(value) { return String(value).replace(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[A-Za-z0-9_-]{43}/g, '[redacted]') }
reply({ ready: true })
const controls = createInterface({ input: process.stdin })
try {
  for await (const line of controls) {
    const command = JSON.parse(line)
    try {
      if (command.action === 'stop') { reply({ ok: true, unsafe, requests }); break }
      if (command.action === 'login') {
        const context = await browser.newContext({ ignoreHTTPSErrors: true })
        const result = await context.request.post(`${origin}/__fixture/login/${command.owner}`, { headers: fixtureHeaders })
        assert.equal(result.status(), 200)
        const cookies = await context.cookies(); const cookie = cookies.find(value => value.name === '__Host-laslog_session')
        assert(cookie?.secure && cookie.httpOnly && cookie.path === '/' && cookie.sameSite === 'Lax')
        const page = await context.newPage()
        page.on('request', request => { if (secrets.some(secret => request.url().includes(secret))) unsafe = true })
        page.on('console', message => { if (secrets.some(secret => message.text().includes(secret))) unsafe = true })
        contexts.set(command.owner, { context, page }); reply({ ok: true, secureSession: true }); continue
      }
      const { context, page } = contexts.get(command.owner ?? 'one')
      if (command.action === 'open') {
        const token = new URL(command.url).hash.slice(7); secrets.push(token)
        const before = requests.filter(value => value.path.includes('/minecraft/challenges/')).length
        await page.goto(command.url)
        await expect(page.getByLabel('当前游戏连接的确认凭据')).toHaveValue(token)
        assert.equal(new URL(page.url()).hash, '')
        assert.equal(requests.filter(value => value.path.includes('/minecraft/challenges/')).length, before)
        reply({ ok: true, noAutomaticConsumption: true }); continue
      }
      if (command.action === 'inspect') {
        await page.getByRole('button', { name: '检查连接信息' }).click()
        await expect(page.getByRole('button', { name: '明确确认这条连接' })).toBeDisabled()
        await expect(page.getByText(command.name, { exact: true })).toBeVisible()
        reply({ ok: true, explicitConsentRequired: true }); continue
      }
      if (command.action === 'wrong-owner') {
        await page.getByRole('button', { name: '检查连接信息' }).click()
        await expect(page.getByRole('alert')).toContainText('当前绑定者')
        await expect(page.getByRole('button', { name: '明确确认这条连接' })).toHaveCount(0)
        reply({ ok: true, ownerConflict: true }); continue
      }
      if (command.action === 'confirm' || command.action === 'expired') {
        await page.getByRole('checkbox').check(); await page.getByRole('button', { name: '明确确认这条连接' }).click()
        if (command.action === 'confirm') await expect(page.getByText('身份绑定或当前所有者确认已完成。', { exact: false })).toBeVisible()
        else await expect(page.getByRole('alert')).toContainText('链接已过期')
        assert.equal(await page.evaluate(() => `${localStorage.length}:${sessionStorage.length}`), '0:0')
        reply({ ok: true, storageEmpty: true }); continue
      }
      if (command.action === 'state') {
        const result = await context.request.get(`${origin}/__fixture/state/${command.id}`, { headers: fixtureHeaders })
        assert.equal(result.status(), 200); reply({ ok: true, state: await result.json() }); continue
      }
      if (command.action === 'closure-state') { const result = await context.request.get(`${origin}/__fixture/closure-state/${command.handle}`, { headers: fixtureHeaders }); assert.equal(result.status(), 200); reply({ ok: true, state: await result.json() }); continue }
      if (command.action === 'arm-expiry') { const result = await context.request.post(`${origin}/__fixture/expiry/${command.connection}/${command.target}/${command.mode}`, { headers: fixtureHeaders }); assert.equal(result.status(), 200); reply({ ok: true, plan: await result.json() }); continue }
      if (command.action === 'expiry-state') { const result = await context.request.get(`${origin}/__fixture/expiry-state/${command.connection}`, { headers: fixtureHeaders }); assert.equal(result.status(), 200); reply({ ok: true, state: await result.json() }); continue }
      if (command.action === 'advance') {
        const result = await context.request.post(`${origin}/__fixture/advance`, { headers: fixtureHeaders }); assert.equal(result.status(), 200); reply({ ok: true }); continue
      }
      if (command.action === 'bind-endpoint' || command.action === 'unbind-endpoint') {
        const result = await context.request.post(`${origin}/__fixture/${command.action}/${command.target}/${command.name}`, { headers: fixtureHeaders })
        assert.equal(result.status(), 200); reply({ ok: true }); continue
      }
      if (['grant', 'revoke', 'reset', 'visitor', 'ban', 'archive', 'demote', 'suspend', 'scope', 'link', 'sso'].includes(command.action)) {
        const result = await context.request.post(`${origin}/__fixture/target/${command.target}/${command.action}`, { headers: fixtureHeaders })
        assert.equal(result.status(), 200); reply({ ok: true }); continue
      }
      if (command.action === 'visitor-end') { const result = await context.request.post(`${origin}/__fixture/visitor-end/${command.target}`, { headers: fixtureHeaders }); assert.equal(result.status(), 200); reply({ ok: true }); continue }
      throw new Error('Unknown browser control')
    } catch (error) { reply({ ok: false, action: command.action, error: error.name, detail: redact(error.message) }) }
  }
} finally {
  controls.close()
  process.stdin.destroy()
  for (const { context } of contexts.values()) await context.close()
  await browser.close()
  const stopped = new Promise(resolve => server.close(resolve))
  server.closeAllConnections()
  await stopped
}
