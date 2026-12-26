import { ApiFailure } from '~/utils/api'

export type ListRead<T> =
  | { status: 'idle' }
  | { status: 'loading' | 'error'; mode: 'first' | 'filter' | 'append' | 'refresh'; data?: T; error?: unknown }
  | { status: 'ready'; data: T }

export function useListQuery<T>(
  request: (signal: AbortSignal) => Promise<T> | undefined,
  login?: () => string | null,
) {
  const state = shallowRef<ListRead<T>>({ status: 'idle' })
  const attempt = ref(0)
  let handledAttempt = 0
  let refreshedData: T | undefined
  let active: AbortController | undefined
  let started = false

  function start(read: typeof request, mode: 'first' | 'filter' | 'append' | 'refresh', owner: string | null | undefined, data?: T) {
    active?.abort()
    const controller = new AbortController()
    active = controller
    const result = read(controller.signal)
    if (!result) {
      state.value = { status: 'idle' }
      return
    }
    started = true
    state.value = { status: 'loading', mode, data }
    const current = () => !controller.signal.aborted && login?.() === owner
    void result.then(
      (data) => { if (current()) state.value = { status: 'ready', data } },
      (error: unknown) => {
        if (!current()) return
        const denied = error instanceof ApiFailure && [401, 403, 404].includes(error.status ?? 0)
        state.value = { status: 'error', mode, data: denied ? undefined : data, error }
      },
    )
  }

  function clear() {
    active?.abort()
    started = false
    refreshedData = undefined
    state.value = { status: 'idle' }
  }

  if (login) watch(login, clear, { flush: 'sync' })
  watchEffect(() => {
    const revision = attempt.value
    const owner = login?.()
    if (owner === null) return
    const isRefresh = revision !== handledAttempt
    handledAttempt = revision
    const retained = isRefresh ? refreshedData : undefined
    refreshedData = undefined
    start(request, isRefresh ? 'refresh' : started ? 'filter' : 'first', owner, retained)
  })
  onScopeDispose(() => active?.abort())

  return {
    state: computed(() => state.value),
    refresh() {
      const current = state.value
      refreshedData = current.status === 'idle' ? undefined : current.data
      attempt.value++
    },
    append(read: (current: T, signal: AbortSignal) => Promise<T>) {
      const owner = login?.()
      const current = state.value
      if (owner === null || (current.status !== 'ready' && current.status !== 'error') || current.data === undefined) return
      const snapshot = current.data
      start(signal => read(snapshot, signal), 'append', owner, snapshot)
    },
  }
}
