// Test-only static host of the real generated artifact, with preserved BFF paths.
import { createServer, request as proxyRequest } from 'node:http'
import { readFile } from 'node:fs/promises'
import { resolve, sep, extname } from 'node:path'

const isolated = process.argv.includes('--isolated')
const port = Number((isolated ? process.env.LASLOG_STATIC_TEST_PORT : process.env.LASLOG_BROWSER_TEST_STATIC_PORT) ?? '18091')
const bffPort = Number(process.env.LASLOG_BROWSER_TEST_BFF_PORT ?? '18090')
const origin = `http://127.0.0.1:${port}`
const root = resolve('.output/public')
const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json', '.svg': 'image/svg+xml' }
const server = createServer(async (request, response) => {
  const url = new URL(request.url, origin)
  if (url.pathname === '/logged-out' || ['/api/', '/oauth2/authorization/', '/login/oauth2/', '/internal/oidc/'].some(path => url.pathname.startsWith(path))) {
    if (isolated) { response.writeHead(502); response.end(); return }
    const upstream = proxyRequest({ host: '127.0.0.1', port: bffPort, path: request.url, method: request.method, headers: request.headers }, (result) => {
      response.writeHead(result.statusCode, result.headers)
      result.pipe(response)
    })
    upstream.on('error', () => { response.writeHead(502); response.end() })
    request.pipe(upstream)
    return
  }
  try {
    let file = resolve(root, `.${decodeURIComponent(url.pathname)}`)
    if (!file.startsWith(root + sep) && file !== root) { response.writeHead(400); response.end(); return }
    if (!extname(file)) file = resolve(file, 'index.html')
    let content
    try { content = await readFile(file) }
    catch { file = resolve(root, '200.html'); content = await readFile(file) }
    response.writeHead(200, { 'Content-Type': types[extname(file)] ?? 'application/octet-stream' })
    response.end(content)
  }
  catch { response.writeHead(500); response.end() }
})
server.listen(port, '127.0.0.1')
for (const signal of ['SIGTERM', 'SIGINT']) process.on(signal, () => server.close())
