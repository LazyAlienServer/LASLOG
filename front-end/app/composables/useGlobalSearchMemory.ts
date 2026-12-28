import type { ComputedRef, InjectionKey } from 'vue'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import type { SearchSection } from '~/utils/global-search'
import type { SessionState } from '~/utils/session'

interface Handoff { section: SearchSection, term: string, login: string }

interface GlobalSearchMemory {
  verify(fresh?: boolean): Promise<string | null>
  clear(): void
  recent: ComputedRef<string[]>
  remember(term: string): void
  forget(term?: string): void
  login: ComputedRef<string | null>
  handoff: ComputedRef<Handoff | null>
  send(section: SearchSection, term: string): Handoff | null
  take(entry: Handoff): string | null
  discard(entry: Handoff): void
}

function createSearchMemory(): GlobalSearchMemory {
  const session = useSession()
  const history = ref<string[]>([])
  const handoff = shallowRef<Handoff | null>(null)
  const verified = shallowRef<{ state: SessionState, login: string } | null>(null)
  const login = computed(() => !session.resuming.value && verified.value?.state === session.state.value ? verified.value.login : null)
  const recent = computed(() => login.value ? history.value : [])
  let owner: { subject: string, login: string } | null = null
  let flight: { state: SessionState, promise: Promise<string | null> } | null = null
  let checkedState: SessionState | null = null
  let generation = 0

  function clear() {
    generation++
    history.value = []
    handoff.value = null
    owner = null
    verified.value = null
    checkedState = null
    flight = null
  }

  watch([session.state, session.resuming], ([state, resuming]) => {
    if (state.status !== 'authenticated' && state.status !== 'checking'
      || state.status === 'authenticated' && owner && state.user.sub !== owner.subject) {
      clear()
      return
    }
    if (resuming || checkedState !== state) {
      generation++
      verified.value = null
      flight = null
    }
  }, { flush: 'sync' })

  async function verify(fresh = false): Promise<string | null> {
    const state = session.state.value
    if (state.status !== 'authenticated' || session.resuming.value) return null
    if (!fresh && login.value) return login.value
    if (flight?.state === state) return flight.promise
    checkedState = state
    const current = generation
    const pending = fetchCurrentBrowserSessionRef().then((reference) => {
      if (current !== generation || session.state.value !== state || session.resuming.value) return null
      if (owner?.login !== reference || owner.subject !== state.user.sub) {
        history.value = []
        handoff.value = null
      }
      owner = { login: reference, subject: state.user.sub }
      verified.value = { login: reference, state }
      return reference
    }, () => {
      if (current === generation) clear()
      return null
    }).finally(() => { if (flight?.promise === pending) flight = null })
    flight = { state, promise: pending }
    return pending
  }

  function remember(term: string) {
    if (login.value) history.value = [term, ...history.value.filter(saved => saved !== term)].slice(0, 10)
  }

  function forget(term?: string) {
    if (login.value) history.value = term === undefined ? [] : history.value.filter(saved => saved !== term)
  }

  function send(section: SearchSection, term: string) {
    if (!login.value) return null
    const entry = { section, term, login: login.value }
    handoff.value = entry
    return entry
  }

  function take(entry: Handoff) {
    if (entry !== handoff.value || login.value !== entry.login) return null
    handoff.value = null
    return entry.term
  }

  function discard(entry: Handoff) {
    if (entry === handoff.value) handoff.value = null
  }

  return { verify, clear, recent, remember, forget, login, handoff: computed(() => handoff.value), send, take, discard }
}

const key: InjectionKey<GlobalSearchMemory> = Symbol('global search memory')

export function provideGlobalSearchMemory() {
  provide(key, createSearchMemory())
}

export function useGlobalSearchMemory() {
  const memory = inject(key)
  if (!memory) throw new Error('Global search memory is not provided by the application shell')
  return memory
}
