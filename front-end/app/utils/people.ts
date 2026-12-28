import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import { isPeopleHandle, peopleSearchQuery } from './known-principals'
import { numberedPage } from './numbered-page'
import { protectedCursor } from './protected-page'
import { normalizeProfileText, qqPattern, validHandle } from './profile'
import { decodeProfileActivity, decodeProfileGameAccounts } from './profile-activity'
import type { ProfileActivity, ProfileGameAccount } from './profile-activity'

export type PeopleRelationship = 'MEMBER' | 'VISITOR'
export type PeopleSort = 'HANDLE_ASC' | 'NAME_ASC'
export type GovernancePeopleState = 'NORMAL' | 'SUSPENDED' | 'PENDING_INITIALIZATION'
export interface DirectoryPerson {
  principalId: string
  handle: string | null
  displayName: string | null
  relationship: PeopleRelationship
  administrator: boolean
  hasAvatar: boolean
  activity?: ProfileActivity
}
export interface GovernancePerson extends DirectoryPerson {
  suspended: boolean
  initializationState: 'READY' | 'PENDING_INITIALIZATION'
}
export interface ProfilePresentation extends DirectoryPerson {
  bio: string | null
  qq?: string
  minecraftAccounts?: ProfileGameAccount[]
}
const principalId = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

function directoryPerson(value: unknown, governance: boolean): DirectoryPerson {
  if (!isRecord(value) || typeof value.principalId !== 'string' || !principalId.test(value.principalId)
    || (!(governance && value.handle === null) && !isPeopleHandle(value.handle))
    || (value.displayName !== null && (typeof value.displayName !== 'string' || normalizeProfileText(value.displayName, 64, false) !== value.displayName))
    || (value.relationship !== 'MEMBER' && value.relationship !== 'VISITOR')
    || typeof value.administrator !== 'boolean' || typeof value.hasAvatar !== 'boolean') throw new Error('Invalid directory person')
  const activity = governance ? undefined : decodeProfileActivity(value.activity)
  return { principalId: value.principalId, handle: value.handle as string | null, displayName: value.displayName, relationship: value.relationship, administrator: value.administrator, hasAvatar: value.hasAvatar, ...(activity ? { activity } : {}) }
}

const directoryListFields = { principalId: true, handle: true, displayName: true, relationship: true, administrator: true, hasAvatar: true, activity: true }

function directoryPage<T extends DirectoryPerson>(value: unknown, person: (row: unknown) => T) {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20) throw new Error('Invalid people page')
  const items = value.items.map(person)
  if (items.some((row, index) => index > 0 && row.principalId <= items[index - 1]!.principalId)) throw new Error('Invalid people page order')
  return { items, nextCursor: protectedCursor(value.nextCursor) }
}

export function fetchPeoplePage(page: number, limit: number, sort: PeopleSort, query: string, relationship: PeopleRelationship | '', signal: AbortSignal) {
  const params = new URLSearchParams({ page: String(page), limit: String(limit), sort })
  if (query) params.set('q', query)
  if (relationship) params.set('relationship', relationship)
  return requestJson(`/api/v1/people?${params}`, decodeEnvelope((value) => {
    const result = numberedPage(value, page, limit, (row) => {
      if (!isRecord(row) || Object.keys(row).some(key => !Object.hasOwn(directoryListFields, key))
        || (row.relationship !== 'MEMBER' && 'activity' in row)) throw new Error('Invalid list projection')
      return directoryPerson(row, false)
    })
    if (new Set(result.items.map(row => row.principalId)).size !== result.items.length) throw new Error('Duplicate directory person')
    return result
  }), { signal })
}

export function fetchGovernancePeople(query: string, relationship: PeopleRelationship | '', state: GovernancePeopleState | '', exactId: string, cursor: string | null) {
  const filters = `${relationship ? `&relationship=${relationship}` : ''}${state ? `&state=${state}` : ''}${exactId ? `&principalId=${encodeURIComponent(exactId)}` : ''}`
  return requestJson(`/api/v1/admin/people${peopleSearchQuery(cursor, query)}${filters}`, decodeEnvelope(value => directoryPage(value, governancePerson)))
}

function governancePerson(row: unknown): GovernancePerson {
  const person = directoryPerson(row, true)
  if (!isRecord(row) || typeof row.suspended !== 'boolean' || (row.initializationState !== 'READY' && row.initializationState !== 'PENDING_INITIALIZATION')) throw new Error('Invalid governance person')
  return { ...person, suspended: row.suspended, initializationState: row.initializationState }
}

export function fetchManagedPerson(selector: string, viewer: string) {
  if (selector !== 'me' && !principalId.test(selector)) throw new ApiFailure('http', 404, 'RESOURCE_NOT_FOUND')
  return requestJson(`/api/v1/admin/people/${selector}`, decodeEnvelope(value => {
    if (!isRecord(value) || typeof value.platformAppointment !== 'boolean') throw new Error('Invalid managed person')
    const person = governancePerson(value.person)
    if (person.principalId !== (selector === 'me' ? viewer : selector.toLowerCase())) throw new Error('Wrong managed person')
    return { ...person, platformAppointment: value.platformAppointment }
  }))
}

export function fetchProfilePresentation(selector: string, signal?: AbortSignal) {
  const byHandle = selector.startsWith('@')
  if (byHandle ? !validHandle(selector.slice(1)) : !principalId.test(selector)) throw new ApiFailure('http', 404, 'RESOURCE_NOT_FOUND')
  return requestJson(`/api/v1/profiles/${selector}`, decodeEnvelope((value): ProfilePresentation => {
    const person = directoryPerson(value, false)
    if ((byHandle ? `@${person.handle}` : person.principalId) !== selector.toLowerCase()
      || !isRecord(value) || (value.bio !== null && (typeof value.bio !== 'string' || normalizeProfileText(value.bio, 500, true) !== value.bio))) throw new Error('Invalid profile presentation')
    const accounts = decodeProfileGameAccounts(value.minecraftAccounts)
    const result = { ...person, bio: value.bio, ...(accounts.length ? { minecraftAccounts: accounts } : {}) }
    const { qq } = value
    if (qq === undefined) return result
    if (person.relationship !== 'MEMBER' || typeof qq !== 'string' || !qqPattern.test(qq)) throw new Error('Invalid disclosed contact')
    return { ...result, qq }
  }), { signal })
}
