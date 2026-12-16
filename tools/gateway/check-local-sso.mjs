// Historical anonymous browser probe for the loopback HTTP SSO provider only.
// Not a readiness check for current LASLOG or independent browser sessions.
import assert from 'node:assert/strict'
import { chromium } from '../../front-end/node_modules/playwright/index.mjs'

const origin = 'https://127.0.0.1:3443'
const issuer = 'http://127.0.0.1:9000'
const browser = await chromium.launch({ headless: true })
try {
  const context = await browser.newContext({ ignoreHTTPSErrors: true })
  const session = await context.request.get(`${origin}/api/auth/session`)
  assert.equal(session.status(), 200)
  const value = await session.json()
  assert.equal(value.authenticated, false)
  const page = await context.newPage()
  let authorization
  page.on('request', request => {
    const url = new URL(request.url())
    if (url.origin === issuer && url.pathname === '/oauth2/authorize') authorization = url
  })
  await page.goto(`${origin}/login`)
  const login = page.getByRole('link', { name: '使用 SSO 登录', exact: false })
  await login.waitFor({ state: 'visible' })
  await login.click()
  await page.waitForURL(url => url.origin === issuer && url.pathname === '/login')
  assert(authorization)
  assert.equal(authorization.searchParams.get('client_id'), 'laslog-local-integration')
  assert.equal(authorization.searchParams.get('redirect_uri'), `${origin}/login/oauth2/code/las-sso`)
  assert.equal(authorization.searchParams.get('response_type'), 'code')
  assert.equal(authorization.searchParams.get('code_challenge_method'), 'S256')
  assert(authorization.searchParams.get('state') && authorization.searchParams.get('nonce'))
  const cookie = (await context.cookies(origin)).find(item => item.name === '__Host-laslog_session')
  assert(cookie && cookie.secure && cookie.httpOnly && cookie.sameSite === 'Lax' && cookie.path === '/')
  console.log(JSON.stringify({ passed: true, anonymousSession: true, ssoLoginReached: true,
    redirectUri: `${origin}/login/oauth2/code/las-sso`, pkceS256: true, stateAndNonce: true,
    secureHttpOnlyHostCookie: true, realUserLoginStillRequired: true }, null, 2))
} finally { await browser.close() }
