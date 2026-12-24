import { fetchOverview } from '~/utils/overview'
import type { Overview } from '~/utils/overview'

export function useOverview() {
  const state = useState<Overview | null>('overview', () => null)
  const busy = useState('overview-loading', () => false)
  const sequence = useState('overview-sequence', () => 0)
  const session = useSession()
  const route = useRoute()
  const reset = () => { sequence.value++; state.value = null; busy.value = false }
  async function refresh({ background = false } = {}) {
    if (!background) reset()
    const login = session.state.value
    const path = route.path
    if (login.status !== 'authenticated' || ['/minecraft-confirm', '/login', '/signed-out', '/', '/setup'].includes(path)) return
    const ticket = ++sequence.value
    busy.value = true
    try {
      const result = await fetchOverview(path !== '/workspace')
      const current = session.state.value
      if (ticket === sequence.value && path === route.path && current.status === 'authenticated' && current.user.sub === login.user.sub) state.value = result
    } catch {
      // A failed identity or scope check cannot leave a previously available card visible.
      if (ticket === sequence.value) state.value = null
    } finally {
      if (ticket === sequence.value) busy.value = false
    }
  }
  function canManage(scope: 'SERVER' | 'PROJECT' | 'PLATFORM') {
    const view = state.value
    const block = view?.sections.MANAGEMENT
    if (!view || view.entry.relationship !== 'MEMBER' || block?.status !== 'DATA') return false
    if (view.entry.administrator) return block.items.some(item => item.title === 'PLATFORM')
    return scope !== 'PLATFORM' && block.items.some(item => item.title === scope)
  }
  return { state, busy, refresh, reset, canManage }
}
