import { onSessionInvalidated } from '~/utils/api'
import { createSessionController } from '~/utils/session'
import type { SessionState } from '~/utils/session'

export default defineNuxtPlugin((nuxtApp) => {
  const state = shallowRef<SessionState>({ status: 'unknown' })
  const controller = createSessionController(value => { state.value = value })
  const onPageShow = () => { void controller.check() }
  const onVisibility = () => { if (document.visibilityState === 'visible') void controller.check() }
  const stopInvalidation = onSessionInvalidated(() => { void controller.check() })
  window.addEventListener('pageshow', onPageShow)
  document.addEventListener('visibilitychange', onVisibility)
  nuxtApp.vueApp.onUnmount(() => {
    stopInvalidation()
    window.removeEventListener('pageshow', onPageShow)
    document.removeEventListener('visibilitychange', onVisibility)
  })
  return { provide: { session: { state: readonly(state), ...controller } } }
})
