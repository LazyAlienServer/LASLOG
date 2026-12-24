import { ApiFailure, isRecord, requestJson } from './api'
import type { Fetcher } from './api'

export interface SessionUser { sub: string, username: string }
export type SessionState =
  | { status: 'unknown' | 'checking' }
  | { status: 'anonymous' }
  | { status: 'expired', error: ApiFailure }
  | { status: 'authenticated', user: SessionUser }
  | { status: 'unavailable', error: ApiFailure }

export function decodeSession(body: unknown): SessionState {
  if (!isRecord(body) || typeof body.authenticated !== 'boolean') throw new Error('Invalid session')
  if (!body.authenticated && body.user === null) return { status: 'anonymous' }
  if (body.authenticated && isRecord(body.user)
    && typeof body.user.sub === 'string'
    && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(body.user.sub)
    && typeof body.user.username === 'string' && body.user.username.trim()
    && body.user.username.length <= 256) {
    // businessPermissions is intentionally not retained or interpreted.
    return { status: 'authenticated', user: { sub: body.user.sub, username: body.user.username } }
  }
  throw new Error('Invalid session identity')
}

export function createSessionController(publish: (state: SessionState) => void, fetcher?: Fetcher) {
  let generation = 0
  let flight: Promise<SessionState> | null = null
  return {
    check({ background = false, preserveOnNetworkFailure = false } = {}): Promise<SessionState> {
      if (flight) return flight
      const current = generation
      if (!background) publish({ status: 'checking' })
      const pending = requestJson('/api/auth/session', decodeSession, {}, fetcher)
        .catch((error: unknown): SessionState => {
          if (error instanceof ApiFailure) {
            if (error.kind === 'http' && error.status === 401 && error.code === 'SESSION_EXPIRED') {
              return { status: 'expired', error }
            }
            return { status: 'unavailable', error }
          }
          return { status: 'unavailable', error: new ApiFailure('network') }
        })
        .then((state): SessionState => {
          if (current !== generation) return { status: 'unknown' }
          if (!(background && preserveOnNetworkFailure && state.status === 'unavailable' && state.error.kind === 'network')) publish(state)
          return state
        })
        .finally(() => { if (flight === pending) flight = null })
      flight = pending
      return pending
    },
    reset() {
      generation++
      flight = null
      publish({ status: 'unknown' })
    },
  }
}
