import { ApiFailure } from '~/utils/api'
import { fetchManagementOverview } from '~/utils/management-overview'
import type { ManagementOverview } from '~/utils/management-overview'

type State = { status: 'loading' | 'denied' | 'unavailable' } | { status: 'ready', view: ManagementOverview }

export function useManagementOverview() {
  const session = useSession()
  const account = computed(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null)
  const state = shallowRef<State>({ status: 'loading' })
  let generation = 0

  async function refresh() {
    const version = ++generation
    const principal = account.value
    const resume = session.resumeRevision.value
    state.value = { status: 'loading' }
    if (!principal || session.resuming.value) return
    const current = () => version === generation && principal === account.value
      && !session.resuming.value && resume === session.resumeRevision.value
    try {
      const view = await fetchManagementOverview()
      if (current()) state.value = { status: 'ready', view }
    } catch (error) {
      if (!current()) return
      state.value = { status: error instanceof ApiFailure && error.status === 403 ? 'denied' : 'unavailable' }
    }
  }

  onMounted(() => {
    watch([account, session.resuming, session.resumeRevision], refresh, { immediate: true })
  })
  onBeforeUnmount(() => { generation++ })

  return { state, refresh }
}
