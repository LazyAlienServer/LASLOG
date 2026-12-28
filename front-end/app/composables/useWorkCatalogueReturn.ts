import type { EffectScope } from 'vue'
import type { WorkFilters } from '~/utils/work-catalogue'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'

export type WorkReturn = { source: string; work: string; filters: WorkFilters; top: number }
let remembered: (WorkReturn & { login: Promise<string | null>; position: unknown }) | undefined
let guard: EffectScope | undefined

function clear() {
  remembered = undefined
  guard?.stop()
  guard = undefined
}

export function useWorkCatalogueReturn() {
  const router = useRouter()
  const session = useSession()
  return {
    remember(visit: WorkReturn) {
      clear()
      const current = session.state.value
      if (current.status !== 'authenticated') return
      const sub = current.user.sub
      remembered = { ...visit, login: fetchCurrentBrowserSessionRef().catch(() => null), position: router.options.history.state.position }
      guard = effectScope(true)
      guard.run(() => {
        watch(session.state, (state) => {
          if (state.status === 'checking') return
          if (state.status !== 'authenticated' || state.user.sub !== sub) clear()
        }, { flush: 'sync' })
      })
    },
    destination(work: string) {
      if (remembered?.work === work && router.options.history.state.back === remembered.source) return remembered.source
    },
    returning() {
      return remembered?.source === router.currentRoute.value.fullPath && remembered.position === router.options.history.state.position
    },
    async restore(project?: string, person?: string) {
      const current = remembered
      if (!current || current.source !== router.currentRoute.value.fullPath || current.position !== router.options.history.state.position
        || (project && project !== current.filters.project) || person !== current.filters.person) return
      const [before, now] = await Promise.all([current.login, fetchCurrentBrowserSessionRef().catch(() => null)])
      if (remembered !== current) return
      clear()
      if (before && before === now && current.source === router.currentRoute.value.fullPath) return current
    },
  }
}
