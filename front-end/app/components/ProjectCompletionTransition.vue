<script setup lang="ts">
import { ApiFailure, onSessionInvalidated } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { fetchEntry } from '~/utils/entry'
import type { CompletionInspection, CompletionStatusReceipt, CompletionStatusSubmission, ProjectCompletionAuthoring } from '~/utils/project-completion-ui'
import { fetchProjectProfile } from '~/utils/project-profile'
import type { ProjectProfile } from '~/utils/project-profile'
import { fetchProjectAuthority } from '~/utils/projects'
import type { ProjectAuthority } from '~/utils/projects'
import { scopedReferenceAuthoring } from '~/utils/reference-authoring'
import type { ReferenceAuthoring } from '~/utils/reference-authoring'

// Mount when an authorized author explicitly chooses COMPLETED. Other status
// choices and the legacy plain-note transport keep their owning submission.
const props = defineProps<{
  profile: ProjectProfile
  authority: ProjectAuthority | null
  principalId: string
  sessionRef: string
  authoring: ProjectCompletionAuthoring
}>()
const emit = defineEmits<{ accepted: [receipt: CompletionStatusReceipt], reinspect: [], cancel: [] }>()
const session = useSession()
const heading = useId()
const inspection = computed<CompletionInspection | null>(() => {
  const { profile, authority, sessionRef } = props
  if (session.state.value.status !== 'authenticated'
    || !profile.projectType || profile.businessStatus === 'COMPLETED' || !sessionRef || !authority?.businessStatusManage
    || profile.projectId !== authority.projectId || profile.revision !== authority.managementVersion) return null
  return { projectId: profile.projectId, managementVersion: authority.managementVersion, ownerSetVersion: authority.ownerSetVersion, sessionRef }
})
const source = ref('')
const verifiedDraft = ref(false)
const restoring = ref(false)
const restoreError = ref('')
const rejectedInspection = shallowRef<CompletionInspection | null>(null)
const outdated = computed(() => rejectedInspection.value !== null && rejectedInspection.value === inspection.value)
const labels = { body: '完成摘要 Markdown' }
const empty = { body: '' }
let restoreGeneration = 0

// Persist only Markdown and local image Blobs in the existing shared editor.
const local = useContentDraft({
  key: () => props.principalId && inspection.value ? [props.principalId, 'project-completion', inspection.value.projectId] : null,
  fields: () => ({ body: source.value }),
  apply: (fields) => { source.value = fields.body ?? '' },
  readRemote: readBase,
  requireReviewOnVersionChange: true,
})
const draftInspection = computed(() => {
  const checked = inspection.value
  return checked && !session.resuming.value && verifiedDraft.value && local.ready.value && !local.conflict.value && !outdated.value
    && local.base.value?.version === versionOf(checked) ? checked : null
})
const draft = useProjectCompletionDraft(source, local.images, () => props.authoring, () => draftInspection.value, loginChanged, accessRejected)
const writeReady = computed(() => !!draftInspection.value && draft.prepared.value !== null)
const referenceAuthoring = computed<ReferenceAuthoring | undefined>(() => {
  const checked = draftInspection.value
  if (!checked) return
  const adapter = scopedReferenceAuthoring({
    kind: 'project-completion', projectId: checked.projectId, sessionRef: checked.sessionRef, projectName: props.profile.name,
  })
  async function guarded<T>(result: Promise<T>, signal: AbortSignal) {
    try { return await result }
    catch (cause) {
      if (!signal.aborted && sameInspection(draftInspection.value, checked) && props.authoring.isLoginMismatch(cause)) loginChanged()
      throw cause
    }
  }
  return {
    resolve: (keys, signal) => guarded(adapter.resolve(keys, signal), signal),
    picker: {
      ...adapter.picker,
      search: (kind, query, project, next, signal) => guarded(adapter.picker.search(kind, query, project, next, signal), signal),
      qualify: (target, signal) => guarded(adapter.picker.qualify(target, signal), signal),
    },
  }
})
function versionOf(checked: Pick<CompletionInspection, 'managementVersion' | 'ownerSetVersion'>) {
  return `${checked.managementVersion}:${checked.ownerSetVersion}`
}
function sameInspection(a: CompletionInspection | null, b: CompletionInspection | null | undefined) {
  return !!a && !!b && a.projectId === b.projectId && a.sessionRef === b.sessionRef && versionOf(a) === versionOf(b)
}
async function readBase() {
  const checked = inspection.value, principal = props.principalId
  if (!checked || !principal) return null
  try {
    if (await fetchCurrentBrowserSessionRef() !== checked.sessionRef) {
      if (sameInspection(inspection.value, checked)) loginChanged()
      return null
    }
    const [profile, authority, entry] = await Promise.all([
      fetchProjectProfile(checked.projectId), fetchProjectAuthority(checked.projectId), fetchEntry(),
    ])
    const after = await fetchCurrentBrowserSessionRef()
    if (!sameInspection(inspection.value, checked) || principal !== props.principalId) return null
    if (after !== checked.sessionRef || entry.principalId !== principal) { loginChanged(); return null }
    if (!profile.projectType || profile.businessStatus === 'COMPLETED' || !authority.businessStatusManage) return null
    if (profile.revision !== authority.managementVersion) throw new Error('Project changed during draft inspection')
    return { version: versionOf(authority), fields: empty }
  } catch (cause) {
    if (cause instanceof ApiFailure && [401, 403, 404].includes(cause.status ?? 0)) return null
    throw cause
  }
}
async function restore() {
  const checked = inspection.value, generation = ++restoreGeneration
  if (!checked) return
  restoring.value = true
  verifiedDraft.value = false
  restoreError.value = ''
  const current = () => generation === restoreGeneration && sameInspection(inspection.value, checked)
  try {
    const base = await readBase()
    if (!current()) return
    if (!base || base.version !== versionOf(checked)) {
      local.hide()
      restoreError.value = '无法确认当前编辑权限或项目版本。本地草稿不会显示或提交。'
      return
    }
    if (local.ready.value) local.review(base)
    else if (!await local.open(base)) return
    if (!current()) return
    if (await fetchCurrentBrowserSessionRef() !== checked.sessionRef) {
      if (current()) loginChanged()
      return
    }
    if (current()) verifiedDraft.value = true
  } catch {
    if (current()) restoreError.value = '暂时无法核对项目状态。没有读取或提交此草稿。'
  } finally {
    if (generation === restoreGeneration) restoring.value = false
  }
}
function maskDraft() {
  restoreGeneration++
  verifiedDraft.value = false
  restoring.value = false
  restoreError.value = ''
  draft.clearStaging()
}
function hideDraft() {
  maskDraft()
  local.hide()
}

interface OriginalCompletion {
  port: ProjectCompletionAuthoring
  submission: CompletionStatusSubmission
}
const { busy, error, run, reset } = usePanelRequest()
const command = shallowRef<OriginalCompletion | null>(null)
const receipt = shallowRef<CompletionStatusReceipt | null>(null)
const confirmed = ref(false)
const lookupMissing = ref(false)
const retryConfirmed = ref(false)
const retryReady = computed(() => lookupMissing.value && sameInspection(draftInspection.value, command.value?.submission.inspection))
let active: { controller: AbortController, readOnly: boolean, sending: boolean } | undefined
function abort() {
  active?.controller.abort()
  active = undefined
  reset()
}
function clear() {
  abort()
  command.value = null
  receipt.value = null
  confirmed.value = false
  lookupMissing.value = false
  retryConfirmed.value = false
  hideDraft()
}
function loginChanged() {
  clear()
  rejectedInspection.value = inspection.value
  error.value = '浏览器登录已变化，已隐藏本地草稿并放弃原会话操作。请重新核对项目状态。'
}
function accessRejected() {
  hideDraft()
  rejectedInspection.value = inspection.value
  error.value = '无法确认当前编辑权限。已隐藏本地草稿；请重新核对项目状态。'
}
function submit(retry = false) {
  if (busy.value) return
  if (retry) {
    if (retryReady.value && retryConfirmed.value && command.value) void perform(command.value, 'retry')
    return
  }
  const checked = draftInspection.value, completion = draft.prepared.value
  if (command.value || !confirmed.value || !checked || !completion) return
  const original: OriginalCompletion = {
    port: props.authoring,
    submission: { inspection: checked, key: crypto.randomUUID(), businessStatus: 'COMPLETED', completion },
  }
  command.value = original
  confirmed.value = false
  void perform(original, 'submit')
}
function lookup() {
  if (command.value) void perform(command.value, 'lookup')
}
async function perform(original: OriginalCompletion, mode: 'submit' | 'lookup' | 'retry') {
  if (busy.value) return
  retryConfirmed.value = false
  lookupMissing.value = false
  const { submission, port } = original
  const controller = new AbortController()
  const { signal } = controller
  const flight = { controller, readOnly: mode === 'lookup', sending: false }
  active = flight
  await run(async () => {
    if (mode === 'submit') {
      const text = source.value
      if (!await local.prepareCommit()) return
      if (signal.aborted || text !== source.value || !sameInspection(draftInspection.value, submission.inspection)) {
        local.finishSubmission()
        return
      }
    }
    flight.sending = true
    const result = flight.readOnly ? await port.findSubmission(submission, signal) : await port.submit(submission, signal)
    signal.throwIfAborted()
    // This is an exact shared-store CAS, not unconditional removal. A sibling
    // tab's later draft cannot be deleted by this accepted occurrence.
    if (result) await local.markSynced(empty, versionOf(submission.inspection))
    return result
  }, (result) => {
    if (result === undefined) {
      command.value = null
      error.value = '提交前检查发现本地草稿或权限已变化。未发送命令，请检查并重新确认。'
      return
    }
    if (!result) {
      lookupMissing.value = true
      error.value = '没有找到原完成回执；查询未执行新命令。'
      return
    }
    command.value = null
    receipt.value = result
    hideDraft()
    emit('accepted', result)
  }, (cause) => {
    if (port.isLoginMismatch(cause)) { loginChanged(); return }
    const rejection = cause instanceof ApiFailure && cause.kind === 'http' ? cause : null
    if (flight.readOnly) {
      if ([401, 403, 404].includes(rejection?.status ?? 0)) hideDraft()
      error.value = '没有取得原提交的回执；这不表示请求没有执行。'
      return
    }
    if (rejection && [400, 401, 403, 404, 409, 412, 428].includes(rejection.status ?? 0) && rejection.code !== 'IDEMPOTENCY_CONFLICT') {
      command.value = null
      local.finishSubmission()
      if (rejection.status !== 400) {
        rejectedInspection.value = inspection.value
        if ([401, 403, 404].includes(rejection.status ?? 0)) hideDraft()
        error.value = '当前无法接受这次确认。草稿不会自动提交；请重新核对项目状态和权限。'
      } else error.value = '没有接受完成提交。请检查摘要和暂存图片。'
      return
    }
    error.value = '尚未确认项目是否完成。请检查原提交回执；不会自动重试。'
  })
  if (active === flight) active = undefined
}
watch([draft.source, draft.images, draft.prepared, draftInspection], () => { confirmed.value = false }, { flush: 'sync' })
onMounted(() => watch([
  inspection, () => props.profile.projectId, () => props.principalId, () => props.sessionRef, () => props.authoring,
], ([current, project, principal, login, port], [previous, oldProject, oldPrincipal, oldLogin, oldPort]) => {
  if (project !== oldProject || principal !== oldPrincipal || login !== oldLogin || port !== oldPort) clear()
  else if (sameInspection(current, previous)) {
    if (current !== previous && !verifiedDraft.value && !restoring.value && !command.value && !receipt.value) void restore()
    return
  }
  if (active && !active.readOnly) {
    const sent = active.sending
    abort()
    if (!sent) { command.value = null; local.finishSubmission() }
    else error.value = '项目状态已变化，原提交结果尚未确认。请检查原完成回执。'
  }
  if (command.value && session.state.value.status === 'authenticated' && props.authority?.businessStatusManage
    && props.sessionRef === command.value.submission.inspection.sessionRef) {
    // Keep only the hidden editor's exact CAS checkpoint when a confirmed
    // send still awaits a receipt. Do not reopen or expose that old cycle.
    maskDraft()
  } else if (current && !command.value && !receipt.value) void restore()
  else hideDraft()
}, { flush: 'sync', immediate: true }))
const stopInvalidation = onSessionInvalidated(loginChanged)
onScopeDispose(() => { stopInvalidation(); clear() })
const confirmExit = useProjectWorkDraftGuard(() => !!command.value || busy.value || draft.pending.value
  || draft.busy.value || (draft.dirty.value && (local.writing.value || !!local.error.value || !!local.conflict.value)))
async function cancel() {
  if (draft.pending.value && !confirmExit()) return
  await local.close()
  if (!local.ready.value) emit('cancel')
}
async function discardLocal() {
  await local.discard()
  if (!source.value) draft.clearStaging()
}
async function reinspect() {
  if (local.ready.value && !await local.flush() && !confirmExit()) return
  emit('reinspect')
}
function forgetSubmission() {
  if (!window.confirm('放弃核对原提交？如果服务器已接受，它不会被撤销。')) return
  command.value = null
  local.finishSubmission()
  error.value = ''
  rejectedInspection.value = inspection.value
  void reinspect()
}
</script>

<template>
  <section class="completion-transition" :aria-labelledby="heading" :aria-busy="busy || restoring">
    <h3 :id="heading">确认项目完成</h3>
    <form v-if="!command && !receipt" class="completion-transition" @submit.prevent="submit()">
      <slot v-if="inspection" name="completion-review" />
      <p v-if="restoring" role="status">正在核对项目权限和本地草稿…</p>
      <p v-else-if="restoreError || (!local.ready.value && local.error.value)" role="alert">{{ restoreError || local.error.value }}</p>
      <template v-if="verifiedDraft && local.ready.value">
        <ContentDraftStatus :unsynced="local.unsynced.value" :writing="local.writing.value" :error="local.error.value" :conflict="local.conflict.value" :labels="labels" :disabled="busy || draft.busy.value || draft.pending.value" @discard="discardLocal" @review="local.refreshRemote" @resolve="local.resolve" />
        <p v-if="local.conflict.value?.source === 'cloud'">项目版本已变化；请明确选择要用于这次完成的摘要。本次不会恢复任何服务器暂存。</p>
        <ProjectCompletionEditor
          v-if="referenceAuthoring" :draft="draft" :disabled="busy" :image-byte-limit="authoring.imageByteLimit"
          :summary-limit="authoring.summaryLimit" :reference-authoring="referenceAuthoring"
        />
      </template>
      <button v-if="!restoring && !draftInspection && !local.conflict.value" type="button" class="button secondary" @click="reinspect">重新核对项目状态</button>
      <label class="checkbox-label"><input v-model="confirmed" type="checkbox" :disabled="busy || !writeReady" />确认将项目标为完成；不改变子任务状态。</label>
      <div class="actions">
        <button class="button primary" :disabled="busy || !writeReady || !confirmed">确认完成项目</button>
        <button type="button" class="button secondary" :disabled="busy || draft.busy.value" @click="cancel">关闭编辑</button>
      </div>
    </form>
    <div v-if="command && !busy" class="entry-confirm">
      <p>服务器可能已记录项目完成。核对或重试会保留原确认及原操作键。</p>
      <button type="button" class="button secondary" @click="lookup">检查原完成回执</button>
      <template v-if="retryReady">
        <label class="checkbox-label"><input v-model="retryConfirmed" type="checkbox" />确认重试同一提交</label>
        <button type="button" class="button secondary" :disabled="!retryConfirmed" @click="submit(true)">重试原完成提交</button>
      </template>
      <button type="button" class="button secondary" @click="forgetSubmission">放弃本次核对</button>
    </div>
    <p v-if="receipt" role="status">项目完成已记录。{{ receipt.notificationStatus === 'INTENT_RECORDED' ? '通知意图已记录，不代表已送达。' : '' }}</p>
    <p v-if="busy" role="status">正在提交或核对完成回执…</p>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>

<style scoped>
.completion-transition {
  display: grid;
  justify-items: start;
  gap: .65rem;
  min-width: 0;
}
.completion-transition :is(h3, p) { margin: 0; }
.completion-transition :is(form, .completion-editor, .draft-feedback) { width: 100%; }
.completion-transition .button { min-height: 44px; }
</style>
