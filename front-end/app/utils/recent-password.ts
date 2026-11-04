import { isRecord, requestJson } from './api'
import { safePasswordReturnTo } from './navigation'
import type { FormProof } from './csrf'
import type { Fetcher } from './api'

export type RecentPassword = { recent: false, authTime: null, expiresAt: null }
  | { recent: true, authTime: string, expiresAt: string }

export function decodeRecentPassword(value: unknown): RecentPassword {
  if (!isRecord(value) || typeof value.recent !== 'boolean') throw new Error('Invalid recent password state')
  if (!value.recent && value.authTime === null && value.expiresAt === null) return { recent: false, authTime: null, expiresAt: null }
  if (value.recent && typeof value.authTime === 'string' && typeof value.expiresAt === 'string'
    && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$/.test(value.authTime)
    && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$/.test(value.expiresAt)
    && Number.isFinite(Date.parse(value.authTime)) && Date.parse(value.expiresAt) - Date.parse(value.authTime) === 900_000) {
    return { recent: true, authTime: value.authTime, expiresAt: value.expiresAt }
  }
  throw new Error('Invalid password evidence deadline')
}
export function fetchRecentPassword(fetcher?: Fetcher) {
  return requestJson('/api/auth/recent-password', decodeRecentPassword, {}, fetcher)
}
export function submitReauthentication(proof: FormProof, returnTo: unknown, document: Document = globalThis.document) {
  const form = document.createElement('form')
  form.method = 'POST'
  form.action = '/api/auth/reauthenticate'
  form.hidden = true
  for (const [name, value] of [[proof.parameterName, proof.token], ['returnTo', safePasswordReturnTo(returnTo)]]) {
    const input = document.createElement('input')
    input.type = 'hidden'
    input.name = name!
    input.value = value!
    form.append(input)
  }
  document.body.append(form)
  form.submit()
  form.remove()
}
