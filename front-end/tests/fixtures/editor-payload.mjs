// Run against the generated app, in a new local Chromium context, with cacheable assets and no upstream.
import { createServer } from 'node:http'
import { once } from 'node:events'
import { readFile } from 'node:fs/promises'
import { extname, resolve } from 'node:path'
import { chromium } from '@playwright/test'

const id = '00000000-0000-0000-0000-000000000001'
const entry = { relationship: 'MEMBER', principalId: id, administrator: false, revision: '0', initialization: { state: 'READY', missing: [] } }
const authority = { readable: true, mutable: true, edit: true, publish: false, archive: false, visibilityManage: false, visitorAdmissionManage: false, attributionManage: false, draftDelete: false, deletionRequest: false, deletionCancel: false, owner: false, platformReview: false }
const date = '2026-12-21T10:00:00Z'
const documentBody = process.env.EDITOR_FIXTURE_MARKDOWN ?? '# Heading\n\nPlain **Markdown**.'
const work = { workId: id, owner: { type: 'PERSONAL', id }, state: 'PUBLISHED', everPublished: true, visibility: 'MEMBER_VISIBLE', visitorAdmission: false, title: 'Byte fixture', summary: null, body: documentBody, coverFileId: null, version: '1', createdAt: date, updatedAt: date }
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' }
const root = resolve('.output/public')
const server = createServer(async (request, response) => {
  const path = new URL(request.url, 'http://127.0.0.1').pathname
  const json = (value, headers = {}) => { response.writeHead(200, { 'content-type': 'application/json', 'cache-control': 'no-store', ...headers }); response.end(JSON.stringify(value)) }
  if (path === '/api/auth/session') return json({ authenticated: true, user: { sub: id, username: 'Only a fixture' } })
  if (path === '/api/v1/entry-state') return json({ data: entry })
  if (path === `/api/v1/works/${id}`) return json({ data: work }, { etag: '"v1"' })
  if (path === `/api/v1/works/${id}/authority`) return json({ data: authority })
  if (path.startsWith('/api/')) return json({ data: [] })
  const file = path === '/works' ? 'works/index.html' : path.slice(1)
  if (!file || file.includes('..')) { response.writeHead(404).end(); return }
  try {
    const content = await readFile(resolve(root, file))
    response.writeHead(200, { 'content-type': types[extname(file)] ?? 'application/octet-stream', 'content-length': content.length, 'cache-control': file.startsWith('_nuxt/') ? 'public, max-age=3600, immutable' : 'no-store' })
    response.end(content)
  } catch { response.writeHead(404).end() }
})
server.listen(0, '127.0.0.1')
await once(server, 'listening')
const browser = await chromium.launch(process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE } : {})
try {
  const context = await browser.newContext()
  const page = await context.newPage()
  const session = await context.newCDPSession(page)
  await session.send('Network.enable')
  const data = new Map(), cached = new Set()
  session.on('Network.requestServedFromCache', ({ requestId }) => cached.add(requestId))
  session.on('Network.responseReceived', ({ requestId, response }) => {
    if (/\.(?:js|css)$/.test(new URL(response.url).pathname)) data.set(requestId, { bytes: Number(response.headers['Content-Length'] ?? response.headers['content-length'] ?? 0), transferred: 0, cache: response.fromDiskCache })
  })
  session.on('Network.loadingFinished', ({ requestId, encodedDataLength }) => { if (data.has(requestId)) data.get(requestId).transferred = encodedDataLength })
  function summary() {
    const result = { resources: data.size, jsCssBytes: 0, transferBytes: 0, cached: 0 }
    for (const [id, item] of data) {
      result.jsCssBytes += item.bytes
      result.transferBytes += item.transferred
      if (item.cache || cached.has(id)) result.cached++
    }
    data.clear(); cached.clear()
    return result
  }
  const ready = async () => { await page.getByRole('heading', { name: 'Heading', exact: true }).waitFor(); await page.waitForLoadState('networkidle') }
  const url = `http://127.0.0.1:${server.address().port}/works?work=${id}`
  await page.goto(url); await ready()
  const coldReader = summary()
  await page.goto('about:blank'); await page.goto(url); await ready()
  const warmReader = summary()
  await page.getByRole('button', { name: '编辑当前内容' }).click()
  await page.getByRole('textbox', { name: '正文', exact: true }).waitFor()
  await page.waitForLoadState('networkidle')
  const editorOnDemand = summary()
  const source = page.getByRole('button', { name: '源码', exact: true })
  let sourceOnDemand
  if (await source.count()) { await source.click(); await page.locator('.cm-content').waitFor(); await page.waitForLoadState('networkidle'); sourceOnDemand = summary() }
  console.log(JSON.stringify({ coldReader, warmReader, editorOnDemand, sourceOnDemand }))
} finally {
  await browser.close()
  server.close()
}
