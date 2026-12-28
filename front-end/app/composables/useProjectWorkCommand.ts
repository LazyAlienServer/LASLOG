import { ApiFailure, onSessionInvalidated } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { fetchProof } from '~/utils/csrf'
import { lookupWorkCommand, prepareWorkCommand, submitWorkCommand, workCommandError } from '~/utils/project-work'
import type { ProjectTaskReceipt, WorkAction, WorkCommand } from '~/utils/project-work'

export function useProjectWorkCommand(accepted: (receipt: ProjectTaskReceipt, action: WorkAction) => void, refresh: () => void) {
  const session = useSession()
  const view = useProjectViewSession()
  type Original = { sessionRef: string, prepared: WorkCommand, action: WorkAction }
  const command = shallowRef<Original | null>(null)
  const busy = ref(false)
  const error = ref<string | null>(null)
  const receipt = shallowRef<ProjectTaskReceipt | null>(null)
  const retryConfirmed = ref(false)

  function clear() {
    command.value = null
    busy.value = false
    error.value = null
    receipt.value = null
    retryConfirmed.value = false
  }
  async function perform(original: Original, mode: 'submit' | 'lookup' | 'retry') {
    busy.value = true
    error.value = null
    retryConfirmed.value = false
    const current = () => command.value === original
    const checkLogin = async () => {
      const reference = await fetchCurrentBrowserSessionRef()
      if (!current()) return false
      if (reference === original.sessionRef) return true
      clear()
      error.value = '浏览器登录已变化，已清除原操作。'
      refresh()
      return false
    }
    let sent = false
    let acknowledged = false
    let result: ProjectTaskReceipt
    try {
      if (mode === 'lookup') {
        if (!await checkLogin()) return
        result = await lookupWorkCommand(original.prepared)
      } else {
        const csrf = await fetchProof()
        if (!current() || !await checkLogin()) return
        sent = true
        result = await submitWorkCommand(original.prepared, csrf)
      }
      acknowledged = true
      if (!current() || !await checkLogin()) return
    } catch (cause) {
      if (!current()) return
      const rejection = cause instanceof ApiFailure && cause.kind === 'http' && cause.status && cause.status < 500 ? cause : null
      if (mode === 'lookup') {
        error.value = '没有取得原操作回执，不代表未执行。可再次检查或明确重试原命令。'
      } else if (sent && !acknowledged && rejection && mode === 'submit') {
        command.value = null
        error.value = workCommandError(rejection)
        refresh()
      } else if (!sent && mode === 'submit') {
        command.value = null
        error.value = '未能检查当前登录或防伪凭据；未发送提交。'
        refresh()
      } else {
        error.value = workCommandError(null)
      }
      return
    } finally {
      if (current() || command.value === null) busy.value = false
    }
    receipt.value = result
    command.value = null
    accepted(result, original.action)
  }
  function run(source: { projectId: string, tag: string }, sessionRef: string | null, action: WorkAction) {
    if (!sessionRef || busy.value || command.value) return false
    let original: Original
    try {
      original = { sessionRef, prepared: prepareWorkCommand(source.projectId, source.tag, action), action }
    } catch {
      error.value = '请检查必填项、长度和格式；没有发送请求。'
      return false
    }
    receipt.value = null
    command.value = original
    void perform(original, 'submit')
    return true
  }
  function retry() {
    if (!retryConfirmed.value || !command.value || busy.value) return
    void perform(command.value, 'retry')
  }
  function lookup() {
    if (command.value && !busy.value) void perform(command.value, 'lookup')
  }
  function forget() {
    if (!window.confirm('放弃浏览器保存的原命令？这不会取消服务器可能已接受的操作。')) return
    clear()
    refresh()
  }
  watch([
    () => session.state.value.status === 'authenticated' && !session.resuming.value ? session.state.value.user.sub : null,
    () => view.value.revision,
  ], clear, { flush: 'sync' })
  const stop = onSessionInvalidated(clear)
  onScopeDispose(() => { stop(); clear() })
  return { run, busy, error, command, receipt, retryConfirmed, retry, lookup, forget }
}
