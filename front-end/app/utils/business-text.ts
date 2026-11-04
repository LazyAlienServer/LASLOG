import { normalizeServerText } from './servers'
import { profileEtag } from './profile'
export const applicationTextFields = ['statement', 'review.note'] as const
export const entitlementTextFields = ['grant.reason', 'ending.reason', 'invitation.reason'] as const
export const banTextFields = ['reason', 'endingReason'] as const
export const appealTextFields = ['statement', 'note'] as const
export function expiredTextFields(value: unknown, allowed: readonly string[], ended: boolean): string[] {
  // Additive rollout compatibility accepts missing metadata only when the original text still validates.
  if (value === undefined) return []
  if (!Array.isArray(value) || value.some(field => typeof field !== 'string' || !allowed.includes(field)) || new Set(value).size !== value.length || (!ended && value.length)) throw new Error('Invalid expired text fields')
  return value as string[]
}
export function retainedText(value: unknown, expired: boolean, limit: number, required = true, multiline = false): string | null {
  if (expired) { if (value !== null) throw new Error('Expired text must be absent'); return null }
  if (value === null && !required) return null
  if (typeof value !== 'string' || normalizeServerText(value, limit, required, multiline) !== value) throw new Error('Invalid retained text')
  return value
}
export function reasonExpired(value: unknown): boolean { if (value === undefined) return false; if (typeof value !== 'boolean') throw new Error('Invalid reason expiry'); return value }
export function textEtag(revision: string, expired: readonly string[] | undefined, fields: readonly string[]): string {
  const checked = expiredTextFields(expired, fields, true); let mask = 0
  for (const field of checked) mask |= 1 << fields.indexOf(field)
  return mask ? `"v${revision}-text${mask.toString(16)}"` : profileEtag(revision)
}
