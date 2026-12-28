import { ApiFailure } from '~/utils/api'

const interval = 3_000
const duration = 30_000

export function useExecutionCheck<T, S>(options: {
  target: () => object | string
  initial: () => S | undefined
  status: (receipt: T) => S
  pending: (state: S | undefined) => boolean
  read: (signal: AbortSignal) => Promise<T>
  section?: () => string | undefined
}) {
  const session = useSession()
  const router = useRouter()
  const { state: overview } = useOverview()
  const result = shallowRef<T | null>(null)
  const busy = ref(false)
  const error = ref(false)
  const allowed = ref(session.state.value.status === 'authenticated')
  const checking = ref(false)
  const state = computed(() => allowed.value && !error.value
    ? (result.value === null ? options.initial() : options.status(result.value))
    : undefined)
  let next: number | undefined
  let limit: number | undefined
  let deadline = 0
  let flight: AbortController | undefined
  let mounted = false

  function stop() {
    clearTimeout(next)
    clearTimeout(limit)
    checking.value = false
    flight?.abort()
    flight = undefined
    busy.value = false
  }

  function visible() {
    return mounted && allowed.value && document.visibilityState === 'visible'
  }

  async function inspect() {
    if (!visible() || flight) return
    clearTimeout(next)
    const request = new AbortController()
    flight = request
    busy.value = true
    try {
      const receipt = await options.read(request.signal)
      if (flight !== request) return
      result.value = receipt
      error.value = false
      if (!options.pending(options.status(receipt))) stop()
    } catch (failure) {
      if (flight !== request) return
      result.value = null
      error.value = true
      if (failure instanceof ApiFailure && (
        [401, 403, 404].includes(failure.status ?? 0)
        || failure.code === 'AUTHENTICATION_STATE_UNAVAILABLE'
        || failure.code === 'AUTHORIZATION_STATE_UNAVAILABLE'
        || failure.code === 'SSO_STATE_UNAVAILABLE'
      )) stop()
    } finally {
      if (flight === request) {
        flight = undefined
        busy.value = false
        if (checking.value) next = window.setTimeout(poll, interval)
      }
    }
  }

  function poll() {
    if (checking.value && performance.now() < deadline) void inspect()
    else stop()
  }

  function start() {
    stop()
    result.value = null
    error.value = false
    if (!visible() || !options.pending(options.initial())) return
    checking.value = true
    deadline = performance.now() + duration
    limit = window.setTimeout(stop, duration)
    next = window.setTimeout(poll, interval)
  }

  function revoke() {
    allowed.value = false
    result.value = null
    error.value = false
    stop()
  }

  function visibilityChanged() {
    if (document.visibilityState !== 'visible') stop()
  }

  watch([options.target, options.initial], start, { flush: 'sync' })
  if (options.section) watch(options.section, stop, { flush: 'sync' })
  watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, revoke, { flush: 'sync' })
  watch(() => router.currentRoute.value.fullPath, revoke, { flush: 'sync' })
  watch(() => {
    const entry = overview.value?.entry
    return entry && `${entry.principalId}:${entry.relationship}:${entry.administrator}:${entry.revision}`
  }, (scope, before) => { if (before && scope !== before) revoke() }, { flush: 'sync' })
  onMounted(() => {
    mounted = true
    document.addEventListener('visibilitychange', visibilityChanged)
    window.addEventListener('pagehide', stop)
    start()
  })
  onBeforeUnmount(() => {
    mounted = false
    stop()
    document.removeEventListener('visibilitychange', visibilityChanged)
    window.removeEventListener('pagehide', stop)
  })
  return { result, state, checking, busy, error, allowed, inspect }
}
