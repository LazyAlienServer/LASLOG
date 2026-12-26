import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { broadcastInboxInvalidation } from '~/utils/inbox-invalidation'
import { readNotification } from '~/utils/notifications'

/** This state lives in the app, not the inbox route; navigating does not cancel a read. */
export function useInboxRead() {
  const pending = useState<{ login: string, ids: string[] } | null>('inbox-optimistic', () => null)
  const revision = useState('inbox-refresh', () => 0)
  const { state: account } = useSession()

  async function markOpened(id: string, sessionRef: string, reconcile?: (success: boolean) => void) {
    if (account.value.status !== 'authenticated') return
    const subject = account.value.user.sub
    if (pending.value?.login === sessionRef && pending.value.ids.includes(id)) return
    pending.value = { login: sessionRef, ids: [...(pending.value?.login === sessionRef ? pending.value.ids : []), id] }
    let success = false
    try {
      // The server also compares this exact browser reference after binding the request.
      await readNotification(id, sessionRef)
      success = true
    }
    catch { /* The destination is independent; only receipt/badge reconciliation may fail. */ }
    finally {
      let same = false
      try {
        if (account.value.status === 'authenticated' && account.value.user.sub === subject)
          same = await fetchCurrentBrowserSessionRef() === sessionRef
      }
      catch { /* Unproven identity cannot consume this result. */ }
      same &&= account.value.status === 'authenticated' && account.value.user.sub === subject
      if (same) {
        if (success) {
          revision.value++
          broadcastInboxInvalidation()
        }
        reconcile?.(success)
      }
      if (pending.value?.login === sessionRef) {
        const ids = pending.value.ids.filter(value => value !== id)
        pending.value = ids.length ? { login: sessionRef, ids } : null
      }
    }
  }

  return { pending: readonly(pending), markOpened }
}
