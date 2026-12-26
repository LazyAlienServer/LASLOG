import { fetchOperationImpact } from '~/utils/operation-impact'
import type { ImpactReading, ImpactSource } from '~/utils/operation-impact'

export function useOperationImpact(source: () => ImpactSource | null, clearConfirmation: () => void) {
  const session = useSession()
  const reading = shallowRef<ImpactReading | null>(null)
  const status = ref('')
  const pending = ref(false)
  const ready = ref(false)
  let generation = 0
  let timer: ReturnType<typeof setTimeout> | undefined

  function reset() {
    generation++
    clearTimeout(timer)
    reading.value = null
    ready.value = false
    pending.value = false
    status.value = ''
    clearConfirmation()
  }

  async function read(checking: boolean) {
    const input = source()
    const before = reading.value
    if (!input || pending.value || (checking && (!ready.value || !before))) return false
    if (!checking) clearConfirmation()
    const attempt = generation
    pending.value = true
    status.value = ''
    try {
      const next = await fetchOperationImpact(input)
      if (attempt !== generation) return false
      clearTimeout(timer)
      const now = Date.now()
      if (next.recheckAt <= now) {
        reset()
        status.value = '影响检查已过期，请重新检查并确认。'
        return false
      }
      reading.value = next
      ready.value = input.versions.every((version, index) => next.versions[index] === version)
      timer = setTimeout(() => {
        reset()
        status.value = '影响检查已过期，请重新检查并确认。'
      }, Math.min(next.recheckAt - now, 30_000))
      if (!ready.value) {
        clearConfirmation()
        status.value = '所选记录的版本已变化。请重新检查目标后再确认。'
        return false
      }
      if (checking && before && (before.recheckAt <= now || !sameFacts(before, next))) {
        clearConfirmation()
        status.value = '影响检查已更新。请阅读当前结果，再明确确认。'
        return false
      }
      return true
    } catch {
      if (attempt === generation) {
        reset()
        status.value = '无法确认当前影响。请检查权限或目标后重新读取；没有提交操作。'
      }
      return false
    } finally {
      if (attempt === generation) pending.value = false
    }
  }

  watch([() => {
    const state = session.state.value
    return state.status === 'authenticated' ? state.user.sub : null
  }, source], reset, { flush: 'sync' })
  onScopeDispose(reset)
  return { reading, status, pending, ready, inspect: () => read(false), verify: () => read(true) }
}

function sameFacts(before: ImpactReading, next: ImpactReading) {
  return next.versions.length === before.versions.length
    && before.versions.every((value, index) => next.versions[index] === value)
    && next.items.length === before.items.length
    && before.items.every((row, index) => {
      const current = next.items[index]
      return current?.key === row.key && current.kind === row.kind && current.count === row.count
    })
}
