import { decodeEnvelope, isRecord, requestJson } from './api'
import { pageInstant } from './protected-page'

export const managementSections = ['TOTALS', 'PENDING', 'OPERATIONS', 'STORAGE', 'GOVERNANCE', 'ACTIONS'] as const
export type ManagementSection = typeof managementSections[number]
export type ManagementScope = 'PLATFORM' | 'SERVER'
export const managementActions = ['MEMBERS', 'INVITATIONS', 'PROJECTS', 'SERVERS', 'APPLICATIONS', 'APPEALS', 'ENTITLEMENTS'] as const
export type ManagementAction = typeof managementActions[number]

type Totals = { managedServers: number } | { managedServers: number, members: number, visitors: number, projects: number }
type Pending = { applications: number, appeals: number }
export type Evidence = { state: 'CURRENT' | 'DEGRADED' | 'UNKNOWN' | 'DISABLED', observedAt: string | null, evidence: string }
type Operations = { application: Evidence, gateway: Evidence, delivery: Evidence }
type Storage = { observedAt: string, aged: boolean, files: string, bytes: string, usableBytes: string }
type GovernanceRecord = { id: string, occurredAt: string, module: string, action: string, outcome: 'SUCCEEDED' | 'DENIED' | 'UNAVAILABLE' }
type Governance = { items: GovernanceRecord[], limited: boolean }
type Payloads = { TOTALS: Totals, PENDING: Pending, OPERATIONS: Operations, STORAGE: Storage, GOVERNANCE: Governance, ACTIONS: ManagementAction[] }
type Block<T> = { status: 'DATA', data: T } | { status: 'EMPTY' | 'RESTRICTED' | 'UNAVAILABLE', data: null }
export type ManagementOverview = { scope: ManagementScope, sections: { [K in ManagementSection]?: Block<Payloads[K]> } }

const platformOnly: readonly ManagementSection[] = ['OPERATIONS', 'STORAGE', 'GOVERNANCE']
const serverActions: readonly ManagementAction[] = ['SERVERS', 'APPLICATIONS', 'APPEALS', 'ENTITLEMENTS']
const evidenceStates = ['CURRENT', 'DEGRADED', 'UNKNOWN', 'DISABLED'] as const
const outcomes = ['SUCCEEDED', 'DENIED', 'UNAVAILABLE'] as const
const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i
const eventCode = /^[A-Z][A-Z0-9_]{1,47}$/
const decimal = /^(?:0|[1-9][0-9]{0,18})$/
const natural = (value: unknown): value is number => typeof value === 'number' && Number.isSafeInteger(value) && value >= 0
function invalid(): never { throw new Error('Invalid management overview') }

function evidence(value: unknown): Evidence {
  if (!isRecord(value) || !evidenceStates.includes(value.state as Evidence['state'])
    || (value.observedAt !== null && !pageInstant(value.observedAt))
    || typeof value.evidence !== 'string' || !eventCode.test(value.evidence)) return invalid()
  return { state: value.state as Evidence['state'], observedAt: value.observedAt, evidence: value.evidence }
}

function record(value: unknown): GovernanceRecord {
  if (!isRecord(value) || typeof value.id !== 'string' || !uuid.test(value.id) || !pageInstant(value.occurredAt)
    || typeof value.module !== 'string' || !eventCode.test(value.module)
    || typeof value.action !== 'string' || !eventCode.test(value.action)
    || !outcomes.includes(value.outcome as GovernanceRecord['outcome'])) return invalid()
  return { id: value.id, occurredAt: value.occurredAt, module: value.module, action: value.action, outcome: value.outcome as GovernanceRecord['outcome'] }
}

const decoders: { [K in ManagementSection]: (value: unknown, scope: ManagementScope) => Payloads[K] } = {
  TOTALS(value, scope) {
    if (!isRecord(value) || !natural(value.managedServers) || value.managedServers > 100) return invalid()
    if (scope === 'SERVER') {
      if (Object.keys(value).length !== 1 || value.managedServers === 0) return invalid()
      return { managedServers: value.managedServers }
    }
    if (!natural(value.members) || !natural(value.visitors) || !natural(value.projects)) return invalid()
    return { managedServers: value.managedServers, members: value.members, visitors: value.visitors, projects: value.projects }
  },
  PENDING(value) {
    if (!isRecord(value) || !natural(value.applications) || !natural(value.appeals)) return invalid()
    return { applications: value.applications, appeals: value.appeals }
  },
  OPERATIONS(value) {
    if (!isRecord(value)) return invalid()
    return { application: evidence(value.application), gateway: evidence(value.gateway), delivery: evidence(value.delivery) }
  },
  STORAGE(value) {
    if (!isRecord(value) || !pageInstant(value.observedAt) || typeof value.aged !== 'boolean'
      || typeof value.files !== 'string' || !decimal.test(value.files)
      || typeof value.bytes !== 'string' || !decimal.test(value.bytes)
      || typeof value.usableBytes !== 'string' || !decimal.test(value.usableBytes)) return invalid()
    return { observedAt: value.observedAt, aged: value.aged, files: value.files, bytes: value.bytes, usableBytes: value.usableBytes }
  },
  GOVERNANCE(value) {
    if (!isRecord(value) || typeof value.limited !== 'boolean' || !Array.isArray(value.items)
      || value.items.length < 1 || value.items.length > 5) return invalid()
    const items = value.items.map(record)
    if (new Set(items.map(item => item.id)).size !== items.length) return invalid()
    return { items, limited: value.limited }
  },
  ACTIONS(value, scope) {
    if (!Array.isArray(value) || !value.length || value.length > managementActions.length || new Set(value).size !== value.length
      || value.some(action => !managementActions.includes(action) || (scope === 'SERVER' && !serverActions.includes(action)))) return invalid()
    return value as ManagementAction[]
  },
}

function block<K extends ManagementSection>(value: unknown, section: K, scope: ManagementScope): Block<Payloads[K]> {
  if (!isRecord(value)) return invalid()
  if (platformOnly.includes(section) && scope === 'SERVER') {
    if (value.status !== 'RESTRICTED' || value.data !== null) return invalid()
    return { status: 'RESTRICTED', data: null }
  }
  if (value.status === 'DATA') return { status: 'DATA', data: decoders[section](value.data, scope) }
  if (value.data !== null) return invalid()
  if (value.status === 'EMPTY' && section === 'GOVERNANCE') return { status: 'EMPTY', data: null }
  if (value.status === 'UNAVAILABLE' && platformOnly.includes(section)) return { status: 'UNAVAILABLE', data: null }
  return invalid()
}

export function decodeManagementOverview<K extends ManagementSection>(value: unknown, requested: readonly K[]): ManagementOverview {
  if (!isRecord(value) || (value.scope !== 'SERVER' && value.scope !== 'PLATFORM') || !isRecord(value.sections)
    || Object.keys(value.sections).length !== requested.length) return invalid()
  const sections: { [P in K]?: Block<Payloads[P]> } = {}
  for (const key of requested) sections[key] = block(value.sections[key], key, value.scope)
  return { scope: value.scope, sections }
}

export function fetchManagementOverview(requested: readonly ManagementSection[] = managementSections) {
  if (!requested.length || new Set(requested).size !== requested.length || requested.some(key => !managementSections.includes(key))) return invalid()
  const query = requested.length === managementSections.length ? '' : `?sections=${requested.join(',')}`
  return requestJson(`/api/v1/overview/management${query}`, decodeEnvelope(value => decodeManagementOverview(value, requested)))
}
