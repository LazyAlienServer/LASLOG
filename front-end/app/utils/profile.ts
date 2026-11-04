import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
export interface OwnProfile { principalId: string, displayName: string | null, bio: string | null, enteredAt: string, updatedAt: string | null, revision: string }
export function normalizeProfileText(value: string | null, maximum: number, multiline: boolean): string | null {
  if (value === null) return null
  if (value.length > 4096) throw new Error('Profile text too large')
  for (let index = 0; index < value.length; index++) {
    const code = value.charCodeAt(index)
    if (code >= 0xD800 && code <= 0xDBFF) {
      const next = value.charCodeAt(++index)
      if (!(next >= 0xDC00 && next <= 0xDFFF)) throw new Error('Invalid Unicode')
    }
    else if (code >= 0xDC00 && code <= 0xDFFF) throw new Error('Invalid Unicode')
  }
  if (multiline) value = value.replace(/\r\n?/g, '\n')
  if ([...value].some(char => { const code = char.codePointAt(0)!; return (code <= 31 || (code >= 127 && code <= 159)) && !(multiline && code === 10) })) throw new Error('Invalid control character')
  // Java Character.isWhitespace/isSpaceChar's Unicode separators, after control checks.
  value = value.replace(/^[\u0020\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\n]+|[\u0020\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\n]+$/g, '')
  if ([...value].length > maximum) throw new Error('Profile text too long')
  return value || null
}
export function decodeOwnProfile(value: unknown, response?: Response): OwnProfile {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !uuid.test(value.principalId) || !revision(value.revision)
    || !(value.displayName === null || typeof value.displayName === 'string') || !(value.bio === null || typeof value.bio === 'string')
    || !instant(value.enteredAt) || (value.updatedAt !== null && !instant(value.updatedAt))) throw new Error('Invalid own profile')
  if (normalizeProfileText(value.displayName, 64, false) !== value.displayName || normalizeProfileText(value.bio, 500, true) !== value.bio
    || ((value.displayName !== null || value.bio !== null) && value.updatedAt === null)) throw new Error('Invalid canonical profile text')
  if (response && response.headers.get('ETag') !== profileEtag(value.revision)) throw new Error('Profile ETag mismatch')
  return { principalId: value.principalId, displayName: value.displayName, bio: value.bio, enteredAt: value.enteredAt, updatedAt: value.updatedAt, revision: value.revision }
}
export function profileEtag(value: string) { if (!revision(value)) throw new Error('Invalid profile revision'); return `"v${value}"` }
export function fetchOwnProfile() { return requestJson('/api/v1/me/profile', decodeEnvelope(decodeOwnProfile)) }
export async function updateOwnProfile(displayName: string, bio: string, checked: OwnProfile) {
  const body = { displayName: normalizeProfileText(displayName, 64, false), bio: normalizeProfileText(bio, 500, true), confirmed: true }
  return requestJson('/api/v1/me/profile', decodeEnvelope(decodeOwnProfile), { method: 'PUT', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}
