import type { Ref } from 'vue'
import { ApiFailure } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import type { ProjectWorkDocument } from '~/utils/content-markdown'
import { cloudDraftImageMarkdown, referencedDraftImages } from '~/utils/draft-images'
import { fetchEntry } from '~/utils/entry'
import { documentImagePath, fetchDocumentBudget, projectDescriptionText, stageProjectDocumentImage } from '~/utils/project-media'

export interface ProjectDraftBody { body: string, version: string, title?: string }

export function useProjectDocumentDraft(text: Ref<string>, readEditable: (document: ProjectWorkDocument) => Promise<ProjectDraftBody | null>, title?: Ref<string>) {
  const scope = shallowRef<ProjectWorkDocument | null>(null)
  const principal = ref<string | null>(null)
  const capacity = shallowRef<Awaited<ReturnType<typeof fetchDocumentBudget>> | null>(null)
  const budget = computed(() => capacity.value && ({ perImageBytes: capacity.value.perImageBytes, remainingBytes: capacity.value.totalBytes - capacity.value.usedBytes }))
  const staging = ref(false)
  const error = ref('')
  let generation = 0
  async function inspect(owner: ProjectWorkDocument) {
    const [current, quota] = await Promise.all([readEditable(owner), fetchDocumentBudget(owner)])
    if (scope.value === owner) capacity.value = quota
    return { current, quota }
  }

  function base(current: ProjectDraftBody) {
    return { fields: { body: current.body, ...(current.title === undefined ? {} : { title: current.title }) }, version: current.version }
  }

  const draft = useContentDraft({
    key: () => scope.value && principal.value ? [principal.value, scope.value.purpose, `${scope.value.projectId}:${scope.value.documentId}`] : null,
    fields: () => ({ body: text.value, ...(title ? { title: title.value } : {}) }),
    apply(fields) {
      text.value = fields.body ?? ''
      if (title) title.value = fields.title ?? ''
    },
    async readRemote() {
      const owner = scope.value
      if (!owner) return null
      const { current } = await inspect(owner)
      return owner === scope.value && current ? base(current) : null
    },
  })

  async function open(owner: ProjectWorkDocument) {
    const stamp = ++generation
    draft.hide(); scope.value = null; principal.value = null; capacity.value = null; error.value = ''; staging.value = true
    try {
      const login = await fetchCurrentBrowserSessionRef()
      if (stamp !== generation || !login) return false
      const [identity, { current, quota }] = await Promise.all([fetchEntry(), inspect(owner)])
      const checkedLogin = await fetchCurrentBrowserSessionRef()
      if (stamp !== generation || checkedLogin !== login) return false
      if (!identity.principalId || !current) return false
      principal.value = identity.principalId
      scope.value = owner
      capacity.value = quota
      return await draft.open(base(current))
    } catch {
      if (stamp === generation) error.value = '未确认当前编辑权限。没有读取或显示此设备的草稿。'
      return false
    } finally { if (stamp === generation) staging.value = false }
  }

  async function close() {
    await draft.close()
    if (draft.ready.value) return false
    reset()
    return true
  }

  function reset() {
    generation++
    draft.hide()
    capacity.value = null; scope.value = null; principal.value = null; staging.value = false
  }

  async function prepare(expected: string) {
    const owner = scope.value, stamp = generation
    if (!owner || staging.value || !draft.ready.value) return
    staging.value = true; error.value = ''
    let prepared = false
    try {
      if (!await draft.refreshRemote() || stamp !== generation || !draft.authorized() || draft.conflict.value) return
      if (draft.base.value?.version !== expected) { error.value = '云端版本已更新。核对草稿和最新资料后再提交。'; return }
      if (!await draft.prepareCommit()) return
      const body = projectDescriptionText(text.value) ?? ''
      const media = new Map<string, string>()
      for (const image of referencedDraftImages({ body }, draft.images.value)) {
        if (stamp !== generation || !draft.authorized()) return
        const staged = await stageProjectDocumentImage(owner, image.id, image.blob, expected)
        media.set(image.id, documentImagePath(owner, staged))
      }
      if (stamp !== generation || !draft.authorized()) return
      const result = cloudDraftImageMarkdown(body, media)
      prepared = true
      return result
    } catch (cause) {
      if (stamp === generation) {
        error.value = cause instanceof ApiFailure && cause.code === 'FILE_LIMIT_EXCEEDED'
          ? '当前文档的图片空间不足；请检查每张 10 MB、每篇 50 MB（含未引用图片）的限制。'
          : '未确认图片上传或草稿内容。没有提交正文，保留本地修改供核对。'
        if (cause instanceof ApiFailure && [401, 403, 404, 412].includes(cause.status ?? 0)) await draft.refreshRemote()
      }
    } finally {
      if (!prepared) draft.finishSubmission()
      if (stamp === generation) staging.value = false
    }
  }

  async function accepted(body: string) {
    await draft.markSynced({ body }, null)
  }
  onScopeDispose(() => { generation++ })
  return { ...draft, scope, staging, mediaError: error, capacity, budget, start: open, close, reset, prepare, accepted }
}
