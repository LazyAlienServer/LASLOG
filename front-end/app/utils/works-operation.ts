import { describeWorkError, readWorkOperation, uncertainWorkOperation } from './works'
import type { WorkIntent, WorkOperation, WorkReceipt } from './works'

export function useWorkOperation(accepted: (receipt: WorkReceipt, intent: WorkIntent) => Promise<void>) {
  const busy = ref(false)
  const message = ref('')
  const problem = ref('')
  const unresolved = shallowRef<WorkOperation | null>(null)
  let active = true
  onBeforeUnmount(() => { active = false })

  async function complete(receipt: WorkReceipt, intent: WorkIntent) {
    if (!active) return
    unresolved.value = null
    message.value = '服务端已确认操作。'
    try { await accepted(receipt, intent) }
    catch { if (active) problem.value = '操作已确认，但尚未取得可核验的最新状态。请重新读取。' }
  }
  async function run(expect: WorkIntent, send: (operation: WorkOperation) => Promise<WorkReceipt>) {
    if (busy.value || unresolved.value) return
    const operation = { key: crypto.randomUUID(), expect }
    busy.value = true; message.value = ''; problem.value = ''
    try { await complete(await send(operation), expect) }
    catch (error) {
      if (!active) return
      if (uncertainWorkOperation(error)) { unresolved.value = operation; problem.value = '无法确认操作是否已提交。请用原请求查证，不要重复提交。' }
      else problem.value = describeWorkError(error)
    }
    finally { if (active) busy.value = false }
  }
  async function lookup() {
    const operation = unresolved.value
    if (!operation || busy.value) return
    busy.value = true; problem.value = ''
    try { await complete(await readWorkOperation(operation), operation.expect) }
    catch { if (active) problem.value = '未能查证原请求。没有回执不等于请求失败；请稍后查询，或结束查证并单独检查当前状态。' }
    finally { if (active) busy.value = false }
  }
  function dismiss() {
    if (busy.value || !unresolved.value || !window.confirm('结束查证后将丢失本页保存的原操作引用。确认已单独检查当前状态？')) return
    unresolved.value = null
    problem.value = '已结束查证；原操作结果仍未确认。'
  }
  const blocked = computed(() => busy.value || unresolved.value !== null)
  return { busy, message, problem, unresolved, blocked, run, lookup, dismiss }
}
