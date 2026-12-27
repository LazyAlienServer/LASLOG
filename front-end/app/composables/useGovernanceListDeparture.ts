import { isNavigationFailure, NavigationFailureType, onBeforeRouteLeave } from 'vue-router'

export function useGovernanceListDeparture() {
  const router = useRouter()
  const departing = shallowRef<object>()
  const attempted = new WeakSet<object>()
  const accessRevision = ref(0)

  // The page survives the session check even when its authorized slot does not.
  onBeforeRouteLeave((to) => {
    attempted.add(to)
    departing.value = to
  })

  function restore(to: object, fromPath: string) {
    if (!departing.value || router.currentRoute.value.path !== fromPath) return
    if (to !== departing.value && attempted.has(to)) return
    accessRevision.value++
    departing.value = undefined
  }

  const stopAfter = router.afterEach((to, from, failure) => {
    // A canceled attempt has a successor; let that navigation settle first.
    if (!isNavigationFailure(failure, NavigationFailureType.cancelled)) restore(to, from.path)
  })
  const stopError = router.onError((_error, to, from) => restore(to, from.path))
  onScopeDispose(() => { stopAfter(); stopError() })

  return { departing, accessRevision }
}
