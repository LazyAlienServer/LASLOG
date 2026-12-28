import { adminReference } from '~/utils/admin-history'

export default defineNuxtRouteMiddleware(to => {
  const selection = to.query.principalId
  if (selection !== 'me' && !adminReference(selection)) return
  const { q, relationship, state, tab } = to.query
  return navigateTo({ path: `/admin/members/${selection}`, query: { q, relationship, state, tab } }, { replace: true })
})
