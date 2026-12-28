export type Decoder<T> = (value: unknown, response?: Response) => T
export type Fetcher = (input: string, init: RequestInit) => Promise<Response>
export interface CsrfProof { headerName: string, token: string }

export class ApiFailure extends Error {
  constructor(
    public readonly kind: 'http' | 'network' | 'invalid-response' | 'csrf-required',
    public readonly status: number | null = null,
    public readonly code: string | null = null,
    public readonly requestId: string | null = null,
  ) {
    super(kind)
    this.name = 'ApiFailure'
  }
}

const sessionInvalidationListeners = new Set<(failure: ApiFailure) => void>()

export function onSessionInvalidated(listener: (failure: ApiFailure) => void): () => void {
  sessionInvalidationListeners.add(listener)
  return () => { sessionInvalidationListeners.delete(listener) }
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
}

function localApiPath(path: string) {
  if (!/^\/api\/(?:(?:v1|auth)\/[A-Za-z0-9/_-]+|v1\/profiles\/@[A-Za-z0-9]+(?:[-_][A-Za-z0-9]+)*)(?:\?[^#]*)?$/.test(path)
    || /[\\\s]/u.test(path) || [...path].some(char => char.charCodeAt(0) < 32)) {
    throw new Error('Only local /api/v1/ or /api/auth/ paths are accepted')
  }
}

const workId = '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}'
const progressActions = `progress/(?:mode|stages(?:/${workId}/(?:edit|move|primary|mark|reopen|delete))?)`
const taskActions = `(?:edit|delete|state|complete|reopen|claim|exit|checklist(?:/${workId}/(?:edit|move|toggle|delete))?|assignments/${workId}/(?:assign|remove)|dependencies/${workId}/(?:add|delete))`
const workPath = new RegExp(`^/api/v1/projects/(${workId})/(?:${progressActions}|tasks(?:/(${workId})/${taskActions})?)$`)
const workVersion = new RegExp(`^"(progress|task)-(${workId})-(0|[1-9][0-9]{0,18})(-[0-9a-f]{64})?"$`)
const postPath = new RegExp(`^/api/v1/projects/${workId}/posts/(${workId})(?:/pin)?$`)
const workMediaUpload = new RegExp(`^/api/v1/projects/(${workId})/media/(task|task-completion|stage|milestone)/(${workId})/uploads(?:\\?.*)?$`)
export function projectPostTag(value: unknown, post: string): value is string {
  const prefix = `"post-${post}-`
  if (typeof value !== 'string' || !value.startsWith(prefix)) return false
  const revision = /^(0|[1-9][0-9]{0,18})"$/.exec(value.slice(prefix.length))
  return revision !== null && BigInt(revision[1]!) <= 9223372036854775807n
}
function validProjectWorkMatch(path: string, expected: string) {
  const scope = workPath.exec(path)
  const tag = workVersion.exec(expected)
  return !!scope && !!tag && BigInt(tag[3]!) <= 9223372036854775807n
    && (scope[2] ? tag[1] === 'task' && tag[2] === scope[2] && !!tag[4]
      : tag[1] === 'progress' && tag[2] === scope[1] && !tag[4])
}

export async function requestJson<T>(
  path: string,
  decode: Decoder<T>,
  options: ({ body?: unknown, octetStream?: never } | { body?: never, octetStream: Blob }) & { method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE', csrf?: CsrfProof, headers?: { 'Idempotency-Key'?: string, 'If-Match'?: string, 'X-Inbox-Login'?: string, 'X-Laslog-Login-Context'?: string }, signal?: AbortSignal } = {},
  fetcher: Fetcher = globalThis.fetch,
): Promise<T> {
  localApiPath(path)
  const method = options.method ?? 'GET'
  const headers = new Headers({ Accept: 'application/json, application/problem+json' })
  if (options.headers) {
    const context = options.headers['X-Laslog-Login-Context']
    if (context !== undefined) {
      if (method !== 'GET' || path !== '/api/auth/csrf' || !new RegExp(`^${workId}$`).test(context))
        throw new Error('Invalid logout login context')
      headers.set('X-Laslog-Login-Context', context)
    }
    const login = options.headers['X-Inbox-Login']
    if (login !== undefined) {
      if (!/^\/api\/v1\/me\/notifications(?:\?|$|\/)/.test(path) || !new RegExp(`^${workId}$`).test(login))
        throw new Error('Invalid notification login reference')
      headers.set('X-Inbox-Login', login)
    }
    const key = options.headers['Idempotency-Key']
    if (key !== undefined) {
      if (!/^[A-Za-z0-9._:-]{8,128}$/.test(key)) throw new Error('Invalid request key')
      headers.set('Idempotency-Key', key)
    }
    const expected = options.headers['If-Match']
    if (expected !== undefined) {
      const match = /^"v(0|[1-9][0-9]{0,18})(?:-text[1-7])?"$/.exec(expected)
      const contentTag = /^\/api\/v1\/(?:platform\/)?(?:announcements|polls)\//.test(path) && /^"[0-9a-f]{64}"$/.test(expected)
      const post = (method === 'PUT' || method === 'DELETE') ? postPath.exec(path)?.[1]
        : method === 'POST' ? /^\/api\/v1\/projects\/[0-9a-f-]{36}\/media\/post\/([0-9a-f-]{36})\/uploads\?confirmed=true&size=[1-9][0-9]{0,7}$/.exec(path)?.[1] : undefined
      const media = method === 'POST' ? workMediaUpload.exec(path) : null
      const ownerPath = media ? `/api/v1/projects/${media[1]}/${media[2]!.startsWith('task') ? `tasks/${media[3]}/edit` : 'progress/mode'}` : path
      const valid = method === 'POST' && workPath.test(ownerPath)
        ? validProjectWorkMatch(ownerPath, expected)
        : post ? projectPostTag(expected, post)
          : match ? BigInt(match[1]!) <= 9223372036854775807n : contentTag
      if (!valid) throw new Error('Invalid expected version')
      headers.set('If-Match', expected)
    }
  }
  if (method !== 'GET') {
    const proof = options.csrf
    // Transport contract supplied by W04, not a guessed cookie name or endpoint.
    if (!proof || !/^X-(?:CSRF|XSRF)-TOKEN$/i.test(proof.headerName)
      || !proof.token || proof.token.length > 4096 || /[\r\n]/.test(proof.token)) {
      throw new ApiFailure('csrf-required')
    }
    headers.set(proof.headerName, proof.token)
  }
  if (options.octetStream !== undefined) headers.set('Content-Type', 'application/octet-stream')
  else if (options.body !== undefined) headers.set('Content-Type', 'application/json')
  const timeout = AbortSignal.timeout(options.octetStream ? 120000 : 8000)
  const signal = options.signal ? AbortSignal.any([options.signal, timeout]) : timeout
  let response: Response
  let body: unknown
  try {
    response = await fetcher(path, {
      method, headers, credentials: 'same-origin', cache: 'no-store', redirect: 'error', signal,
      body: options.octetStream ?? (options.body === undefined ? undefined : JSON.stringify(options.body)),
    })
    const contentType = response.headers.get('Content-Type')?.split(';')[0]?.trim()
    if (contentType === 'application/json' || contentType === 'application/problem+json') {
      body = await response.json()
    }
  }
  catch {
    throw new ApiFailure('network')
  }
  if (signal.aborted) throw new ApiFailure('network')
  const requestId = response.headers.get('X-Request-Id')
  if (!response.ok) {
    const error = isRecord(body) && isRecord(body.error) ? body.error : null
    const code = typeof error?.code === 'string' && /^[A-Z0-9_]{1,80}$/.test(error.code) ? error.code : null
    const failure = new ApiFailure('http', response.status, code, requestId)
    if (path.startsWith('/api/v1/') && response.status === 401
      && (code === 'SESSION_EXPIRED' || code === 'AUTHENTICATION_REQUIRED')) {
      for (const listener of sessionInvalidationListeners) listener(failure)
    }
    throw failure
  }
  try {
    return decode(body, response)
  }
  catch {
    throw new ApiFailure('invalid-response', response.status, null, requestId)
  }
}

export function decodeEnvelope<T>(decode: Decoder<T>): Decoder<T> {
  return (body, response) => {
    if (!isRecord(body) || !Object.hasOwn(body, 'data')) throw new Error('Invalid business envelope')
    return decode(body.data, response)
  }
}
