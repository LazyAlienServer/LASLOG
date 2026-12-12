import { onSessionInvalidated } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import type { SessionState } from '~/utils/session'
import type { ComputedRef } from 'vue'

export interface BrowserCommandRecovery<T> {
  pending: ComputedRef<{ sessionRef: string, command: T } | null>
  checking: ComputedRef<boolean>
  remember: (sessionRef: string, command: T) => boolean
  revalidate: () => Promise<boolean>
  clear: (command?: T) => void
}

// The page owns only the original command; the authenticated child panels still unmount.
export function useBrowserCommandRecovery<T>(): BrowserCommandRecovery<T> {
  const session = useSession()
  const held = shallowRef<{ subject: string, sessionRef: string, command: T } | null>(null)
  const verified = shallowRef<SessionState | null>(null)
  const pending = computed(() => verified.value === session.state.value ? held.value : null)
  const checking = computed(() => held.value !== null && pending.value === null)

  function clear(command?: T) {
    if (command !== undefined && held.value?.command !== command) return
    held.value = null
    verified.value = null
  }

  function remember(sessionRef: string, command: T) {
    const state = session.state.value
    if (state.status !== 'authenticated') return false
    held.value = { subject: state.user.sub, sessionRef, command }
    verified.value = state
    return true
  }

  async function revalidate() {
    verified.value = null
    const original = held.value
    const state = session.state.value
    if (!original || state.status === 'checking') return false
    if (state.status !== 'authenticated' || state.user.sub !== original.subject) { clear(); return false }

    let currentRef: string | null = null
    try { currentRef = await fetchCurrentBrowserSessionRef() }
    catch { /* Without a current reference the original command cannot be restored. */ }
    if (session.state.value !== state || held.value !== original) return false
    if (currentRef !== original.sessionRef) { clear(); return false }
    verified.value = state
    return true
  }

  watch(session.state, () => { void revalidate() }, { flush: 'sync' })
  const stopInvalidation = onSessionInvalidated(() => clear())
  onScopeDispose(() => { stopInvalidation(); clear() })
  return { pending, checking, remember, revalidate, clear }
}
