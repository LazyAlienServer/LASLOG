import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const ownPath = '/api/v1/me/profile'
const ownAvatarPath = `${ownPath}/avatar`
const maxUpload = 2 * 1024 * 1024
export const qqPattern = /^[1-9][0-9]{4,11}$/
export const handlePattern = /^[A-Za-z0-9]+(?:[-_][A-Za-z0-9]+)*$/
export function validHandle(value: string) { return value.length >= 3 && value.length <= 32 && handlePattern.test(value) }
export interface OwnProfile { principalId: string, displayName: string | null, bio: string | null, enteredAt: string, updatedAt: string | null, revision: string, hasAvatar: boolean, qq: string | null, qqRequired: boolean, handle: string | null, handleChangeAvailableAt: string | null }

function decodeQq(value: unknown) {
  if (value === null || (typeof value === 'string' && qqPattern.test(value))) return value
  throw new Error('Invalid QQ field')
}

function reference(id: string) {
  if (!uuid.test(id)) throw new Error('Invalid profile reference')
  return id
}

export function avatarSelectionError(file: File) {
  if (file.size === 0 || file.size > maxUpload) return '请选择不超过 2 MiB 的非空图片。'
  if (!['image/jpeg', 'image/png'].includes(file.type)) return '请选择静态 JPEG 或 PNG 图片。'
  return ''
}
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
    || !instant(value.enteredAt) || (value.updatedAt !== null && !instant(value.updatedAt))
    || typeof value.hasAvatar !== 'boolean' || typeof value.qqRequired !== 'boolean') throw new Error('Invalid own profile')
  const { handle, handleChangeAvailableAt } = value
  if (handle !== null && (typeof handle !== 'string' || !validHandle(handle) || handle.toLowerCase() !== handle)) throw new Error('Invalid own handle')
  if ((handleChangeAvailableAt !== null && !instant(handleChangeAvailableAt)) || (handle === null) !== (handleChangeAvailableAt === null)) throw new Error('Invalid handle availability')
  if (normalizeProfileText(value.displayName, 64, false) !== value.displayName || normalizeProfileText(value.bio, 500, true) !== value.bio
    || ((value.displayName !== null || value.bio !== null) && value.updatedAt === null)) throw new Error('Invalid canonical profile text')
  if (response && response.headers.get('ETag') !== profileEtag(value.revision)) throw new Error('Profile ETag mismatch')
  return { principalId: value.principalId, displayName: value.displayName, bio: value.bio, enteredAt: value.enteredAt, updatedAt: value.updatedAt, revision: value.revision, hasAvatar: value.hasAvatar, qq: decodeQq(value.qq), qqRequired: value.qqRequired, handle, handleChangeAvailableAt }
}
export function profileEtag(value: string) { if (!revision(value)) throw new Error('Invalid profile revision'); return `"v${value}"` }
export function fetchOwnProfile() { return requestJson(ownPath, decodeEnvelope(decodeOwnProfile)) }
export async function updateOwnProfile(displayName: string, bio: string, checked: OwnProfile) {
  const body = { displayName: normalizeProfileText(displayName, 64, false), bio: normalizeProfileText(bio, 500, true), confirmed: true }
  return requestJson(ownPath, decodeEnvelope(decodeOwnProfile), { method: 'PUT', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}

export async function initializeOwnProfile(fields: { handle?: string, displayName?: string, qq?: string }, checked: OwnProfile) {
  const body = {
    confirmed: true,
    ...(fields.handle === undefined ? {} : { handle: fields.handle.toLowerCase() }),
    ...(fields.displayName === undefined ? {} : { displayName: normalizeProfileText(fields.displayName, 64, false) }),
    ...(fields.qq === undefined ? {} : { qq: decodeQq(fields.qq) }),
  }
  return requestJson(`${ownPath}/initialization`, decodeEnvelope(decodeOwnProfile), { method: 'PUT', body, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}

export async function changeOwnHandle(handle: string, checked: OwnProfile) {
  return requestJson(`${ownPath}/handle`, decodeEnvelope(decodeOwnProfile), { method: 'PUT', body: { handle: handle.toLowerCase(), confirmed: true }, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}

export async function updateOwnContact(qq: string | null, checked: OwnProfile) {
  return requestJson(`${ownPath}/contact`, decodeEnvelope(decodeOwnProfile), { method: 'PUT', body: { qq: decodeQq(qq), confirmed: true }, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}

export async function replaceOwnAvatar(file: File, checked: OwnProfile) {
  if (avatarSelectionError(file)) throw new Error('Invalid avatar selection')
  return requestJson(`${ownAvatarPath}?size=${file.size}&confirmed=true`, decodeEnvelope(decodeOwnProfile), { method: 'PUT', octetStream: file, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}

export async function clearOwnAvatar(checked: OwnProfile) {
  return requestJson(ownAvatarPath, decodeEnvelope(decodeOwnProfile), { method: 'DELETE', body: { confirmed: true }, csrf: await fetchProof(), headers: { 'If-Match': profileEtag(checked.revision) } })
}

export async function fetchProfileAvatar(target: string | undefined, signal: AbortSignal) {
  const path = target === undefined ? ownAvatarPath : `/api/v1/profiles/${reference(target)}/avatar`
  let response: Response
  try {
    response = await fetch(path, { headers: { Accept: 'image/png' }, credentials: 'same-origin', cache: 'no-store', redirect: 'error', signal: AbortSignal.any([signal, AbortSignal.timeout(8000)]) })
  }
  catch { throw new ApiFailure('network') }
  if (!response.ok) throw new ApiFailure('http', response.status)
  if (response.headers.get('Content-Type') !== 'image/png') {
    await response.body?.cancel()
    throw new ApiFailure('invalid-response', response.status)
  }
  const image = await response.blob()
  if (!image.size) throw new ApiFailure('invalid-response', response.status)
  return image
}

export async function readMemberContact(id: string, reason: string) {
  const purpose = normalizeProfileText(reason, 512, false)
  if (!purpose) throw new Error('Missing member-contact purpose')
  return requestJson(`/api/v1/admin/members/${reference(id)}/contact`, decodeEnvelope((value) => {
    if (!isRecord(value)) throw new Error('Invalid member contact')
    return decodeQq(value.qq)
  }), { method: 'POST', body: { reason: purpose, confirmed: true }, csrf: await fetchProof() })
}
