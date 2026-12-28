import { onBeforeRouteLeave, onBeforeRouteUpdate } from 'vue-router'
import type { RouteLocationNormalized } from 'vue-router'

export function useProjectWorkDraftGuard(dirty: () => boolean, allowsUpdate?: (to: RouteLocationNormalized, from: RouteLocationNormalized) => boolean) {
  function confirmLeave() {
    return !dirty() || window.confirm('还有未保存的编辑或未确认的提交结果。确定离开？')
  }
  onBeforeRouteLeave(confirmLeave)
  onBeforeRouteUpdate((to, from) => allowsUpdate?.(to, from) || confirmLeave())
  function beforeUnload(event: BeforeUnloadEvent) {
    if (!dirty()) return
    event.preventDefault()
    event.returnValue = true
  }
  onMounted(() => window.addEventListener('beforeunload', beforeUnload))
  onBeforeUnmount(() => window.removeEventListener('beforeunload', beforeUnload))
  return confirmLeave
}
