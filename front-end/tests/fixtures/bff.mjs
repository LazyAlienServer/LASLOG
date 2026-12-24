// Isolated path/transport fixture. Never used by the application or a real SSO flow.
import { createServer } from 'node:http'

const server = createServer(async (request, response) => {
  const chunks = []
  for await (const chunk of request) chunks.push(chunk)
  response.setHeader('Cache-Control', 'no-store')
  response.setHeader('X-Request-Id', 'fixture-request')
  if (request.url === '/api/auth/session') {
    response.writeHead(503, { 'Content-Type': 'application/json' })
    response.end('{"error":{"code":"SSO_STATE_UNAVAILABLE"}}')
    return
  }
  if (request.url?.startsWith('/api/auth/login')) {
    response.writeHead(302, { Location: '/oauth2/authorization/las-sso?returnTo=%2Fworkspace' })
    response.end()
    return
  }
  if (request.url?.startsWith('/oauth2/authorization/')) {
    response.writeHead(302, { Location: '/login/oauth2/code/las-sso?code=fixture&state=fixture' })
    response.end()
    return
  }
  response.writeHead(200, { 'Content-Type': 'application/json' })
  response.end(JSON.stringify({
    method: request.method, url: request.url, host: request.headers.host,
    cookie: request.headers.cookie ?? null,
    forwarded: request.headers['x-forwarded-host'] ?? null,
    body: Buffer.concat(chunks).toString('utf8'),
  }))
})
server.listen(Number(process.env.LASLOG_BROWSER_TEST_BFF_PORT ?? '18090'), '127.0.0.1')
for (const signal of ['SIGTERM', 'SIGINT']) process.on(signal, () => server.close())
