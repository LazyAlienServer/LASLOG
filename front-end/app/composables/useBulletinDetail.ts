import { onBeforeRouteUpdate } from 'vue-router'
import type { BulletinDomain } from '~/utils/bulletins'

export function useBulletinDetail(domain: BulletinDomain) {
  const route = useRoute()
  const key = domain === 'announcements' ? 'id' : 'poll'
  const detail = ref<HTMLElement | null>(null)
  let returnPosition: { top: number, focus: HTMLElement | null } | undefined

  function location(id?: string, mode?: 'manage') {
    return { path: route.path, query: { ...route.query, [key]: id, ...(mode ? { view: mode } : {}) } }
  }

  onBeforeRouteUpdate((to, from) => {
    if (to.path !== from.path) return
    if (!from.query[key] && to.query[key]) {
      returnPosition = { top: window.scrollY, focus: document.activeElement instanceof HTMLElement ? document.activeElement : null }
    }
    else if (from.query[key] && !to.query[key] && returnPosition) {
      const { top, focus } = returnPosition
      returnPosition = undefined
      void nextTick(() => requestAnimationFrame(() => requestAnimationFrame(() => {
        window.scrollTo({ top, behavior: 'instant' })
        if (focus?.isConnected) focus.focus({ preventScroll: true })
      })))
    }
  })
  watch(detail, (element) => {
    if (element && returnPosition) requestAnimationFrame(() => {
      if (detail.value !== element) return
      element.focus()
      element.scrollIntoView({ block: 'start', behavior: 'instant' })
    })
  })

  return { detail, location }
}
