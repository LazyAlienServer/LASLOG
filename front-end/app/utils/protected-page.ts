export const pageInstant = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,6})?Z$/.test(value) && Number.isFinite(Date.parse(value))
export const pageTimeKey = (value: string) => value.slice(0, 19) + value.slice(19, -1).replace('.', '').padEnd(6, '0')
export function protectedCursor(value: unknown): string | null {
  if (value === null) return null
  if (typeof value !== 'string' || !/^[A-Za-z0-9_-]{1,2048}$/.test(value)) throw new Error('Invalid security continuation')
  return value
}
export function protectedPageQuery(cursor: string | null, limit: number) {
  if (!Number.isInteger(limit) || limit < 1 || limit > 100) throw new Error('Invalid page size')
  const checked = protectedCursor(cursor)
  return `?limit=${limit}${checked === null ? '' : `&cursor=${encodeURIComponent(checked)}`}`
}
const localDateTime = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'long', hourCycle: 'h23' })
// Keep the server's fractional seconds; Date only retains milliseconds.
const fractionalSeconds = /\.\d+(?=Z$)/

export function protectedLocalTime(instant: string) {
  const display = localDateTime.format(new Date(instant))
  const fraction = fractionalSeconds.exec(instant)?.[0]
  return fraction ? display.replace(/\d{2}:\d{2}:\d{2}/, time => time + fraction) : display
}

export function protectedLocalTimeParts(instant: string) {
  const fraction = fractionalSeconds.exec(instant)?.[0] ?? ''
  let date = '', clock = ''
  for (const { type, value } of localDateTime.formatToParts(new Date(instant))) {
    if (clock || type === 'hour' || type === 'timeZoneName') clock += type === 'second' ? value + fraction : value
    else date += value
  }
  return { date: date.trimEnd(), clock }
}
