import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/
const bearer = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[A-Za-z0-9_-]{43}$/
export interface MinecraftChallenge { challengeId: string, purpose: string, mode: 'PREMIUM' | 'OFFLINE', exactName: string, expiresAt: string, bindingStatus: 'UNBOUND' | 'CURRENT_OWNER', routeEffect: string }
export interface MinecraftConfirmed { challengeId: string, bindingStatus: 'CREATED' | 'EXISTING_OWNER_CONFIRMED', connectionState: 'IDENTITY_CONFIRMED', linkId: string, repeated: boolean }
export function validMinecraftToken(value: string) { return bearer.test(value) }
export function takeMinecraftFragment(location: Pick<Location, 'hash' | 'pathname'>, history: Pick<History, 'replaceState'>): string {
  const fragment = location.hash
  history.replaceState(null, '', location.pathname)
  if (!fragment.startsWith('#token=')) return ''
  const value = fragment.slice(7)
  return validMinecraftToken(value) ? value : ''
}
export function decodeMinecraftChallenge(value: unknown): MinecraftChallenge {
  if (!isRecord(value) || typeof value.challengeId !== 'string' || !uuid.test(value.challengeId) || !['BIND_IDENTITY', 'CONFIRM_OFFLINE_CONNECTION', 'CONFIRM_LEGACY_ROUTE_OWNER'].includes(String(value.purpose))
    || !['PREMIUM', 'OFFLINE'].includes(String(value.mode)) || typeof value.exactName !== 'string' || !/^[A-Za-z0-9_]{1,16}$/.test(value.exactName)
    || typeof value.expiresAt !== 'string' || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value.expiresAt) || !Number.isFinite(Date.parse(value.expiresAt))
    || !['UNBOUND', 'CURRENT_OWNER'].includes(String(value.bindingStatus)) || !['NO_COMPATIBILITY_WRITE', 'ESTABLISH_MISSING_ROUTE', 'CHECK_EXISTING_ROUTE'].includes(String(value.routeEffect))) throw new Error('Invalid Minecraft challenge')
  return { challengeId: value.challengeId, purpose: value.purpose as string, mode: value.mode as MinecraftChallenge['mode'], exactName: value.exactName, expiresAt: value.expiresAt, bindingStatus: value.bindingStatus as MinecraftChallenge['bindingStatus'], routeEffect: value.routeEffect as string }
}
export function decodeMinecraftConfirmed(value: unknown): MinecraftConfirmed {
  if (!isRecord(value) || typeof value.challengeId !== 'string' || !uuid.test(value.challengeId) || typeof value.linkId !== 'string' || !uuid.test(value.linkId)
    || !['CREATED', 'EXISTING_OWNER_CONFIRMED'].includes(String(value.bindingStatus)) || value.connectionState !== 'IDENTITY_CONFIRMED' || typeof value.repeated !== 'boolean') throw new Error('Invalid Minecraft confirmation')
  return { challengeId: value.challengeId, linkId: value.linkId, bindingStatus: value.bindingStatus as MinecraftConfirmed['bindingStatus'], connectionState: value.connectionState, repeated: value.repeated }
}
export async function inspectMinecraft(token: string) {
  if (!validMinecraftToken(token)) throw new Error('Invalid Minecraft token')
  return requestJson('/api/v1/minecraft/challenges/inspect', decodeEnvelope(decodeMinecraftChallenge), { method: 'POST', body: { token }, csrf: await fetchProof() })
}
export async function confirmMinecraft(token: string) {
  if (!validMinecraftToken(token)) throw new Error('Invalid Minecraft token')
  return requestJson('/api/v1/minecraft/challenges/confirm', decodeEnvelope(decodeMinecraftConfirmed), { method: 'POST', body: { token, confirmed: true }, csrf: await fetchProof() })
}
