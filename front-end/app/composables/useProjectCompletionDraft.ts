import type { ComputedRef, Ref, ShallowRef } from 'vue'
import { ApiFailure } from '~/utils/api'
import type { DraftImage } from '~/utils/content-draft-store'
import { cloudDraftImageMarkdown, referencedDraftImages } from '~/utils/draft-images'
import type { CompletionInspection, CompletionSummary, CompletionUpload, ProjectCompletionAuthoring, StagedCompletionImage } from '~/utils/project-completion-ui'
import { normalizeServerText } from '~/utils/servers'

interface PendingImage {
  imageId: string
  upload: CompletionUpload
  port: ProjectCompletionAuthoring
}
export interface ProjectCompletionDraft {
  source: Ref<string>
  images: ShallowRef<DraftImage[]>
  staged: ShallowRef<ReadonlyMap<string, StagedCompletionImage>>
  referenced: ComputedRef<DraftImage[]>
  pending: ComputedRef<boolean>
  busy: Ref<boolean>
  checkedOriginal: Ref<boolean>
  retryConfirmed: Ref<boolean>
  error: Ref<string>
  feedback: Ref<string>
  dirty: ComputedRef<boolean>
  prepared: ComputedRef<CompletionSummary | null>
  upload: (image: DraftImage) => void
  lookup: () => void
  retry: () => void
  forgetUpload: () => void
  clearStaging: () => void
}
export function useProjectCompletionDraft(
  source: Ref<string>,
  images: ShallowRef<DraftImage[]>,
  authoring: () => ProjectCompletionAuthoring,
  inspection: () => CompletionInspection | null,
  loginChanged: () => void,
  accessRejected: () => void,
): ProjectCompletionDraft {
  const staged = shallowRef<ReadonlyMap<string, StagedCompletionImage>>(new Map())
  const original = shallowRef<PendingImage | null>(null)
  const pending = computed(() => original.value !== null)
  const busy = ref(false)
  const checkedOriginal = ref(false)
  const retryConfirmed = ref(false)
  const error = ref('')
  const feedback = ref('')
  let login: string | undefined
  let scope: string | undefined
  let active: AbortController | undefined
  const referenced = computed(() => referencedDraftImages({ body: source.value }, images.value))
  const dirty = computed(() => Boolean(source.value.trim() || original.value || busy.value))
  const prepared = computed<CompletionSummary | null>(() => {
    const port = authoring()
    if (busy.value || original.value) return null
    const paths = new Map<string, string>()
    let attemptId: string | undefined
    for (const image of referenced.value) {
      const receipt = staged.value.get(image.id)
      if (!receipt || (attemptId && attemptId !== receipt.attemptId)) return null
      attemptId = receipt.attemptId
      paths.set(image.id, receipt.destination)
    }
    try {
      const summaryMarkdown = normalizeServerText(cloudDraftImageMarkdown(source.value, paths), port.summaryLimit, false, true)
      return { summaryMarkdown, ...(attemptId ? { attemptId } : {}) }
    } catch { return null }
  })

  function finishUpload() {
    active = undefined
    busy.value = false
  }
  function stopUpload() {
    active?.abort()
    finishUpload()
    checkedOriginal.value = false
    retryConfirmed.value = false
  }
  function clearUpload() {
    stopUpload()
    original.value = null
  }
  function clearStaging() {
    clearUpload()
    if (staged.value.size) staged.value = new Map()
    error.value = ''
    feedback.value = ''
  }
  watch(inspection, (current) => {
    if (!current) {
      stopUpload()
      return
    }
    const next = `${current.projectId}:${current.managementVersion}:${current.ownerSetVersion}`
    if (login !== undefined && login !== current.sessionRef) clearStaging()
    else if (scope !== undefined && scope !== next) {
      if (staged.value.size || original.value) feedback.value = '项目版本已更新。草稿仍在；请重新暂存仍需使用的图片。'
      clearUpload()
      error.value = ''
      staged.value = new Map()
    }
    login = current.sessionRef
    scope = next
  }, { flush: 'sync', immediate: true })

  function upload(image: DraftImage) {
    const port = authoring(), checked = inspection()
    if (!checked || busy.value || original.value || staged.value.has(image.id) || !referenced.value.includes(image)) return
    if (image.blob.size < 1 || image.blob.size > port.imageByteLimit) {
      error.value = `此图无法暂存。单张图片最多 ${port.imageByteLimit.toLocaleString()} 字节。`
      return
    }
    const attemptId = staged.value.values().next().value?.attemptId
    const command = { imageId: image.id, port, upload: { inspection: checked, key: crypto.randomUUID(), blob: image.blob, ...(attemptId ? { attemptId } : {}) } }
    original.value = command
    void perform(command, 'upload')
  }

  async function perform(command: PendingImage, mode: 'upload' | 'lookup' | 'retry') {
    if (busy.value || !inspection()) return
    const controller = new AbortController()
    active = controller
    busy.value = true
    checkedOriginal.value = false
    retryConfirmed.value = false
    error.value = ''
    feedback.value = ''
    const { upload, imageId, port } = command
    const current = () => active === controller && original.value === command && authoring() === port && !!inspection()
    try {
      const { inspection: checked, key, attemptId } = upload
      const result = mode === 'lookup'
        ? await port.findImage({ inspection: checked, key, ...(attemptId ? { attemptId } : {}) }, controller.signal)
        : await port.uploadImage(upload, controller.signal)
      if (!current()) return
      if (!result) {
        checkedOriginal.value = true
        error.value = '未找到原上传回执。查询没有发送上传；可以明确重试同一上传。'
        return
      }
      if (upload.attemptId && result.attemptId !== upload.attemptId) throw new Error('Unexpected attempt')
      staged.value = new Map(staged.value).set(imageId, result)
      clearUpload()
      feedback.value = '图片已暂存；项目完成记录尚未提交。'
    } catch (cause) {
      if (!current()) return
      if (port.isLoginMismatch(cause)) {
        loginChanged()
        return
      }
      if (cause instanceof ApiFailure && [401, 403, 404].includes(cause.status ?? 0)) {
        accessRejected()
        return
      }
      const definite = cause instanceof ApiFailure && cause.kind === 'http' && cause.status !== null
        && [400, 401, 403, 404, 409, 412, 413, 415, 422, 428].includes(cause.status) && cause.code !== 'IDEMPOTENCY_CONFLICT'
      if (mode === 'upload' && definite) {
        clearUpload()
        error.value = '服务器未接受图片。请核对图片和当前项目状态，再明确上传。'
      } else {
        error.value = '图片结果尚未确认。请检查原上传回执，不会自动重试。'
      }
    } finally {
      if (active === controller) finishUpload()
    }
  }
  function lookup() {
    if (original.value) void perform(original.value, 'lookup')
  }
  function retry() {
    if (checkedOriginal.value && retryConfirmed.value && original.value) void perform(original.value, 'retry')
  }
  function forgetUpload() {
    if (busy.value || !window.confirm('放弃原上传回执？服务器可能已经暂存图片，放弃不会撤销暂存。')) return
    clearUpload()
    error.value = ''
  }
  return { source, images, staged, referenced, pending, busy, checkedOriginal, retryConfirmed, error, feedback, dirty, prepared, upload, lookup, retry, forgetUpload, clearStaging }
}
