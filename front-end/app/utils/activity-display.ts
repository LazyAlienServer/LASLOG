import type { ActivityOverview, ActivityStatus } from './minecraft-activity'

const timeZone = 'Asia/Shanghai'
const dateTime = new Intl.DateTimeFormat('zh-CN', { timeZone, dateStyle: 'medium', timeStyle: 'short' })
const shortDate = new Intl.DateTimeFormat('zh-CN', { timeZone, month: 'numeric', day: 'numeric' })
const shortTime = new Intl.DateTimeFormat('zh-CN', { timeZone, month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
const amount = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 })

export const businessYear = () => Number(new Intl.DateTimeFormat('en', { timeZone, year: 'numeric' }).format(new Date()))
export const activityDateTime = (at: string) => dateTime.format(new Date(at))
export const activityShortTime = (at: string, withTime: boolean) => (withTime ? shortTime : shortDate).format(new Date(at))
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
