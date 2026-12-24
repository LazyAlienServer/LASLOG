import { ApiFailure } from '~/utils/api'

const policies = {
  high: { interval: 15_000, threshold: 3 },
  regular: { interval: 60_000, threshold: 2 },
  low: { interval: 300_000, threshold: 2 },
  manual: { interval: Infinity, threshold: 1 },
} as const
const transientStatuses = new Set([408, 429, 500, 502, 503, 504])
const unconfirmedAccess = ['AUTHENTICATION_STATE_UNAVAILABLE', 'SSO_STATE_UNAVAILABLE', 'AUTHORIZATION_STATE_UNAVAILABLE']

function transient(error: unknown) {
  if (!(error instanceof ApiFailure)) return false
  if (error.kind === 'network') return true
  return error.kind === 'http' && error.status !== null && transientStatuses.has(error.status)
    && (error.code === null || !unconfirmedAccess.includes(error.code))
}

export function useVisibleRefresh<T>(options: {
  // undefined: a recheck is pending; null: no confirmed scope. A changed key discards the old snapshot.
  key: () => string | null | undefined
  paused: () => boolean
  policy: keyof typeof policies
  read: (signal: AbortSignal) => Promise<T>
  refreshOnResume?: boolean
}) {
  const { interval, threshold } = policies[options.policy]
  const visible = ref(false)
  const active = computed(() => visible.value && !options.paused() && !!options.key())
  const data = shallowRef<T | null>(null)
  const failure = shallowRef<{ cause: unknown } | null>(null)
  const failures = ref(0)
  const lastSuccess = ref<number | null>(null)
  const pending = ref(false)
  let scope: string | null = null
  let nextRead = 0
  let timer: number | undefined
  let flight: AbortController | undefined

  function stop() {
    clearTimeout(timer)
    if (flight) {
      flight.abort()
      flight = undefined
      pending.value = false
    }
  }

  function discard() {
    stop()
    nextRead = 0
    lastSuccess.value = null
    data.value = null
    failure.value = null
    failures.value = 0
  }

  function current(request: AbortController) {
    return flight === request && active.value && scope === options.key()
  }

  function schedule() {
    clearTimeout(timer)
    if (!active.value || flight || nextRead === Infinity) return
    const remaining = nextRead - Date.now()
    if (remaining <= 0) void refresh()
    else timer = window.setTimeout(schedule, remaining)
  }

  async function refresh() {
    if (!active.value || flight || scope !== options.key()) return
    clearTimeout(timer)
    const request = new AbortController()
    flight = request
    pending.value = true
    try {
      const result = await options.read(request.signal)
      if (!current(request)) return
      data.value = result
      lastSuccess.value = Date.now()
      failure.value = null
      failures.value = 0
      nextRead = lastSuccess.value + interval
    } catch (cause) {
      if (!current(request)) return
      if (!transient(cause)) {
        data.value = null
        lastSuccess.value = null
        failures.value = 0
        failure.value = { cause }
        nextRead = Infinity
      } else {
        failures.value++
        if (lastSuccess.value === null) failure.value = { cause }
        nextRead = Date.now() + interval * 2 ** Math.min(2, Math.max(0, failures.value - threshold + 1))
      }
    } finally {
      if (flight === request) {
        flight = undefined
        pending.value = false
        schedule()
      }
    }
  }

  watch([options.key, active], ([key, running]) => {
    if (key !== undefined && key !== scope) {
      scope = key
      discard()
    }
    if (!running) stop()
    else schedule()
  })

  function visibilityChanged() {
    visible.value = document.visibilityState === 'visible'
    if (!visible.value) stop()
    else if (options.refreshOnResume && nextRead !== Infinity) nextRead = 0
  }

  onMounted(() => {
    document.addEventListener('visibilitychange', visibilityChanged)
    visibilityChanged()
  })
  onBeforeUnmount(() => {
    visible.value = false
    stop()
    document.removeEventListener('visibilitychange', visibilityChanged)
  })

  return {
    active, data, failure, lastSuccess, pending, refresh,
    stale: computed(() => lastSuccess.value !== null && failures.value >= threshold),
    invalidate() {
      // A read started before the write cannot satisfy this invalidation.
      discard()
      schedule()
    },
  }
}
