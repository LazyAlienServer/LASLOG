import type { RouterConfig } from '@nuxt/schema'

// Confirmation fragments are credentials, never DOM selectors (or diagnostic selector text).
export default <RouterConfig>{
  scrollBehavior(to, _from, savedPosition) {
    if (to.path === '/minecraft-confirm') return { top: 0 }
    if (savedPosition) return savedPosition
    if (to.hash) return { el: to.hash }
    return { top: 0 }
  },
}
