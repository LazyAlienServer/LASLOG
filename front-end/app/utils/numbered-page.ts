import { isRecord } from './api'

export const listPageSizes = [20, 50, 100] as const
export type ListPageSize = typeof listPageSizes[number]
export const maxPage = 2_147_483_647

export function pageNumber(value: unknown, max = maxPage): number | undefined {
  if (typeof value !== 'string' || !/^[1-9][0-9]{0,9}$/.test(value)) return undefined
  const page = Number(value)
  return page <= max ? page : undefined
}

export function lastPage(total: number, limit: number) {
  return Math.max(1, Math.min(maxPage, Math.ceil(total / limit)))
}

export function numberedPage<T>(value: unknown, page: number, limit: number, item: (value: unknown) => T) {
  if (!isRecord(value) || Object.keys(value).length !== 2 || !Array.isArray(value.items)
    || typeof value.total !== 'number' || !Number.isSafeInteger(value.total) || value.total < 0
    || value.items.length !== Math.min(limit, Math.max(0, value.total - (page - 1) * limit))) throw new Error('Invalid numbered page')
  return { items: value.items.map(item), total: value.total }
}
