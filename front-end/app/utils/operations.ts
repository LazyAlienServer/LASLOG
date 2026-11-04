import { decodeEnvelope, isRecord, requestJson } from './api'
export interface ReconciliationStatus {
  active: string, inactive: string, dueActive: string, dueInactive: string, overdueActive: string, overdueInactive: string,
  unavailable: string, budgetDeferred: string, lastDiscoveredAt: string | null,
  capacityExceeded: boolean, epochBlocked: boolean, rateLimited: boolean, clockUnavailable: boolean, discoveryUnavailable: boolean,
}
export function fetchReconciliationStatus() {
  return requestJson('/api/v1/admin/sso-reconciliation/status', decodeEnvelope((value): ReconciliationStatus => {
    if (!isRecord(value)) throw new Error('Invalid reconciliation status')
    for (const key of ['active', 'inactive', 'dueActive', 'dueInactive', 'overdueActive', 'overdueInactive', 'unavailable', 'budgetDeferred']) {
      if (typeof value[key] !== 'string' || !/^(0|[1-9][0-9]{0,18})$/.test(value[key] as string) || BigInt(value[key] as string) > 9223372036854775807n) throw new Error('Invalid count')
    }
    for (const key of ['capacityExceeded', 'epochBlocked', 'rateLimited', 'clockUnavailable', 'discoveryUnavailable']) if (typeof value[key] !== 'boolean') throw new Error('Invalid state')
    if (value.lastDiscoveredAt !== null && (typeof value.lastDiscoveredAt !== 'string' || !Number.isFinite(Date.parse(value.lastDiscoveredAt)))) throw new Error('Invalid timestamp')
    return value as unknown as ReconciliationStatus
  }))
}
