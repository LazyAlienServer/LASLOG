export default defineNuxtRouteMiddleware(async (to) => {
  if (import.meta.server) return
  const state = await useSession().check()
  if (state.status === 'anonymous') {
    return navigateTo({ path: '/login', query: { returnTo: to.path } }, { replace: true })
  }
  // Unknown/unavailable stay on the requested page with its blocking state view.
})
