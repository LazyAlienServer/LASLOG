// Loopback-only local integration edge. No fixture identity routes or protocol logging.
import { createServer } from 'node:https'
import { request as httpRequest } from 'node:http'
import { readFile, stat } from 'node:fs/promises'
import { resolve, sep, extname } from 'node:path'

const settings = JSON.parse(await readFile(process.argv[2], 'utf8'))
const origin = new URL(settings.origin)
const upstream = new URL(settings.backend)
const root = resolve(settings.staticRoot)
if (origin.protocol !== 'https:' || origin.hostname !== '127.0.0.1'
  || upstream.protocol !== 'http:' || upstream.hostname !== '127.0.0.1'
  || origin.pathname !== '/' || upstream.pathname !== '/') throw new Error('Loopback origins required')
const backendPaths = ['/api/', '/oauth2/authorization/', '/login/oauth2/', '/internal/oidc/']
const types = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8', '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon', '.woff2': 'font/woff2' }
const server = createServer({ pfx: await readFile(settings.pfx), passphrase: settings.passphrase }, async (request, response) => {
  response.setHeader('Referrer-Policy', request.url?.split(/[?#]/, 1)[0] === '/minecraft-confirm' ? 'no-referrer' : 'strict-origin-when-cross-origin')
  response.setHeader('X-Content-Type-Options', 'nosniff')
  if (request.headers.host !== origin.host) { response.writeHead(421); response.end(); return }
  const url = new URL(request.url, origin)
  if (backendPaths.some(path => url.pathname.startsWith(path)) || url.pathname === '/logged-out') {
    const headers = { ...request.headers, host: origin.host,
      'x-forwarded-proto': 'https', 'x-forwarded-host': origin.host, 'x-forwarded-port': origin.port }
    delete headers.forwarded
    delete headers['x-forwarded-for']
    const proxy = httpRequest({ hostname: upstream.hostname, port: upstream.port,
      method: request.method, path: request.url, headers, timeout: 15_000 }, result => {
      response.writeHead(result.statusCode, result.headers)
      result.pipe(response)
    })
    proxy.on('timeout', () => proxy.destroy())
    proxy.on('error', () => { if (!response.headersSent) response.writeHead(502); response.end() })
    request.on('aborted', () => proxy.destroy())
    request.pipe(proxy)
    return
  }
  if (!['GET', 'HEAD'].includes(request.method)) { response.writeHead(405); response.end(); return }
  try {
    let file = resolve(root, `.${decodeURIComponent(url.pathname)}`)
    if (file !== root && !file.startsWith(root + sep)) { response.writeHead(404); response.end(); return }
    if (!extname(file)) file = resolve(file, 'index.html')
    try { if (!(await stat(file)).isFile()) throw new Error('Missing static file') }
    catch {
      if (extname(decodeURIComponent(url.pathname))) throw new Error('Missing asset')
      file = resolve(root, '200.html')
    }
    const body = await readFile(file)
    response.writeHead(200, { 'Content-Type': types[extname(file)] ?? 'application/octet-stream',
      'Cache-Control': 'no-store' })
    response.end(request.method === 'HEAD' ? undefined : body)
  } catch { response.writeHead(404); response.end() }
})
server.on('tlsClientError', () => { })
server.listen(Number(origin.port), '127.0.0.1', () => console.log(`LASLOG local HTTPS entry ready: ${origin.origin}`))
for (const signal of ['SIGINT', 'SIGTERM']) process.on(signal, () => { server.closeAllConnections(); server.close(() => process.exit(0)) })
