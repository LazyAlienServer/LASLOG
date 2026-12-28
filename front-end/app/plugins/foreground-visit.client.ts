import { requestJson } from '~/utils/api'
import type { Fetcher } from '~/utils/api'
import { fetchProof } from '~/utils/csrf'

const privateFetch: Fetcher = (path, options) => fetch(path, { ...options, referrerPolicy: 'no-referrer' })
const excluded: Record<string, true> = { '/': true, '/login': true, '/signed-out': true, '/onboarding': true, '/minecraft-confirm': true }

export default defineNuxtPlugin((app) => {
  const router = useRouter()
  app.hook('app:mounted', () => {
    const session = app.$session.state
    const account = computed(() => session.value.status === 'authenticated' ? session.value.user.sub : null)
    let finishedPath = router.currentRoute.value.path
    let attemptedFor: string | null = null
    let visit = 0
    function foreground() {
      const route = router.currentRoute.value
      const subject = account.value
      if (!subject || subject === attemptedFor || route.path !== finishedPath || !route.matched.length || Object.hasOwn(excluded, route.path)
        || document.visibilityState !== 'visible' || ('prerendering' in document && document.prerendering === true)) return
      attemptedFor = subject
      const current = ++visit
      void (async () => {
        try {
          const proof = await fetchProof(privateFetch)
          if (current !== visit || subject !== account.value || router.currentRoute.value.path !== route.path
            || document.visibilityState !== 'visible') return
          await requestJson('/api/v1/me/foreground-visit', () => undefined, { method: 'POST', csrf: proof }, privateFetch)
        } catch {
          // Nonessential observation. Do not recheck or replay the write here.
        }
      })()
    }
    const stopAccount = watch(account, () => { visit++; foreground() })
    const stopRoute = app.hook('page:finish', () => {
      if (router.currentRoute.value.path === finishedPath) return
      finishedPath = router.currentRoute.value.path
      attemptedFor = null
      visit++
      foreground()
    })
    app.vueApp.onUnmount(() => { visit++; stopAccount(); stopRoute() })
    foreground()
  })
})
