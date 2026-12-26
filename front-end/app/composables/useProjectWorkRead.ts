import { onSessionInvalidated } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'

// A scope change clears protected data synchronously. A refresh may retain the
// current view, but it cannot authorize actions until the fresh read settles.
export function useProjectWorkRead<T>(scope: () => string | null, read: (key: string, signal: AbortSignal) => Promise<T>) {
  const session = useSession()
  const view = useProjectViewSession()
  const ownership = () => session.state.value.status === 'authenticated' && !session.resuming.value
    ? `${session.state.value.user.sub}:${view.value.revision}` : null
  const data = shallowRef<T | null>(null)
  const failure = shallowRef<unknown>(null)
  const loading = ref(false)
  const login = ref<string | null>(null)
  let active: AbortController | undefined
  function clear() {
    active?.abort()
    active = undefined
    data.value = null
    failure.value = null
    loading.value = false
    login.value = null
  }
  async function refresh(retain = true) {
    if (!retain) clear()
    const owner = ownership()
    const key = scope()
    if (!key || !owner) return
    active?.abort()
    const controller = new AbortController()
    active = controller
    loading.value = true
    login.value = null
    failure.value = null
    const current = () => !controller.signal.aborted && owner === ownership() && key === scope()
    try {
      const sessionRef = await fetchCurrentBrowserSessionRef()
      if (!current()) return
      const result = await read(key, controller.signal)
      if (!current()) return
      const after = await fetchCurrentBrowserSessionRef()
      if (!current()) return
      if (sessionRef !== after) throw new Error('Browser login changed')
      data.value = result
      login.value = sessionRef
    } catch (cause) {
      if (!current()) return
      data.value = null
      failure.value = cause
    } finally {
      if (current()) loading.value = false
    }
  }
  const stop = onSessionInvalidated(clear)
  onScopeDispose(() => { stop(); clear() })
  watch([scope, ownership], clear, { flush: 'sync' })
  onMounted(() => watch([scope, ownership], () => { void refresh(false) }, { immediate: true }))
  return { data, failure, loading, login, refresh }
}
