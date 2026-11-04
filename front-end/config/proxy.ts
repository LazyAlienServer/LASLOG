export const bffPaths = [
  '/api/',
  '/oauth2/authorization/',
  '/login/oauth2/',
  '/internal/oidc/',
] as const

export function createDevProxy(value = 'http://127.0.0.1:8090') {
  const target = new URL(value)
  if (!['http:', 'https:'].includes(target.protocol)
    || target.username || target.password || target.pathname !== '/'
    || target.search || target.hash
    || (target.protocol === 'http:' && !['127.0.0.1', '[::1]', 'localhost'].includes(target.hostname))) {
    throw new Error('LASLOG_DEV_BFF_TARGET must be an HTTPS origin or loopback HTTP origin without credentials or a path')
  }
  return Object.fromEntries(bffPaths.map(path => [path, {
    // Nitro mounts remove this prefix before forwarding. Restoring it in the
    // upstream base preserves the original full path (verified over HTTP).
    target: `${target.origin}${path}`,
    changeOrigin: false,
    xfwd: false,
  }]))
}
