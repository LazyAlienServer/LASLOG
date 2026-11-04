// Anonymous live-edge regression: no credential input, synthetic identity or business mutation.
import assert from 'node:assert/strict'
import { chromium } from '../../front-end/node_modules/playwright/index.mjs'

const origin = 'https://127.0.0.1:3443'
const browser = await chromium.launch({ headless: true })
try {
  const context = await browser.newContext({ ignoreHTTPSErrors: true })
  const session = await context.request.get(`${origin}/api/auth/session`)
  assert.equal(session.status(), 200)
  assert.equal((await session.json()).authenticated, false)
  const dynamic = await context.request.get(`${origin}/servers/d3254809-8807-48df-b3be-8b849d233bc1`)
  assert.equal(dynamic.status(), 200)
  assert(dynamic.headers()['content-type'].startsWith('text/html'))
  assert.equal((await context.request.get(`${origin}/_nuxt/nonexistent.js`)).status(), 404)
  const results = []
  for (const path of ['/api/auth/reauthenticate', '/api/auth/logout', '/api/auth/logout/global']) {
    const page = await context.newPage()
    const response = await page.goto(`${origin}/login`)
    assert.equal(response.headers()['referrer-policy'], 'strict-origin-when-cross-origin')
    await page.getByRole('link', { name: '使用 SSO 登录', exact: false }).waitFor()
    assert.equal(await page.locator('meta[name="referrer"]').getAttribute('content'), 'strict-origin-when-cross-origin')
    const sent = page.waitForRequest(request => request.isNavigationRequest() && request.method() === 'POST' && request.url() === origin + path)
    const received = page.waitForResponse(response => response.request().method() === 'POST' && response.url() === origin + path)
    await page.evaluate(async target => {
      const response = await fetch('/api/auth/csrf', { credentials: 'same-origin' })
      if (!response.ok) throw new Error('CSRF readiness failed')
      const proof = await response.json()
      const form = document.createElement('form'); form.method = 'POST'; form.action = target
      for (const [name, value] of [[proof.parameterName, proof.token], ['returnTo', '/me/security']]) {
        const input = document.createElement('input'); input.type = 'hidden'; input.name = name; input.value = value; form.append(input)
      }
      document.body.append(form); form.submit()
    }, path)
    assert.equal((await (await sent).allHeaders()).origin, origin)
    const result = await received
    assert([200, 302, 303, 401].includes(result.status()), `Unexpected anonymous form status ${result.status()}`)
    if (result.status() === 401) assert.equal((await result.json()).error.code, 'AUTHENTICATION_REQUIRED')
    results.push({ path, exactOrigin: true, status: result.status() })
    await page.close()
  }
  const page = await context.newPage()
  const response = await page.goto(`${origin}/minecraft-confirm#invalid-local-probe`)
  assert.equal(response.headers()['referrer-policy'], 'no-referrer')
  await page.waitForFunction(() => location.hash === '')
  assert.equal(await page.locator('meta[name="referrer"]').getAttribute('content'), 'no-referrer')
  await page.getByRole('link', { name: 'LAS LOG 首页' }).click()
  await page.waitForURL(origin + '/')
  await page.waitForFunction(() => document.querySelector('meta[name="referrer"]')?.getAttribute('content') === 'strict-origin-when-cross-origin')
  const invalidOrigin = await context.request.post(`${origin}/api/auth/reauthenticate`, { headers: { Origin: 'null' }, form: { returnTo: '/me/security' } })
  assert.equal(invalidOrigin.status(), 403)
  assert.equal((await invalidOrigin.json()).error.code, 'ORIGIN_INVALID')
  console.log(JSON.stringify({ passed: true, dynamicSpaFallback: true, missingAsset404: true, forms: results, confirmationNoReferrer: true, fragmentCleared: true, spaPolicyRestored: true, nullOriginRejected: true, authenticatedHumanFlowVerified: false }, null, 2))
} finally { await browser.close() }
