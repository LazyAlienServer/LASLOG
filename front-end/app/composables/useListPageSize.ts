import { listPageSizes } from '~/utils/numbered-page'
import type { ListPageSize } from '~/utils/numbered-page'

const storageKey = 'laslog.list-page-size'

export function useListPageSize() {
  const size = useState<ListPageSize>('list-page-size', () => {
    try {
      const stored = window.localStorage.getItem(storageKey)
      return listPageSizes.find(value => String(value) === stored) ?? 20
    } catch {
      return 20
    }
  })
  function set(value: ListPageSize) {
    size.value = value
    try { window.localStorage.setItem(storageKey, String(value)) }
    catch { /* The current visit can still use the selected size. */ }
  }
  return { size: readonly(size), set }
}
