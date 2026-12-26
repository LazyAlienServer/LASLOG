import type { EffectScope } from 'vue'
import type { PeopleRelationship, PeopleSort } from '~/utils/people'

type Selection = { page: number; sort: PeopleSort; relationship: PeopleRelationship | ''; q: string }
type Visit = { selection: Selection; subject: string; location: string; detail: string; position: unknown; scroll: number }
let visit: Visit | undefined
let guard: EffectScope | undefined

function clearVisit() {
  visit = undefined
  guard?.stop()
  guard = undefined
}

export function usePeopleDirectoryReturn() {
  const router = useRouter()
  const session = useSession()
  return {
    remember(selection: Selection, detail: string, location: string) {
      clearVisit()
      const login = session.state.value
      if (login.status !== 'authenticated') return
      const subject = login.user.sub
      visit = { selection, subject, detail, location, position: router.options.history.state.position, scroll: window.scrollY }
      // The one in-memory return survives unmount, but not an invalid or changed login.
      guard = effectScope(true)
      guard.run(() => watch(session.state, (current) => {
        if (current.status === 'checking') return
        if (current.status !== 'authenticated' || current.user.sub !== subject) clearVisit()
      }, { flush: 'sync' }))
    },
    restore() {
      const login = session.state.value
      const current = visit
      clearVisit()
      if (current && login.status === 'authenticated' && current.subject === login.user.sub
        && current.position === router.options.history.state.position && current.location === router.currentRoute.value.fullPath) return current
    },
    previousDirectory() {
      const login = session.state.value
      if (visit && login.status === 'authenticated' && visit.subject === login.user.sub
        && visit.detail === router.currentRoute.value.path && visit.location === router.options.history.state.back) return visit.location
    },
  }
}
