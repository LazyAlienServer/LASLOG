import { normalizeServerText } from '~/utils/servers'

// Keep the original key across a failed create and an explicit list refresh,
// even while the platform-only form is unmounted.
export function useServerCreation() {
  const name = ref('')
  const summary = ref('')
  const confirmed = ref(false)
  let key: string | null = null

  const valid = computed(() => {
    try {
      normalizeServerText(name.value, 64, true, false)
      normalizeServerText(summary.value, 500, false, true)
      return true
    } catch {
      return false
    }
  })

  function reset() {
    name.value = ''
    summary.value = ''
    confirmed.value = false
    key = null
  }

  function prepare() {
    if (!confirmed.value || !valid.value) return null
    confirmed.value = false
    key ??= crypto.randomUUID()
    return { name: name.value, summary: summary.value, key }
  }

  watch([name, summary], () => {
    confirmed.value = false
    key = null
  }, { flush: 'sync' })

  return { name, summary, valid, confirmed, prepare, reset }
}
