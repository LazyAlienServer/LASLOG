import type { ActivityOverview, ActivityStatus } from './minecraft-activity'

const timeZone = 'Asia/Shanghai'
const dateTime = new Intl.DateTimeFormat('zh-CN', { timeZone, dateStyle: 'medium', timeStyle: 'short' })
const preciseDateTime = new Intl.DateTimeFormat('zh-CN', { timeZone, dateStyle: 'medium', timeStyle: 'medium', hourCycle: 'h23' })
const relative = new Intl.RelativeTimeFormat('zh-CN')
const monthDay = new Intl.DateTimeFormat('zh-CN', { timeZone, month: 'long', day: 'numeric' })
const yearMonthDay = new Intl.DateTimeFormat('zh-CN', { timeZone, year: 'numeric', month: 'long', day: 'numeric' })
const year = new Intl.DateTimeFormat('en', { timeZone, year: 'numeric' })
const shortDate = new Intl.DateTimeFormat('zh-CN', { timeZone, month: 'numeric', day: 'numeric' })
const shortTime = new Intl.DateTimeFormat('zh-CN', { timeZone, month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
const amount = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 })

export const businessYear = () => Number(new Intl.DateTimeFormat('en', { timeZone, year: 'numeric' }).format(new Date()))
export const activityDateTime = (at: string) => dateTime.format(new Date(at))
export const activityShortTime = (at: string, withTime: boolean) => (withTime ? shortTime : shortDate).format(new Date(at))
export function exactActivityTime(at: string) {
  // Validated UTC instants carry up to six fractional digits. Date formatting alone drops them.
  return `${preciseDateTime.format(Date.parse(at))}${at.slice(19, -1)}（上海时间）`
}

export function activityCalendarDate(timestamp: number, reference: number) {
  return (year.format(timestamp) === year.format(reference) ? monthDay : yearMonthDay).format(timestamp)
}

export function activityRelativeLabel(amount: number, unit: 'minute' | 'hour' | 'day') {
  return amount === 0 ? '刚刚' : relative.format(-amount, unit)
}

export function activityInstantLabel(at: string, reference: number, calendarReference = reference) {
  const timestamp = Date.parse(at)
  // Compare below the millisecond boundary without rounding the validated wire instant.
  const fraction = at.length > 24 ? Number(`0.${at.slice(23, -1)}`) : 0
  const age = Math.max(0, reference - timestamp - fraction)
  if (age < 3_600_000) return activityRelativeLabel(Math.floor(age / 60_000), 'minute')
  if (age < 86_400_000) return activityRelativeLabel(Math.floor(age / 3_600_000), 'hour')
  if (age < 604_800_000) return activityRelativeLabel(Math.floor(age / 86_400_000), 'day')
  return activityCalendarDate(timestamp, calendarReference)
}

export const activityNumber = (value: number) => amount.format(value)
export const activityMean = (value: number) => value > 0 && value < 0.01 ? '< 0.01' : activityNumber(value)
export const activityStatuses: Record<ActivityStatus, string> = {
  COMPLETE: '观测完整',
  PARTIAL: '部分观测',
  UNAVAILABLE: '暂无观测',
  NOT_CONFIGURED: '未配置采集',
}

export function activityDuration(seconds: number) {
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor(seconds % 3600 / 60)
  const remainder = seconds % 60
  if (hours) return `${activityNumber(hours)} 小时 ${minutes} 分 ${remainder} 秒`
  if (minutes) return `${minutes} 分 ${remainder} 秒`
  return `${remainder} 秒`
}

export function activityScopes(overview: ActivityOverview) {
  const options = overview.servers.map(server => ({ value: server.serverId, label: server.name }))
  if (overview.overall !== null) options.unshift({ value: 'all', label: '全部服务器' })
  return options
}
