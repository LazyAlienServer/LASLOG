import { isRecord } from './api'
import { activityCalendarDate, activityInstantLabel, activityRelativeLabel } from './activity-display'

export type ActivityTime = { unit: 'MINUTE' | 'HOUR' | 'DAY', amount: number } | { unit: 'DATE', date: string }
export interface ProfileActivity { defaultGameName?: string, playtimeSeconds?: number, lastActive?: ActivityTime }
export interface ProfileGameAccount { mode: 'PREMIUM' | 'OFFLINE', gameName?: string, defaultDisplay: boolean, lastObserved?: ActivityTime, playtimeSeconds?: number }

export function optionalGameName(value: unknown) {
  if (value === undefined) return undefined
  if (typeof value !== 'string' || !/^[A-Za-z0-9_]{1,16}$/.test(value)) throw new Error('Invalid game name')
  return value
}

export function optionalGameSeconds(value: unknown) {
  if (value === undefined) return undefined
  if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) throw new Error('Invalid game duration')
  return value
}

function optionalTime(value: unknown): ActivityTime | undefined {
  if (value === undefined) return undefined
  if (!isRecord(value)) throw new Error('Invalid activity time')
  if (value.unit === 'DATE') {
    if (typeof value.date !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value.date)) throw new Error('Invalid activity date')
    const date = new Date(`${value.date}T00:00:00Z`)
    if (!Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== value.date) throw new Error('Invalid activity date')
    return { unit: value.unit, date: value.date }
  }
  const { unit, amount } = value
  if ((unit !== 'MINUTE' && unit !== 'HOUR' && unit !== 'DAY') || typeof amount !== 'number' || !Number.isInteger(amount)
    || amount < (unit === 'MINUTE' ? 0 : 1) || amount > (unit === 'MINUTE' ? 59 : unit === 'HOUR' ? 23 : 6)) throw new Error('Invalid relative activity time')
  return { unit, amount }
}

export function decodeProfileActivity(value: unknown): ProfileActivity | undefined {
  if (value === undefined) return undefined
  if (!isRecord(value)) throw new Error('Invalid profile activity')
  return { defaultGameName: optionalGameName(value.defaultGameName), playtimeSeconds: optionalGameSeconds(value.playtimeSeconds), lastActive: optionalTime(value.lastActive) }
}

export function decodeProfileGameAccounts(value: unknown): ProfileGameAccount[] {
  if (value === undefined) return []
  if (!Array.isArray(value)) throw new Error('Invalid profile game accounts')
  const accounts = value.map((row): ProfileGameAccount => {
    if (!isRecord(row) || (row.mode !== 'PREMIUM' && row.mode !== 'OFFLINE') || typeof row.defaultDisplay !== 'boolean') throw new Error('Invalid profile game account')
    return { mode: row.mode, gameName: optionalGameName(row.gameName), defaultDisplay: row.defaultDisplay, lastObserved: optionalTime(row.lastObserved), playtimeSeconds: optionalGameSeconds(row.playtimeSeconds) }
  })
  if (accounts.some((row, index) => row.defaultDisplay !== (index === 0))) throw new Error('Invalid displayed default')
  return accounts
}

export function profileActivityTime(value: ActivityTime) {
  if (value.unit === 'DATE') return activityCalendarDate(Date.parse(`${value.date}T00:00:00Z`), Date.now())
  const unit = value.unit === 'MINUTE' ? 'minute' : value.unit === 'HOUR' ? 'hour' : 'day'
  return activityRelativeLabel(value.amount, unit)
}

export function bindingObservationTime(at: string, observedAt: string) {
  return activityInstantLabel(at, Date.parse(observedAt), Date.now())
}

export function gameDuration(seconds: number) {
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor(seconds / 60) % 60
  return hours ? `${hours.toLocaleString('zh-CN')} 小时${minutes ? ` ${minutes} 分钟` : ''}` : minutes ? `${minutes} 分钟` : `${seconds} 秒`
}
