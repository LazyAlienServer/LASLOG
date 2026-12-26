import { onSessionInvalidated } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { lastPage } from '~/utils/numbered-page'
import type { ProjectTaskPage, TaskListFilters } from '~/utils/project-work'

const recentFilters = new Map<string, { scope: string | null, filters: TaskListFilters }>()
let continuityLogin: string | null = null

interface WorkListOptions {
  browserLogin?: () => string | null
  continuity?: () => string | null
  restoreScope?: (login: string) => void
}

export function useProjectWorkList<T>(scope: () => string | null, request: (filters: TaskListFilters, signal: AbortSignal) => Promise<ProjectTaskPage<T>>, { browserLogin, continuity, restoreScope }: WorkListOptions = {}) {
  const session = useSession()
  const { size, set } = useListPageSize()
  const filters = ref<TaskListFilters>({ page: 1, limit: size.value, q: '', sort: 'PRIORITY', state: '', priority: '', due: 'ANY' })
  watch(size, limit => { filters.value = { ...filters.value, limit, page: 1 } }, { flush: 'sync' })
  const { login: verified, failure: loginFailure, refresh: verifyLogin } = useProjectWorkRead(
    () => !browserLogin && session.state.value.status === 'authenticated' ? session.state.value.user.sub : null,
    () => Promise.resolve(true),
  )
  const owner = computed(() => session.state.value.status === 'authenticated' ? (browserLogin ? browserLogin() : verified.value) : null)
  let previousOwner: string | null = null
  let previousScope: string | null = null
  function resetFilters() {
    filters.value = { page: 1, limit: size.value, q: '', sort: 'PRIORITY', state: '', priority: '', due: 'ANY' }
  }
  watch(owner, (current) => {
    if (!current || previousOwner === current) return
    previousOwner = current
    if (continuityLogin !== current) {
      recentFilters.clear()
      continuityLogin = current
      resetFilters()
    }
    restoreScope?.(current)
    const key = continuity?.()
    const stored = key ? recentFilters.get(key) : undefined
    if (stored) filters.value = { ...stored.filters, limit: size.value, page: stored.scope === scope() && stored.filters.limit === size.value ? stored.filters.page : 1 }
    previousScope = scope()
  }, { flush: 'sync' })
  const list = useListQuery((signal) => {
    const key = scope()
    const expected = owner.value
    if (!key || !expected) return
    const current = { ...filters.value }
    return Promise.resolve().then(() => {
      signal.throwIfAborted()
      return request(current, signal)
    }).then(async (result) => {
      if (!signal.aborted && await fetchCurrentBrowserSessionRef() !== expected) throw new Error('Browser login changed')
      return result
    })
  }, () => owner.value)
  const ready = computed(() => list.state.value.status === 'ready')
  const data = computed(() => list.state.value.status === 'idle' ? undefined : list.state.value.data)
  watch(() => ready.value ? data.value?.total : undefined, (total) => {
    if (total === undefined) return
    const last = lastPage(total, size.value)
    if (filters.value.page > last) filters.value = { ...filters.value, page: last }
  })
  watch(scope, (current) => {
    if (current && previousScope !== current) {
      if (filters.value.page > 1) filters.value = { ...filters.value, page: 1 }
      previousScope = current
    }
  }, { flush: 'sync' })
  const stop = onSessionInvalidated(() => {
    previousOwner = null
    continuityLogin = null
    recentFilters.clear()
    resetFilters()
  })
  onScopeDispose(() => {
    stop()
    const key = continuity?.()
    if (key && previousOwner && previousOwner === continuityLogin) {
      recentFilters.delete(key)
      if (recentFilters.size >= 8) {
        const oldest = recentFilters.keys().next().value
        if (oldest !== undefined) recentFilters.delete(oldest)
      }
      recentFilters.set(key, { scope: previousScope, filters: { ...filters.value } })
    }
  })
  return { ...list, data, ready, filters, size, setSize: set, owner, loginFailure, verifyLogin }
}
