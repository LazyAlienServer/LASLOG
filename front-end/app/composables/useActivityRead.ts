type ActivityRead<T> = { status: 'idle' | 'loading' } | { status: 'ready', data: T } | { status: 'error', error: unknown }

export function useActivityRead<T>(request: (signal: AbortSignal) => Promise<T> | undefined) {
  const state = shallowRef<ActivityRead<T>>({ status: 'idle' })
  const attempt = ref(0)
  watchEffect((cleanup) => {
    // Retry a current selection, not a captured URL or a superseded identity.
    void attempt.value
    const controller = new AbortController()
    cleanup(() => controller.abort())
    const result = request(controller.signal)
    if (!result) {
      state.value = { status: 'idle' }
      return
    }
    state.value = { status: 'loading' }
    void result.then(
      (data) => { if (!controller.signal.aborted) state.value = { status: 'ready', data } },
      (error: unknown) => { if (!controller.signal.aborted) state.value = { status: 'error', error } },
    )
  })
  return { state, retry: () => { attempt.value++ } }
}
