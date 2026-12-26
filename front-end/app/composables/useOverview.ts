import { ApiFailure } from '~/utils/api'
import { fetchOverview } from '~/utils/overview'
import type { Overview } from '~/utils/overview'
import { isManagementOverviewPath } from '~/utils/workspace-navigation'

function sameAuthority(a: Overview['entry'], b: Overview['entry']) {
  return a.principalId === b.principalId && a.relationship === b.relationship
    && a.administrator === b.administrator && a.initialization.state === b.initialization.state
}

export function useOverview() {
  const state = useState<Overview | null>('overview', () => null)
  const busy = useState('overview-loading', () => false)
  const sequence = useState('overview-sequence', () => 0)
  const serversBusy = useState('overview-servers-loading', () => false)
  const serversSequence = useState('overview-servers-sequence', () => 0)
  const serversRevision = useState('overview-servers-revision', () => 0)
  const session = useSession()
  const route = useRoute()
  const reset = () => {
    sequence.value++
    serversSequence.value++
    state.value = null
    busy.value = false
    serversBusy.value = false
  }
  async function refresh({ background = false } = {}) {
    if (!background) reset()
    const login = session.state.value
    const path = route.path
    if (isManagementOverviewPath(path)) {
      if (background) reset()
      return
    }
    if (login.status !== 'authenticated' || session.resuming.value || ['/minecraft-confirm', '/login', '/signed-out', '/', '/setup'].includes(path)) {
      return
    }
    const ticket = ++sequence.value
    const resume = session.resumeRevision.value
    const serversAtStart = serversRevision.value
    const stillCurrent = () => {
      const current = session.state.value
      return ticket === sequence.value && path === route.path
        && !session.resuming.value && resume === session.resumeRevision.value
        && current.status === 'authenticated' && current.user.sub === login.user.sub
    }
    busy.value = true
    try {
      const result = await fetchOverview(path === '/workspace' ? undefined : 'MANAGEMENT')
      if (!stillCurrent()) return
      const visible = state.value
      // An overlapping home read must not restore a pre-command server summary.
      if (visible && path === '/workspace' && serversAtStart !== serversRevision.value
        && sameAuthority(visible.entry, result.entry)) result.sections.SERVERS = visible.sections.SERVERS
      state.value = result
    } catch {
      // A failed identity or scope check cannot leave a previously available card visible.
      if (stillCurrent()) reset()
    } finally {
      if (ticket === sequence.value) busy.value = false
    }
  }
  async function refreshServers() {
    const login = session.state.value
    const entry = state.value?.entry
    if (route.path !== '/workspace' || login.status !== 'authenticated' || session.resuming.value
      || entry?.initialization.state !== 'READY') return
    const resume = session.resumeRevision.value
    const ticket = ++serversSequence.value
    const stillCurrent = () => {
      const current = session.state.value
      return ticket === serversSequence.value && route.path === '/workspace'
        && !session.resuming.value && session.resumeRevision.value === resume
        && current.status === 'authenticated' && current.user.sub === login.user.sub
        && state.value && sameAuthority(state.value.entry, entry) ? state.value : null
    }
    const apply = (current: Overview, block: Overview['sections']['SERVERS']) => {
      serversRevision.value++
      current.sections.SERVERS = block
    }
    serversBusy.value = true
    try {
      const result = await fetchOverview('SERVERS')
      const current = stillCurrent()
      if (!current) return
      if (!sameAuthority(result.entry, entry)) {
        // Other sections were read under different authority and cannot be reused.
        reset()
        return
      }
      apply(current, result.sections.SERVERS)
    } catch (error) {
      const current = stillCurrent()
      if (!current) return
      if (error instanceof ApiFailure) {
        if (error.status === 401 || error.code === 'PLATFORM_ACCESS_SUSPENDED' || error.code === 'SSO_ACCESS_DENIED') {
          reset()
          return
        }
        if (error.status === 403) {
          apply(current, { status: 'RESTRICTED', items: [] })
          return
        }
      }
      apply(current, { status: 'UNAVAILABLE', items: [] })
    } finally {
      if (ticket === serversSequence.value) serversBusy.value = false
    }
  }
  function canManage(scope: 'SERVER' | 'PROJECT' | 'PLATFORM') {
    if (session.state.value.status !== 'authenticated' || session.resuming.value || busy.value) return false
    const view = state.value
    const block = view?.sections.MANAGEMENT
    if (!view || view.entry.relationship !== 'MEMBER' || block?.status !== 'DATA') return false
    if (view.entry.administrator) return block.items.some(item => item.title === 'PLATFORM')
    return scope !== 'PLATFORM' && block.items.some(item => item.title === scope)
  }
  return { state, busy, refresh, reset, canManage, serversBusy, refreshServers }
}
