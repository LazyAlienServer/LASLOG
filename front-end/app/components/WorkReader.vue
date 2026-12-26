<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { onDraftEvent } from '~/utils/content-draft-store'
import { cloudDraftImageMarkdown, draftImageLimit, referencedDraftImages } from '~/utils/draft-images'
import type { DraftImageBudget } from '~/utils/draft-images'
import { fetchWorkTags } from '~/utils/work-catalogue'
import type { Tag } from '~/utils/work-catalogue'
import { describeWorkError, fetchWork, fetchWorkAuthority, fetchWorkBody, fetchWorkDeletion, fetchWorkEditMentionCandidates, fetchWorkFile, fetchWorkFileSummary, fetchWorkPublicationMentions, readWorkOperation, submitWorkOperation, uncertainWorkOperation, uploadWorkFile, workFileContent, workText } from '~/utils/works'
import { contentReferenceKeys } from '~/utils/content-markdown'
import { scopedReferenceAuthoring } from '~/utils/reference-authoring'
import type { Work, WorkAuthority, WorkDeletion, WorkOperation, WorkText, WorkVisibility } from '~/utils/works'
import { useWorkOperation } from '~/utils/works-operation'
import { fetchWorkCreditRequests } from '~/utils/works-attribution'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ id: string, principal: string | null, platformConsole?: boolean }>()
const emit = defineEmits<{ invalidated: [] }>()
const session = useSession()
const stopLogout = onDraftEvent((event) => {
  if ('logout' in event && event.logout === props.principal) session.reset()
})
onBeforeUnmount(stopLogout)
const item = shallowRef<Work | null>(null)
const referenceAuthoring = computed(() => item.value ? scopedReferenceAuthoring({ kind: 'work', id: item.value.workId }) : undefined)
const referenceBody = shallowRef<Awaited<ReturnType<typeof fetchWorkBody>>>()
const publication = shallowRef<{ work: Work, notice?: string, edit?: { source: string, users: string[] } }>()
const publicationDialog = useTemplateRef('publicationDialog')
const publicationTitle = useId()
const notifyMentions = ref<string[]>([])
watch([() => item.value?.version, () => props.id, () => props.principal, session.resumeRevision, session.resuming], async (_, __, cleanup) => {
  referenceBody.value = undefined
  const current = item.value
  if (!current?.referenceContent || !props.principal || current.workId !== props.id || session.resuming.value) return
  const abort = new AbortController()
  cleanup(() => abort.abort())
  try {
    const body = await fetchWorkBody(current.workId, 'reader', current.version, abort.signal)
    if (!abort.signal.aborted) referenceBody.value = body
  } catch {
    // The stable entity projection never carries indexed text as a fallback.
  }
}, { flush: 'sync' })
const likeSession = ref<string | null>(null)
const authority = shallowRef<WorkAuthority | null>(null)
const deletion = shallowRef<WorkDeletion | null>(null)
const deletionReady = ref(false)
const holdReason = ref('')
const deletionLabels = { WAITING: '等待中', HELD: '已暂停', EXECUTING: '执行中', CANCELLED: '已撤销' }
const restore = ref(false)
const loading = ref(false)
const readError = ref('')
const governanceError = ref('')
const removed = ref(false)
const title = ref(''), summary = ref(''), body = ref('')
const editingTags = ref(false)
const chosenTags = ref<Tag[]>([])
const tagVersion = ref('')
const { state: tagRead, refresh: refreshTags } = useListQuery(signal => {
  const version = item.value?.version
  if (editingTags.value && version && authority.value?.mutable) return fetchWorkTags(props.id, version, signal)
}, () => session.state.value.status === 'authenticated' && !session.resuming.value ? session.state.value.user.sub : null)
watch(tagRead, (state) => {
  if (state.status === 'ready') {
    chosenTags.value = state.data
    tagVersion.value = item.value?.version ?? ''
  } else tagVersion.value = ''
})
const invalidDraft = ref('')
const draftSaving = ref(false)
const savedVersion = ref<string>()
const workImageBudget = shallowRef<DraftImageBudget | null>(null)
const imageUploads = new Map<string, WorkOperation>()
let submittedText: WorkText | null = null
const fieldLabels = { title: '标题', summary: '简介', body: '正文' }
function snapshot(work: WorkText & { updatedAt?: string }, version: string) {
  return { fields: { title: work.title, summary: work.summary ?? '', body: work.body ?? '' }, version, updatedAt: work.updatedAt }
}
async function readEditableWork() {
  const stamp = generation, resume = session.resumeRevision.value
  const principal = props.principal
  const currentScope = () => stamp === generation && resume === session.resumeRevision.value && props.principal === principal
  try {
    const [current, access] = await Promise.all([fetchWork(props.id), fetchWorkAuthority(props.id)])
    if (!currentScope()) return null
    item.value = current; authority.value = access
    if (!access.mutable) return null
    const source = current.referenceContent ? (await fetchWorkBody(current.workId, 'author', current.version)).markdown : current.body
    return currentScope() ? snapshot({ ...current, body: source }, current.version) : null
  } catch (error) {
    if (currentScope() && error instanceof ApiFailure && [401, 403, 404, 410].includes(error.status ?? 0)) {
      item.value = null; authority.value = null; readError.value = describeWorkError(error)
      localDraft.hide()
    }
    throw error
  }
}
const localDraft = useContentDraft({
  key: () => props.principal && !props.platformConsole ? [props.principal, 'work', props.id] : null,
  fields: () => ({ title: title.value, summary: summary.value, body: body.value }),
  apply: (fields) => { title.value = fields.title ?? ''; summary.value = fields.summary ?? ''; body.value = fields.body ?? '' },
  readRemote: readEditableWork,
})
const fileBusy = ref(false)
const creditBusy = ref(false)
const checkingPublishCredits = ref(false)
const inventoryGeneration = ref(0)
const labels = { DRAFT: '草稿', PUBLISHED: '已发布', ARCHIVED: '已归档' }
const lifecycleLabels = { PUBLISH: '发布', UNPUBLISH: '撤回为草稿', ARCHIVE: '归档', RESTORE: '恢复发布' }
let generation = 0
onBeforeUnmount(() => { generation++ })
const { busy, blocked, message, problem, unresolved, run, lookup, dismiss } = useWorkOperation(async (receipt, intent) => {
  if (intent.action === 'WORK_DRAFT_DELETED') { removed.value = true; item.value = null; localDraft.hide(); authority.value = null; return }
  if (intent.action === 'WORK_CONTENT_UPDATED' && submittedText && receipt.workVersion) {
    await localDraft.markSynced(snapshot(submittedText, receipt.workVersion).fields, receipt.workVersion)
    savedVersion.value = receipt.workVersion
    submittedText = null
    imageUploads.clear()
  }
  await load(receipt.workVersion, true)
  if (readError.value) throw new Error('Latest work unavailable')
  if (intent.action === 'WORK_CONTENT_UPDATED') inventoryGeneration.value++
})

async function load(expected: string | null = null, retain = false) {
  const stamp = ++generation
  loading.value = true; readError.value = ''; governanceError.value = ''; deletionReady.value = false; deletion.value = null; restore.value = false
  likeSession.value = null
  if (!retain) { item.value = null; authority.value = null }
  try {
    const current = await fetchWork(props.id)
    if (stamp !== generation) return
    if (expected !== null && BigInt(current.version) < BigInt(expected)) throw new Error('Stale work projection')
    if (!props.platformConsole) {
      const reference = current.likes && (current.likes.canLike || current.likes.canSeePeople)
        ? await fetchCurrentBrowserSessionRef().catch(() => null) : null
      if (stamp !== generation) return
      likeSession.value = reference
      item.value = current
    }
    authority.value = null
    try {
      const access = await fetchWorkAuthority(props.id)
      if (stamp !== generation) return
      if (props.platformConsole && !access.platformReview) { item.value = null; emit('invalidated'); return }
      item.value = current
      authority.value = props.platformConsole
        ? { ...access, mutable: false, owner: false, edit: false, publish: false, archive: false, visibilityManage: false,
            visitorAdmissionManage: false, attributionManage: false, draftDelete: false, deletionRequest: false, deletionCancel: false }
        : access
      if (localDraft.ready.value) {
        if (access.mutable) {
          const source = current.referenceContent ? (await fetchWorkBody(current.workId, 'author', current.version)).markdown : current.body
          if (stamp !== generation) return
          localDraft.review(snapshot({ ...current, body: source }, current.version))
          await refreshImageBudget()
          if (stamp !== generation) return
        } else localDraft.hide()
      }
      if (current.everPublished && (access.owner || access.platformReview || current.state === 'ARCHIVED' && access.archive)) {
        const request = await fetchWorkDeletion(props.id)
        if (stamp !== generation) return
        deletion.value = request; deletionReady.value = true
        restore.value = !props.platformConsole && current.state === 'ARCHIVED' && access.archive && (!request || request.state === 'CANCELLED')
      }
    }
    catch (error) {
      if (stamp !== generation) return
      if (props.platformConsole) {
        item.value = null; authority.value = null
        if (error instanceof ApiFailure && [401, 403].includes(error.status ?? 0)) emit('invalidated')
      }
      governanceError.value = describeWorkError(error)
    }
  }
  catch (error) {
    if (stamp === generation) {
      item.value = null; authority.value = null; readError.value = describeWorkError(error)
      if (error instanceof ApiFailure && [401, 403, 404].includes(error.status ?? 0)) localDraft.hide()
    }
  }
  finally { if (stamp === generation) loading.value = false }
}
onMounted(() => { void load() })
const unavailable = computed(() => blocked.value || loading.value || fileBusy.value || creditBusy.value || draftSaving.value || checkingPublishCredits.value)
const inventory = computed(() => !!authority.value && (authority.value.owner || authority.value.platformReview || authority.value.edit || authority.value.publish || authority.value.archive || authority.value.attributionManage || authority.value.draftDelete))
const pendingDeletion = computed(() => deletion.value?.state === 'CANCELLED' ? null : deletion.value)
const lifeActions = computed(() => {
  const state = item.value?.state, access = authority.value
  if (!state || !access) return []
  const actions: (keyof typeof lifecycleLabels)[] = []
  if (state === 'DRAFT' && access.publish) actions.push('PUBLISH')
  if (state === 'PUBLISHED' && access.publish) actions.push('UNPUBLISH')
  if (state === 'PUBLISHED' && access.archive) actions.push('ARCHIVE')
  if (state === 'ARCHIVED' && restore.value) actions.push('RESTORE')
  return actions
})
async function refreshImageBudget() {
  const stamp = generation
  const inventory = await fetchWorkFileSummary(props.id).catch(() => null)
  if (stamp !== generation) return
  const total = Number(inventory?.maxTotalBytes)
  workImageBudget.value = inventory
    ? { perImageBytes: Math.min(total, draftImageLimit), remainingBytes: Math.max(0, total - Number(inventory.fileBytes)) }
    : null
}

async function startEdit() {
  if (!item.value || !authority.value?.mutable || unavailable.value) return false
  draftSaving.value = true; invalidDraft.value = ''
  try {
    const remote = await readEditableWork()
    if (!remote) return false
    await refreshImageBudget()
    return await localDraft.open(remote)
  } catch (error) { invalidDraft.value = describeWorkError(error); return false }
  finally { draftSaving.value = false }
}
async function insertImage(markdown: string) {
  if (!localDraft.ready.value && !await startEdit()) return
  if (!localDraft.conflict.value) body.value = `${body.value}${body.value ? '\n\n' : ''}${markdown}`
}
function change(current: Work, action: string, suffix: string, method: 'POST' | 'PUT' | 'DELETE', fields: Record<string, unknown> = {}, request?: WorkDeletion) {
  if (unavailable.value) return
  const version = action === 'WORK_DRAFT_DELETED' ? current.version : String(BigInt(current.version) + 1n)
  return run({ work: current.workId, action, target: request?.requestId ?? (action === 'WORK_DELETION_REQUESTED' ? undefined : current.workId), version }, operation => submitWorkOperation(`/api/v1/works/${current.workId}${suffix}`, method, operation, { version: current.version, ...fields }, request?.revision ?? current.version))
}
async function prepareSave() {
  const work = item.value
  if (!work || !authority.value?.mutable || unavailable.value || localDraft.conflict.value) return
  if (work.state === 'PUBLISHED' && body.value !== localDraft.base.value?.fields.body) {
    const users = contentReferenceKeys(body.value).flatMap(target => target.kind === 'user' ? [target.id] : [])
    if (users.length && users.length <= 100) {
      await openPublication({ work, edit: { source: body.value, users } })
      return
    }
  }
  await save()
}
async function save(notify: string[] = []) {
  if (!authority.value?.mutable || unavailable.value) return
  draftSaving.value = true; invalidDraft.value = ''
  try {
    if (!await localDraft.prepareCommit()) return
    const version = localDraft.base.value?.version
    const remote = await localDraft.refreshRemote()
    if (!version || !remote || remote.version !== version || localDraft.conflict.value) return
    if (editingTags.value && tagVersion.value !== version) {
      invalidDraft.value = '标签版本已变化，请重新读取并核对标签。'
      return
    }
    const tags = editingTags.value ? { tags: chosenTags.value.map(tag => tag.label) } : {}
    workText(title.value, summary.value, body.value)
    const paths = new Map<string, string>()
    const images = referencedDraftImages({ body: body.value }, localDraft.images.value)
    const pending = images.filter(image => !image.fileId && !imageUploads.has(image.id))
    if (pending.length) {
      await refreshImageBudget()
      const budget = workImageBudget.value
      if (!budget || pending.some(image => image.blob.size > budget.perImageBytes)
          || pending.reduce((sum, image) => sum + image.blob.size, 0) > budget.remainingBytes) {
        invalidDraft.value = '当前无法确认作品的剩余容量，或待上传图片已超限。草稿仍保留；请释放库存空间，或移除后重新选择较小图片。'
        return
      }
    }
    for (const image of images) {
      if (!localDraft.authorized()) return
      let fileId = image.fileId
      if (fileId) {
        // Works never automatically removes unused inventory. Do not recreate an explicitly removed file.
        await fetchWorkFile(props.id, fileId)
      } else {
        const prior = imageUploads.get(image.id)
        const operation = prior ?? { key: crypto.randomUUID(), expect: { action: 'WORK_FILE_UPLOADED', work: props.id, inventoryOnly: true } }
        try {
          const receipt = prior ? await readWorkOperation(prior) : await uploadWorkFile(props.id, new File([image.blob], image.name, { type: image.blob.type }), operation)
          fileId = receipt.targetId
          imageUploads.delete(image.id)
        } catch (error) {
          if (prior || uncertainWorkOperation(error)) {
            imageUploads.set(image.id, operation)
            invalidDraft.value = '图片上传结果未知。下次同步将先查询原上传回执，不会重复发送。'
            return
          }
          throw error
        }
        if (!localDraft.authorized()) return
        localDraft.images.value = localDraft.images.value.map(row => row.id === image.id ? { ...row, fileId } : row)
        if (!await localDraft.flush() || localDraft.conflict.value) return
      }
      paths.set(image.id, workFileContent(props.id, fileId, true))
    }
    const content = workText(title.value, summary.value, cloudDraftImageMarkdown(body.value, paths))
    if (!localDraft.authorized()) return
    submittedText = content
    await run({ work: props.id, action: 'WORK_CONTENT_UPDATED', target: props.id, version: String(BigInt(version) + 1n) }, async operation => {
      try { return await submitWorkOperation(`/api/v1/works/${props.id}/content`, 'PUT', operation,
        { version, ...content, ...tags, ...(notify.length ? { notifyMentions: notify } : {}) }, version) }
      catch (error) {
        if (error instanceof ApiFailure && [401, 403, 404, 409, 412].includes(error.status ?? 0)) await localDraft.refreshRemote()
        throw error
      }
    })
  } catch (error) {
    invalidDraft.value = error instanceof ApiFailure ? describeWorkError(error) : (error as Error).message
  } finally {
    draftSaving.value = false
    if (!unresolved.value) localDraft.finishSubmission()
  }
}
function dismissOperation() {
  dismiss()
  if (!unresolved.value) localDraft.finishSubmission()
}
async function lifecycle(action: keyof typeof lifecycleLabels) {
  const current = item.value
  if (!current || unavailable.value || !lifeActions.value.includes(action)) return
  const stamp = generation
  let notice = ''
  if (action === 'PUBLISH' && authority.value?.attributionManage) {
    checkingPublishCredits.value = true
    try {
      const { pendingCount } = await fetchWorkCreditRequests(current.workId, null, 1)
      if (pendingCount > 0) notice = `\n有 ${pendingCount} 份待确认署名邀请。作品可以发布，目前仅显示已确认署名。`
    }
    catch { notice = '\n暂未能读取待确认署名数量，仍可发布。' }
    finally { checkingPublishCredits.value = false }
  }
  if (stamp !== generation || item.value !== current || unavailable.value || !lifeActions.value.includes(action)) return
  if (action === 'PUBLISH' && current.referenceContent) return openPublication({ work: current, notice })
  if (!window.confirm(`确认${lifecycleLabels[action]}此作品？${notice}`)) return
  const receipt = { PUBLISH: 'WORK_PUBLISHED', UNPUBLISH: 'WORK_UNPUBLISHED', ARCHIVE: 'WORK_ARCHIVED', RESTORE: 'WORK_RESTORED' }
  return change(current, receipt[action], '/lifecycle', 'PUT', { action })
}
async function openPublication(target: NonNullable<typeof publication.value>) {
  notifyMentions.value = []
  publication.value = target
  await nextTick()
  if (publication.value === target) publicationDialog.value?.showModal()
}
function closePublication() {
  publicationDialog.value?.close()
  publication.value = undefined
  notifyMentions.value = []
}
watch([() => item.value?.version, () => authority.value?.publish, () => authority.value?.mutable, () => props.principal], closePublication, { flush: 'sync' })
watch(body, (value) => {
  if (publication.value?.edit && publication.value.edit.source !== value) closePublication()
}, { flush: 'sync' })
function publicationCandidates(signal: AbortSignal) {
  const target = publication.value
  if (!target) return Promise.resolve([])
  const { work, edit } = target
  return edit ? fetchWorkEditMentionCandidates(work.workId, work.version, edit.users, signal)
    : fetchWorkPublicationMentions(work.workId, work.version, signal)
}
function publishSelected() {
  const target = publication.value
  if (!target || item.value !== target.work || unavailable.value) return
  const selected = [...notifyMentions.value]
  if (target.edit) {
    if (!authority.value?.mutable || target.edit.source !== body.value) return
    closePublication()
    return save(selected)
  }
  if (!lifeActions.value.includes('PUBLISH')) return
  closePublication()
  return change(target.work, 'WORK_PUBLISHED', '/lifecycle', 'PUT', { action: 'PUBLISH', ...(selected.length ? { notifyMentions: selected } : {}) })
}
function changeVisibility() {
  const current = item.value
  if (!current?.visibility || !authority.value?.visibilityManage || unavailable.value) return
  const visibility: WorkVisibility = current.visibility === 'PRIVATE' ? 'MEMBER_VISIBLE' : 'PRIVATE'
  if (window.confirm(`确认将可见性调整为${visibility === 'PRIVATE' ? '私有' : '成员可见'}？`)) return change(current, 'WORK_VISIBILITY_CHANGED', '/visibility', 'PUT', { visibility })
}
function changeAdmission() {
  const current = item.value
  if (!current || current.visitorAdmission === null || !authority.value?.visitorAdmissionManage || unavailable.value) return
  const enabled = !current.visitorAdmission
  if (window.confirm(`确认${enabled ? '开启' : '关闭'}作品访客准入？`)) return change(current, 'WORK_VISITOR_ADMISSION_CHANGED', '/visitor-admission', 'PUT', { enabled })
}
function deleteDraft() {
  const current = item.value
  if (!current || current.everPublished || current.state !== 'DRAFT' || !authority.value?.draftDelete || unavailable.value || !window.confirm('永久删除此从未发布的草稿及其附件？此操作不可撤销。')) return
  return change(current, 'WORK_DRAFT_DELETED', '', 'DELETE')
}
function requestDeletion() {
  const current = item.value
  if (!current?.everPublished || !deletionReady.value || pendingDeletion.value || !authority.value?.deletionRequest || unavailable.value || !window.confirm('请求永久删除？作品将隐藏并进入七天等待期。')) return
  return change(current, 'WORK_DELETION_REQUESTED', '/deletion-requests', 'POST')
}
function cancelDeletion() {
  const current = item.value, request = deletion.value
  if (!current || !request || !['WAITING', 'HELD'].includes(request.state) || !authority.value?.deletionCancel || unavailable.value || !window.confirm('确认撤销永久删除请求，并恢复此前状态？')) return
  return change(current, 'WORK_DELETION_CANCELLED', `/deletion-requests/${request.requestId}/cancel`, 'POST', { requestVersion: request.revision }, request)
}
function holdDeletion() {
  const current = item.value, request = deletion.value
  if (!current || !request || !['WAITING', 'HELD'].includes(request.state) || !authority.value?.platformReview || unavailable.value) return
  const reason = holdReason.value.trim()
  if (!reason || [...reason].length > 512 || /[\p{Cc}\p{Cs}\u2028\u2029]/u.test(holdReason.value)) { governanceError.value = '请填写不超过 512 字的单行理由。'; return }
  const held = request.state === 'WAITING'
  if (!window.confirm(`确认${held ? '暂停' : '解除暂停'}此删除请求？原定执行时间不变。`)) return
  governanceError.value = ''
  return run({ work: current.workId, target: request.requestId, action: held ? 'WORK_DELETION_HELD' : 'WORK_DELETION_UNHELD', version: String(BigInt(current.version) + 1n) }, operation => submitWorkOperation(`/api/v1/platform/works/${current.workId}/deletion-requests/${request.requestId}/hold`, 'PUT', operation, { version: current.version, requestVersion: request.revision, held, reason }, request.revision))
}
</script>

<template>
  <WorkspaceCard :title="item?.title ?? '作品详情'" icon="cube">
    <template #action><button v-if="!removed" class="button secondary" :disabled="busy || loading || fileBusy || creditBusy" @click="load()">重新读取</button></template>
    <p v-if="loading" role="status">正在读取当前作品与权限…</p>
    <p v-if="checkingPublishCredits" role="status">正在读取待确认署名…</p>
    <p v-if="busy" role="status">正在处理操作…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="problem" role="alert">{{ problem }}</p>
    <p v-if="readError || governanceError" role="alert">{{ readError || governanceError }}</p>
    <div v-if="unresolved" class="actions"><button class="button secondary" :disabled="busy" @click="lookup">查询原操作</button><button class="button secondary" :disabled="busy" @click="dismissOperation">结束查证</button></div>
    <p v-if="removed">草稿已删除，文件清理由服务端处理。</p>
    <template v-if="item">
      <div class="inline-tags"><span class="status-tag">{{ labels[item.state] }}</span><span class="status-tag">{{ item.owner.type === 'PERSONAL' ? '个人作品' : '项目作品' }}</span></div>
      <p>更新于 <time :datetime="item.updatedAt">{{ protectedLocalTime(item.updatedAt) }}</time></p>
      <p v-if="item.summary" class="work-plain">{{ item.summary }}</p>
      <p v-if="item.coverFileId"><a class="text-link" :href="workFileContent(item.workId, item.coverFileId)" download>下载封面文件</a></p>
      <ContentLikeControl v-if="!platformConsole && item.likes" :target="{ kind: 'WORK', id: item.workId }" :state="item.likes" :session-ref="likeSession" @invalidated="load()" />
      <h3>正文原文</h3>
      <p v-if="item.referenceContent && !referenceBody" role="status">请重新读取作品正文。</p>
      <ContentMarkdown
        v-else-if="referenceBody?.markdown || item.body !== null" :source="referenceBody?.markdown ?? item.body ?? ''" :work-id="item.workId" :resources="referenceBody?.resources"
        :reading-progress="!platformConsole && principal && item.state !== 'DRAFT' && item.visibility !== 'PRIVATE' && !localDraft.ready.value ? { principal, revision: item.version } : undefined"
      />
      <p v-else>这部作品暂无正文。</p>
      <LazyResourceBacklinks v-if="!localDraft.ready.value && item.state !== 'DRAFT'" :id="item.workId" kind="work" :revision="item.version" />
      <div v-if="authority?.mutable && !localDraft.ready.value" class="actions"><button class="button primary" :disabled="unavailable" @click="startEdit">编辑当前内容</button></div>
      <p v-if="draftSaving" role="status">{{ localDraft.ready.value ? '正在同步云端…' : '正在核对编辑权限并读取草稿…' }}</p>
      <p v-if="invalidDraft || !localDraft.ready.value && localDraft.error.value" role="alert">{{ invalidDraft || localDraft.error.value }}</p>
      <form v-if="localDraft.ready.value && authority?.mutable" class="work-form" @submit.prevent="prepareSave">
        <h3>编辑内容</h3>
        <ContentDraftStatus :unsynced="localDraft.unsynced.value" :writing="localDraft.writing.value" :error="localDraft.error.value" :conflict="localDraft.conflict.value" :labels="fieldLabels" :disabled="unavailable" @discard="localDraft.discard" @review="localDraft.refreshRemote" @resolve="localDraft.resolve" />
        <label>标题（必填） <input v-model="title" required :readonly="unavailable || !!localDraft.conflict.value"/></label>
        <label>简介 <textarea v-model="summary" rows="3" :readonly="unavailable || !!localDraft.conflict.value" /></label>
        <button type="button" class="button secondary" :aria-expanded="editingTags" :disabled="unavailable" @click="editingTags = !editingTags">{{ editingTags ? '不修改标签' : '编辑标签' }}</button>
        <template v-if="editingTags">
          <WorkTagInput v-if="tagVersion" v-model="chosenTags" :project="item.owner.type === 'PROJECT' ? item.owner.id : undefined" :state="item.state" :disabled="unavailable || !!localDraft.conflict.value" />
          <ListState v-else :loading="tagRead.status === 'loading'" :error="tagRead.status === 'error' ? describeWorkError(tagRead.error) : ''" :empty="false" empty-message="" @retry="refreshTags" />
        </template>
        <LazyContentEditor
          v-model="body" label="正文" :readonly="unavailable || !!localDraft.conflict.value" :saving="draftSaving" :saved-version="savedVersion"
          :work-id="item.workId" :local-images="localDraft.images.value" :image-budget="workImageBudget" :reference-authoring="referenceAuthoring" @images="localDraft.images.value = $event" />
        <div class="actions"><button class="button primary" :disabled="unavailable || !!localDraft.conflict.value">保存内容</button><button type="button" class="button secondary" :disabled="unavailable" @click="localDraft.close">关闭编辑</button></div>
      </form>
      <details v-if="authority" class="work-governance">
        <summary>状态、可见性与治理</summary>
        <p v-if="item.owner.type === 'PROJECT'">此作品继承项目可见性与访客准入。</p>
        <p v-else>{{ item.visibility === 'PRIVATE' ? '私有' : '成员可见' }} · 访客准入{{ item.visitorAdmission ? '开启' : '关闭' }}。获准访客还须具有当前有效的指定作品授权。</p>
        <div class="actions">
          <button v-for="action in lifeActions" :key="action" class="button secondary" :disabled="unavailable" @click="lifecycle(action)">{{ lifecycleLabels[action] }}</button>
          <button v-if="authority.visibilityManage" class="button secondary" :disabled="unavailable" @click="changeVisibility">{{ item.visibility === 'PRIVATE' ? '改为成员可见' : '改为私有' }}</button>
          <button v-if="authority.visitorAdmissionManage" class="button secondary" :disabled="unavailable" @click="changeAdmission">{{ item.visitorAdmission ? '关闭' : '开启' }}访客准入</button>
        </div>
        <dialog v-if="publication" ref="publicationDialog" :aria-labelledby="publicationTitle" @cancel.prevent="closePublication">
          <form @submit.prevent="publishSelected">
            <h3 :id="publicationTitle">{{ publication.edit ? '确认保存已发布作品' : '确认发布作品' }}</h3>
            <p>{{ publication.work.title }}</p>
            <p v-if="publication.notice" role="status">{{ publication.notice }}</p>
            <LazyPublicationMentions v-model="notifyMentions" :candidates="publicationCandidates" :disabled="unavailable" />
            <div class="actions">
              <button type="button" class="button secondary" @click="closePublication">取消</button>
              <button type="submit" class="button primary" :disabled="unavailable">{{ publication.edit ? '保存' : '发布' }}</button>
            </div>
          </form>
        </dialog>
        <p v-if="pendingDeletion">永久删除：{{ deletionLabels[pendingDeletion.state] }} · 原定时间 {{ protectedLocalTime(pendingDeletion.dueAt) }}</p>
        <div v-if="authority.draftDelete || authority.deletionRequest || authority.deletionCancel" class="actions">
          <button v-if="authority.draftDelete && !item.everPublished && item.state === 'DRAFT'" class="button secondary" :disabled="unavailable" @click="deleteDraft">永久删除未发布草稿</button>
          <button v-if="authority.deletionRequest && item.everPublished && deletionReady && !pendingDeletion" class="button secondary" :disabled="unavailable" @click="requestDeletion">请求永久删除</button>
          <button v-if="authority.deletionCancel && pendingDeletion && ['WAITING', 'HELD'].includes(pendingDeletion.state)" class="button secondary" :disabled="unavailable" @click="cancelDeletion">撤销永久删除请求</button>
          <NuxtLink v-if="authority.deletionRequest && item.everPublished" class="text-link" to="/me/security">会话与近期密码认证</NuxtLink>
        </div>
        <form v-if="authority.platformReview && pendingDeletion && ['WAITING', 'HELD'].includes(pendingDeletion.state)" class="work-form" @submit.prevent="holdDeletion">
          <h3>平台删除审阅</h3>
          <label>审阅理由（必填） <input v-model="holdReason" required :disabled="unavailable"/></label>
          <div class="actions"><button class="button secondary" :disabled="unavailable || !holdReason.trim()">{{ pendingDeletion.state === 'HELD' ? '解除暂停' : '暂停删除' }}</button></div>
        </form>
      </details>
    </template>
  </WorkspaceCard>
  <WorkAttachments v-if="item" :key="item.workId + ':' + inventoryGeneration" :work="item" :management="inventory" :editable="authority?.mutable === true" :platform-console="platformConsole && authority?.platformReview === true" :blocked="blocked || loading || creditBusy || draftSaving" @image="insertImage" @working="fileBusy = $event" @changed="load($event, true)" />
  <WorkCredits v-if="item" :work="item" :principal="principal" :platform-console="platformConsole" :manage="platformConsole ? authority?.platformReview === true : authority?.attributionManage === true" :blocked="blocked || loading || fileBusy || draftSaving" @working="creditBusy = $event" @changed="load($event, true)" />
  <WorkAudit v-if="item && inventory" :id="item.workId" />
  <PlatformWorkInterventions
    v-if="platformConsole && item && authority?.platformReview" :work="item" :deletion="deletion" :disabled="unavailable"
    @changed="load($event, true)" @invalidated="emit('invalidated')" />
</template>

<style scoped>
.work-plain {
  max-width: 76ch;
  line-height: 1.7;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.work-form {
  display: grid;
  gap: .75rem;
  margin-block-start: 1.5rem;
}

.work-form :is(input:not([type="checkbox"], [hidden]), textarea) {
  width: 100%;
  display: block;
  min-height: 2.75rem;
}
.work-governance { margin-block-start: 1.5rem; }

.work-governance > summary {
  cursor: pointer;
  min-height: 2.75rem;
}
</style>
