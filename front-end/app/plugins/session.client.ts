import { onSessionInvalidated } from '~/utils/api'
import { hasOpenContentDraft } from '~/utils/content-draft-store'
import { createSessionController } from '~/utils/session'
import type { SessionState } from '~/utils/session'

export default defineNuxtPlugin((nuxtApp) => {
  const state = shallowRef<SessionState>({ status: 'unknown' })
  const controller = createSessionController(value => { state.value = value })
  const onPageShow = () => {
    const preserveOnNetworkFailure = state.value.status === 'authenticated' && hasOpenContentDraft()
    void controller.check({ background: preserveOnNetworkFailure, preserveOnNetworkFailure })
  }
  const onVisibility = () => {
    if (document.visibilityState !== 'visible') return
    const preserveOnNetworkFailure = state.value.status === 'authenticated' && hasOpenContentDraft()
    const background = preserveOnNetworkFailure || state.value.status === 'authenticated'
      && (location.pathname === '/workspace' || location.pathname === '/activity')
    void controller.check({ background, preserveOnNetworkFailure })
  }
  const stopInvalidation = onSessionInvalidated(() => {
    controller.reset()
    void controller.check()
  })
  window.addEventListener('pageshow', onPageShow)
  document.addEventListener('visibilitychange', onVisibility)
  nuxtApp.vueApp.onUnmount(() => {
    stopInvalidation()
    window.removeEventListener('pageshow', onPageShow)
    document.removeEventListener('visibilitychange', onVisibility)
  })
  return { provide: { session: { state: readonly(state), ...controller } } }
})
