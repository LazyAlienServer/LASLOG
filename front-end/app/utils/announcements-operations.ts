import { onBeforeUnmount, ref, shallowRef } from 'vue'
import { ApiFailure } from './api'
import { announcementFailure, readAnnouncementOperation } from './announcements'
import type { OperationSnapshot, Receipt } from './announcements'

export function useAnnouncementOperations() {
  const busy = ref(false)
  const unknown = ref(false)
  const error = ref('')
  const snapshot = shallowRef<OperationSnapshot | null>(null)
  const receipt = shallowRef<Receipt | null>(null)
  let alive = true
  onBeforeUnmount(() => { alive = false })

  async function submit(input: Omit<OperationSnapshot, 'key'>, prepare: () => Promise<(snapshot: OperationSnapshot) => Promise<Receipt>>) {
    if (busy.value || unknown.value) return null
    busy.value = true; error.value = ''; receipt.value = null
    const saved = { ...input, key: crypto.randomUUID() }
    snapshot.value = null
    try {
      const execute = await prepare()
      if (!alive) return null
      snapshot.value = saved
      const result = await execute(saved)
      if (!alive) return null
      snapshot.value = { ...saved, operationId: result.operationId }
      receipt.value = result
      return result
    }
    catch (cause) {
      if (!alive) return null
      unknown.value = snapshot.value !== null && cause instanceof ApiFailure && (cause.kind === 'network' || cause.kind === 'invalid-response' || (cause.status ?? 0) >= 500)
      error.value = unknown.value ? '提交结果未知。请查询此次操作回执，不要直接重发。' : announcementFailure(cause)
      return null
    }
    finally { if (alive) busy.value = false }
  }
  async function reconcile() {
    const saved = snapshot.value
    if (!saved || busy.value) return null
    busy.value = true; error.value = ''
    try {
      const result = await readAnnouncementOperation(saved)
      if (!alive) return null
      receipt.value = result; snapshot.value = { ...saved, operationId: result.operationId }; unknown.value = false
      return result
    }
    catch (cause) {
      if (!alive) return null
      receipt.value = null
      error.value = `未能确认回执：${announcementFailure(cause)} 查询不到回执不代表操作未执行。`
      return null
    }
    finally { if (alive) busy.value = false }
  }
  return { busy, unknown, error, snapshot, receipt, submit, reconcile }
}
