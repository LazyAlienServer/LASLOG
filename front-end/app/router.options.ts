import type { RouterConfig } from '@nuxt/schema'

// Confirmation fragments are credentials, never DOM selectors (or diagnostic selector text).
export default <RouterConfig>{
  scrollBehavior(to, _from, savedPosition) {
    if (to.path === '/minecraft-confirm') return { top: 0 }
    if (savedPosition) return savedPosition
    if (to.hash) {
      // Protected article headings can mount after routing; the reader resolves those once available.
      const heading = document.getElementById(to.hash.slice(1))
      if (heading) return { el: heading }
    }
    return { top: 0 }
  },
}
