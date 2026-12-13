import { onScopeDispose, ref } from 'vue'

// One explicit request per panel. A reset releases the controls without letting a
// late response (including its finally block) touch the next inspection.
export function usePanelRequest() {
  const busy = ref(false)
  const error = ref('')
  let generation = 0

  function reset() {
    generation++
    busy.value = false
    error.value = ''
  }

  async function run<T>(request: (isCurrent: () => boolean) => Promise<T>, apply: (result: T) => void, fail: (cause: unknown) => void) {
    if (busy.value) return
    const current = generation
    busy.value = true
    error.value = ''
    try {
      const result = await request(() => current === generation)
      if (current === generation) apply(result)
    } catch (cause) {
      if (current === generation) fail(cause)
    } finally {
      if (current === generation) busy.value = false
    }
  }

  onScopeDispose(reset)
  return { busy, error, run, reset }
}
