import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'

export default defineNuxtRouteMiddleware(async (to, from) => {
  if (import.meta.server) return
  const session = useSession()
  const keepTo = to.meta.keepSessionView === true
  const keepFrom = from.meta.keepSessionView === true
  const ordinary = !keepTo && !keepFrom
  const listTransition = ordinary && !!(to.meta.listQuery || from.meta.listQuery)
  const catalogueTransition = ordinary && !!(to.meta.catalogueNavigation || from.meta.catalogueNavigation)
  const samePath = to.path === from.path
  const login = session.state.value
  const listQueryOnly = listTransition && to.meta.listQuery && from.meta.listQuery
  const catalogueQueryOnly = catalogueTransition && to.path === '/works'
    && to.meta.catalogueNavigation && from.meta.catalogueNavigation && to.query.work === from.query.work
  if (samePath && login.status === 'authenticated' && (listQueryOnly || catalogueQueryOnly)) return

  const retained = keepTo || keepFrom ? useProjectViewSession().value : null
  const generation = retained ? ++retained.generation : 0
  const keepBackground = keepTo && !!retained?.reference && retained.path === to.path && samePath
    && login.status === 'authenticated' && login.user.sub === retained.subject
  const state = await session.check({ background: keepBackground || ((listTransition || catalogueTransition) && login.status === 'authenticated') })
  if (retained && keepTo) {
    const current = session.state.value
    const checked = state.status === 'authenticated' && current.status === 'authenticated' && current.user.sub === state.user.sub
    const reference = checked ? await fetchCurrentBrowserSessionRef().catch(() => null) : null
    if (retained.generation !== generation) return
    const subject = checked && session.state.value === current ? current.user.sub : null
    // A login reference controls retention only; entry and owning reads still authorize every load.
    if (!keepBackground || !subject || !reference || subject !== retained.subject || reference !== retained.reference) retained.revision++
    retained.path = to.path
    retained.subject = subject
    retained.reference = subject ? reference : null
  }
  if (state.status === 'anonymous') {
    return navigateTo({ path: '/login', query: { returnTo: to.path } }, { replace: true })
  }
  // Unknown/unavailable stay on the requested page with its blocking state view.
})
