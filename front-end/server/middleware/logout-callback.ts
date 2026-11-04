import { createDevProxy } from '../../config/proxy'

export default defineEventHandler(async (event) => {
  if (!import.meta.dev || getRequestURL(event).pathname !== '/logged-out') return
  const proxy = createDevProxy(process.env.LASLOG_DEV_BFF_TARGET)
  const origin = new URL(proxy['/api/']!.target).origin
  // Exact root callback cannot use a mounted proxy: Nitro changes the empty
  // suffix to '/', breaking SDK's exact /logged-out mapping. Preserve raw URL.
  return proxyRequest(event, `${origin}${event.node.req.url}`, {
    headers: { host: event.node.req.headers.host ?? '' },
    fetchOptions: { redirect: 'manual' },
  })
})
