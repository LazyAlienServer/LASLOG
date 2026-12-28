import { isRecord, requestJson } from './api'
import type { CsrfProof, Fetcher } from './api'
import { readLoginContext } from './session'

export interface FormProof extends CsrfProof { parameterName: '_csrf' }

export function decodeProof(value: unknown): FormProof {
  if (!isRecord(value) || value.headerName !== 'X-CSRF-TOKEN' || value.parameterName !== '_csrf'
    || typeof value.token !== 'string' || !/^[A-Za-z0-9+/=_-]{32,4096}$/.test(value.token)) {
    throw new Error('Invalid CSRF proof')
  }
  return { headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: value.token }
}

export function fetchProof(fetcher?: Fetcher) {
  return requestJson('/api/auth/csrf', decodeProof, {}, fetcher)
}

export function fetchLogoutProof(loginContext: string, signal: AbortSignal) {
  return requestJson('/api/auth/csrf', (value, response) => ({
    proof: decodeProof(value), loginContext: readLoginContext(response),
  }), { headers: { 'X-Laslog-Login-Context': loginContext }, signal })
}

export function submitLogout(scope: 'current' | 'global', proof: FormProof, document: Document = globalThis.document) {
  // Both handlers are redirect protocols. A top-level same-origin POST form keeps
  // global OP navigation out of fetch/CORS and uses the masked session proof.
  const form = document.createElement('form')
  form.method = 'POST'
  form.action = scope === 'global' ? '/api/auth/logout/global' : '/api/auth/logout'
  form.hidden = true
  const field = document.createElement('input')
  field.type = 'hidden'
  field.name = proof.parameterName
  field.value = proof.token
  form.append(field)
  document.body.append(form)
  form.submit()
  form.remove()
}
