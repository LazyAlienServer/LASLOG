import { decodeEnvelope, isRecord, requestJson } from './api'
import { fetchProof } from './csrf'
const revision = (value: unknown): value is string => typeof value === 'string' && /^(0|[1-9][0-9]{0,18})$/.test(value) && BigInt(value) <= 9223372036854775807n
const instant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export interface NotificationPreference { whitelistRemindersEnabled: boolean, revision: string, updatedAt: string | null }
export function decodeNotificationPreference(value: unknown, response?: Response): NotificationPreference {
  if (!isRecord(value) || typeof value.whitelistRemindersEnabled !== 'boolean' || !revision(value.revision)
    || (value.updatedAt !== null && !instant(value.updatedAt)) || (value.revision === '0' ? !value.whitelistRemindersEnabled || value.updatedAt !== null : value.updatedAt === null)
    || (response && response.headers.get('ETag') !== `"v${value.revision}"`)) throw new Error('Invalid notification preference')
  return { whitelistRemindersEnabled: value.whitelistRemindersEnabled, revision: value.revision, updatedAt: value.updatedAt }
}
export function fetchNotificationPreference() { return requestJson('/api/v1/me/notification-preferences', decodeEnvelope(decodeNotificationPreference)) }
export async function updateNotificationPreference(enabled: boolean, checked: NotificationPreference) {
  if (typeof enabled !== 'boolean' || !revision(checked.revision)) throw new Error('Invalid preference command')
  return requestJson('/api/v1/me/notification-preferences', decodeEnvelope(decodeNotificationPreference), { method: 'PUT', body: { whitelistRemindersEnabled: enabled, confirmed: true }, csrf: await fetchProof(), headers: { 'If-Match': `"v${checked.revision}"` } })
}
