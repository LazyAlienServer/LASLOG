import { ApiFailure } from '~/utils/api'
import { usePanelRequest } from './usePanelRequest'

interface ProjectCommandOptions<C, R> {
  prepare: () => C | null
  execute: (original: C) => Promise<R>
  lookup: (original: C) => Promise<R>
  changed: () => void
  accepted: () => void
  failure: (rejection: ApiFailure | null) => string
  lookupError: string
}

// Rechecking governance disables new writes. Only an explicitly confirmed retry
// may still use the original in-memory snapshot, including its operation key.
export function useProjectCommand<C extends object, R extends object>(options: ProjectCommandOptions<C, R>) {
  const { busy, error, run, reset } = usePanelRequest()
  const command = shallowRef<C | null>(null)
  const receipt = shallowRef<R | null>(null)
  const confirmed = ref(false)
  const retryConfirmed = ref(false)

  function clearCommand() {
    reset()
    command.value = null
    receipt.value = null
    confirmed.value = false
    retryConfirmed.value = false
  }

  function submit(retry = false) {
    if (busy.value) return
    if (retry && !retryConfirmed.value) return
    if (!retry && (!confirmed.value || command.value)) return
    const original = retry ? command.value : options.prepare()
    if (!original) return
    command.value = original
    confirmed.value = false
    retryConfirmed.value = false
    receipt.value = null
    options.changed()
    return run(
      () => options.execute(original),
      result => {
        receipt.value = result
        command.value = null
        options.accepted()
      },
      cause => {
        const rejection = cause instanceof ApiFailure && cause.kind === 'http' && cause.status !== null && cause.status < 500
          ? cause : null
        if (rejection) command.value = null
        error.value = options.failure(rejection)
      },
    )
  }

  function lookup() {
    const original = command.value
    if (!original || busy.value) return
    return run(
      () => options.lookup(original),
      result => {
        receipt.value = result
        command.value = null
        options.changed()
      },
      cause => {
        if (cause instanceof ApiFailure && (cause.status === 401 || cause.status === 403)) command.value = null
        error.value = options.lookupError
      },
    )
  }

  return { busy, error, command, receipt, confirmed, retryConfirmed, run, clearCommand, submit, lookup }
}
