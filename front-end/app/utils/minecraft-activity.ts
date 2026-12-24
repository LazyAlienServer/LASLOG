import { ApiFailure, decodeEnvelope, isRecord, requestJson } from './api'
import type { Decoder } from './api'
import { securityCursor } from './browser-sessions'

export const historyRanges = { '24h': '过去 24 小时', '7d': '过去 7 天', '30d': '过去 30 天', year: '按年' } as const
export const playtimeRanges = { today: '今天', '7d': '最近 7 天', '30d': '最近 30 天', year: '按年', all: '全部时间' } as const
export type HistoryRange = keyof typeof historyRanges
export type PlaytimeRange = keyof typeof playtimeRanges
export type ActivityStatus = 'COMPLETE' | 'PARTIAL' | 'UNAVAILABLE' | 'NOT_CONFIGURED'

export interface ActivityPopulation { status: ActivityStatus, count: number | null, roleCount: number | null, observedAt: string | null }
export interface ActivityServer { serverId: string, name: string, population: ActivityPopulation }
export interface ActivityOverview { overall: ActivityPopulation | null, servers: ActivityServer[] }
export interface ActivityOnlineItem {
  gameName: string | null
  displayName: string | null
  profileId: string | null
  relationship: 'MEMBER' | 'VISITOR' | null
  hasAvatar: boolean
}
export interface ActivityOnline {
  status: ActivityStatus
  observedAt: string | null
  items: ActivityOnlineItem[]
  nextCursor: string | null
}
export interface ActivityParticipation { today: number, week: number, month: number, participants: number, seconds: number }
export interface ActivityPoint {
  at: string
  status: ActivityStatus
  count: number | null
  peak: number | null
  completeSamples: number
  expectedSamples: number
}
export interface ActivityServerTime { serverId: string, name: string, seconds: number }
export interface ActivityPlaytime {
  totalSeconds: number
  servers: ActivityServerTime[]
  accounts: { key: string, mode: 'PREMIUM' | 'OFFLINE', name: string | null, seconds: number, servers: ActivityServerTime[] }[]
}
export interface ActivityLeaderboard {
  items: { rank: number, displayName: string | null, seconds: number }[]
  nextCursor: string | null
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const whole = (value: unknown): value is number => typeof value === 'number' && Number.isSafeInteger(value) && value >= 0
const instant = (value: unknown): value is string => typeof value === 'string'
  && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/.test(value) && Number.isFinite(Date.parse(value))
const activityStatus = (value: unknown): value is ActivityStatus => value === 'COMPLETE' || value === 'PARTIAL'
  || value === 'UNAVAILABLE' || value === 'NOT_CONFIGURED'

function decodePopulation(value: unknown): ActivityPopulation {
  if (!isRecord(value) || !activityStatus(value.status)
    || (value.count !== null && !whole(value.count)) || (value.observedAt !== null && !instant(value.observedAt))) {
    throw new Error('Invalid activity population')
  }
  const roleCount = value.roleCount ?? null
  if (roleCount !== null && !whole(roleCount)) throw new Error('Invalid activity role count')
  return { status: value.status, count: value.count, roleCount, observedAt: value.observedAt }
}

function isActivityServer(value: unknown): value is Record<string, unknown> & { serverId: string, name: string } {
  return isRecord(value) && typeof value.serverId === 'string' && uuid.test(value.serverId) && typeof value.name === 'string'
}

function decodeOverview(value: unknown): ActivityOverview {
  if (!isRecord(value) || !Array.isArray(value.servers)) throw new Error('Invalid activity overview')
  return {
    overall: value.overall === null ? null : decodePopulation(value.overall),
    servers: value.servers.map((item): ActivityServer => {
      if (!isActivityServer(item)) throw new Error('Invalid activity server')
      return { serverId: item.serverId, name: item.name, population: decodePopulation(item.population) }
    }),
  }
}

function decodeOnline(value: unknown): ActivityOnline {
  if (!isRecord(value) || !activityStatus(value.status) || (value.observedAt !== null && !instant(value.observedAt))
    || !Array.isArray(value.items) || value.items.length > 20) throw new Error('Invalid online roster')
  const { nextCursor } = value
  if (nextCursor !== null && (typeof nextCursor !== 'string' || !nextCursor || nextCursor.length > 2048)) {
    throw new Error('Invalid online roster continuation')
  }
  return {
    status: value.status,
    observedAt: value.observedAt,
    items: value.items.map((item): ActivityOnlineItem => {
      if (!isRecord(item)) throw new Error('Invalid online player')
      const { gameName, displayName, profileId, relationship, hasAvatar } = item
      if ((gameName !== null && typeof gameName !== 'string') || (displayName !== null && typeof displayName !== 'string')
        || (profileId !== null && (typeof profileId !== 'string' || !uuid.test(profileId)))
        || (relationship !== null && relationship !== 'MEMBER' && relationship !== 'VISITOR')
        || typeof hasAvatar !== 'boolean') throw new Error('Invalid online player')
      return { gameName, displayName, profileId, relationship, hasAvatar }
    }),
    nextCursor,
  }
}

function decodeParticipation(value: unknown): ActivityParticipation {
  if (!isRecord(value)) throw new Error('Invalid activity participation')
  const { today, week, month, participants, seconds } = value
  if (!whole(today) || !whole(week) || !whole(month) || !whole(participants) || !whole(seconds)) {
    throw new Error('Invalid activity participation metrics')
  }
  return { today, week, month, participants, seconds }
}

function decodeHistory(value: unknown): { points: ActivityPoint[] } {
  if (!isRecord(value) || !Array.isArray(value.points)) throw new Error('Invalid online history')
  let previous = -Infinity
  const points = value.points.map((item): ActivityPoint => {
    if (!isRecord(item) || !instant(item.at) || !activityStatus(item.status)
      || (item.count !== null && (typeof item.count !== 'number' || !Number.isFinite(item.count) || item.count < 0))
      || (item.peak !== null && !whole(item.peak)) || !whole(item.completeSamples) || !whole(item.expectedSamples)
      || item.completeSamples > item.expectedSamples) {
      throw new Error('Invalid online history point')
    }
    const time = Date.parse(item.at)
    if (time <= previous) throw new Error('Invalid online history order')
    previous = time
    return { at: item.at, status: item.status, count: item.count, peak: item.peak, completeSamples: item.completeSamples, expectedSamples: item.expectedSamples }
  })
  return { points }
}

function decodeServerTimes(value: unknown): ActivityServerTime[] {
  if (!Array.isArray(value)) throw new Error('Invalid per-server playtime')
  return value.map((item) => {
    if (!isActivityServer(item) || !whole(item.seconds)) throw new Error('Invalid server duration')
    return { serverId: item.serverId, name: item.name, seconds: item.seconds }
  })
}

function decodePlaytime(value: unknown): ActivityPlaytime {
  if (!isRecord(value) || !whole(value.totalSeconds) || !Array.isArray(value.accounts)) throw new Error('Invalid playtime')
  return {
    totalSeconds: value.totalSeconds,
    servers: decodeServerTimes(value.servers),
    accounts: value.accounts.map((item): ActivityPlaytime['accounts'][number] => {
      if (!isRecord(item) || typeof item.key !== 'string' || !item.key
        || (item.mode !== 'PREMIUM' && item.mode !== 'OFFLINE') || (item.name !== null && typeof item.name !== 'string')
        || !whole(item.seconds)) throw new Error('Invalid Minecraft identity duration')
      return { key: item.key, mode: item.mode, name: item.name, seconds: item.seconds, servers: decodeServerTimes(item.servers) }
    }),
  }
}

function decodeLeaderboard(value: unknown): ActivityLeaderboard {
  if (!isRecord(value) || !Array.isArray(value.items) || value.items.length > 20) throw new Error('Invalid leaderboard')
  return {
    items: value.items.map((item): ActivityLeaderboard['items'][number] => {
      if (!isRecord(item) || !whole(item.rank) || item.rank === 0 || !whole(item.seconds)
        || (item.displayName !== null && typeof item.displayName !== 'string')) throw new Error('Invalid leaderboard item')
      return { rank: item.rank, displayName: item.displayName, seconds: item.seconds }
    }),
    nextCursor: securityCursor(value.nextCursor),
  }
}

function activityGet<T>(path: string, decode: Decoder<T>, signal: AbortSignal) {
  return requestJson(path, decodeEnvelope(decode), {}, (input, init) =>
    fetch(input, { ...init, signal: AbortSignal.any([signal, init.signal!]) }),
  )
}

function rangeQuery(range: HistoryRange | PlaytimeRange, year: number, scope?: string) {
  const query = new URLSearchParams({ range })
  if (range === 'year') query.set('year', String(year))
  if (scope !== undefined && scope !== 'all') query.set('serverId', scope)
  return query
}

export function activityAccessDenied(error: unknown) {
  return error instanceof ApiFailure && (error.status === 401 || error.status === 403 || error.status === 404)
}

export function fetchActivityOverview(signal: AbortSignal, limit?: number) {
  const query = limit === undefined ? '' : `?limit=${limit}`
  return activityGet(`/api/v1/minecraft/activity/overview${query}`, decodeOverview, signal)
}

export function fetchActivityOnline(scope: string, cursor: string | null, signal: AbortSignal) {
  const query = new URLSearchParams()
  if (scope !== 'all') query.set('serverId', scope)
  if (cursor !== null) query.set('cursor', cursor)
  return activityGet(`/api/v1/minecraft/activity/online${query.size ? `?${query}` : ''}`, decodeOnline, signal)
}

export function fetchActivityParticipation(scope: string, signal: AbortSignal) {
  const query = scope === 'all' ? '' : `?${new URLSearchParams({ serverId: scope })}`
  return activityGet(`/api/v1/minecraft/activity/participation${query}`, decodeParticipation, signal)
}

export function fetchActivityHistory(scope: string, range: HistoryRange, year: number, signal: AbortSignal) {
  return activityGet(`/api/v1/minecraft/activity/history?${rangeQuery(range, year, scope)}`, decodeHistory, signal)
}

export function fetchMyActivity(range: PlaytimeRange, year: number, signal: AbortSignal) {
  return activityGet(`/api/v1/me/playtime?${rangeQuery(range, year)}`, decodePlaytime, signal)
}

export function fetchActivityLeaderboard(scope: string, range: PlaytimeRange, year: number, cursor: string | null, signal: AbortSignal) {
  const query = rangeQuery(range, year, scope)
  if (cursor !== null) query.set('cursor', cursor)
  return activityGet(`/api/v1/minecraft/playtime/leaderboard?${query}`, decodeLeaderboard, signal)
}
