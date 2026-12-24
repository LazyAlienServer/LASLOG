import { onSessionInvalidated } from '~/utils/api'
import { hasOpenContentDraft } from '~/utils/content-draft-store'
import { createSessionController } from '~/utils/session'
import type { SessionState } from '~/utils/session'

export default defineNuxtPlugin((nuxtApp) => {
  const state = shallowRef<SessionState>({ status: 'unknown' })
  const controller = createSessionController(value => { state.value = value })
  const resuming = ref(false)
  const resumeRevision = ref(0)
  let visibilityGeneration = 0
  let checkingGeneration: number | null = null
  let resumeRequest: Promise<SessionState> | null = null

  function pause() {
    visibilityGeneration++
    resuming.value = true
  }

  async function verifyResume() {
    const current = visibilityGeneration
    if (document.visibilityState !== 'visible' || checkingGeneration === current) return
    checkingGeneration = current
    resuming.value = true
    // A check from before a newer hide/show cycle cannot authorize this resume.
    if (resumeRequest) await resumeRequest
    if (current !== visibilityGeneration) return
    const preserveOnNetworkFailure = state.value.status === 'authenticated' && hasOpenContentDraft()
    const path = location.pathname
    const background = preserveOnNetworkFailure || state.value.status === 'authenticated'
      && (path === '/workspace' || path === '/activity' || path.startsWith('/servers/'))
    const pending = controller.check({ background, preserveOnNetworkFailure })
    resumeRequest = pending
    const result = await pending
    if (resumeRequest === pending) resumeRequest = null
    if (current !== visibilityGeneration) return
    checkingGeneration = null
    if (result.status === 'authenticated') resumeRevision.value++
    // Keep the draft editor available offline, but do not resume background reads
    // using the cached session when the recheck failed.
    resuming.value = preserveOnNetworkFailure && result.status === 'unavailable' && result.error.kind === 'network'
  }

  function recheckIdentity() {
    pause()
    controller.reset()
    resumeRequest = null
    void verifyResume()
  }

  const onPageShow = (event: PageTransitionEvent) => {
    // A restored document may belong to the previous account. Hide it before
    // asking the server; the saved draft remains in that account's storage.
    if (event.persisted) recheckIdentity()
    else void verifyResume()
  }
  const onVisibility = () => {
    if (document.visibilityState === 'visible') void verifyResume()
    else pause()
  }
  const stopInvalidation = onSessionInvalidated(recheckIdentity)
  window.addEventListener('pagehide', pause)
  window.addEventListener('pageshow', onPageShow)
  document.addEventListener('visibilitychange', onVisibility)
  nuxtApp.vueApp.onUnmount(() => {
    visibilityGeneration++
    stopInvalidation()
    window.removeEventListener('pagehide', pause)
    window.removeEventListener('pageshow', onPageShow)
    document.removeEventListener('visibilitychange', onVisibility)
  })
  return { provide: { session: { state: readonly(state), resuming: readonly(resuming), resumeRevision: readonly(resumeRevision), ...controller } } }
})
