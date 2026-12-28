<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import { ApiFailure } from '~/utils/api'
import {
  acknowledgeAnnouncement, announcementContent, announcementDownload, announcementExpiry, announcementFailure, announcementFileAccept,
  commandAnnouncement, deleteAnnouncementDraft, pinAnnouncement, readAnnouncement, readAnnouncementAudience, readAnnouncementAuthority, readAnnouncementBody,
  readAnnouncementDraft, readAnnouncementFiles, readAnnouncementOwnAck, readAnnouncementPublicationMentions, replaceAnnouncementFiles, uploadAnnouncementFile, validateAnnouncementFile,
} from '~/utils/announcements'
import type { Acknowledgement, Attachment, CheckedAnnouncement, Command, Content, OperationSnapshot, Presentation, Receipt, ReceiptAction } from '~/utils/announcements'
import { useAnnouncementOperations } from '~/utils/announcements-operations'
import { bulletinPriorities, bulletinScopeLabels, readAnnouncementConfirmation } from '~/utils/bulletins'
import type { BulletinScope, Confirmation } from '~/utils/bulletins'
import { protectedLocalTime } from '~/utils/protected-page'
import { scopedReferenceAuthoring } from '~/utils/reference-authoring'

const props = defineProps<{ id: string, principalId: string, returnTo?: RouteLocationRaw, scope?: BulletinScope }>()
const emit = defineEmits<{ changed: [] }>()
const item = shallowRef<CheckedAnnouncement | null>(null)
const referenceAuthoring = computed(() => item.value
  ? scopedReferenceAuthoring({ kind: 'announcement', id: item.value.announcementId, bulletinScope: { scopeKind: item.value.scopeKind, scopeId: item.value.scopeId } })
  : undefined)
const referenceBody = shallowRef<Awaited<ReturnType<typeof readAnnouncementBody>>>()
const readError = ref('')
const loading = ref(false)
const deleted = ref(false)
const ownAck = shallowRef<Acknowledgement | null>(null)
const ownAckError = ref('')
const publicFiles = shallowRef<Attachment[] | null>(null)
const publicFileError = ref('')
const canManage = ref<boolean | null>(null)
const authorityError = ref('')
const draft = shallowRef<Awaited<ReturnType<typeof readAnnouncementDraft>>>(null)
const draftFiles = shallowRef<Attachment[] | null>(null)
const draftError = ref('')
const audience = shallowRef<Awaited<ReturnType<typeof readAnnouncementAudience>> | null>(null)
const audienceError = ref('')
const audienceBusy = ref(false)
const progress = shallowRef<Confirmation | null>(null)
const progressError = ref('')
const progressBusy = ref(false)
const editing = reactive<Content>({ title: '', body: '' })
const savingText = ref(false)
let submittedText: Content | null = null
const draftLabels = { title: '草稿标题', body: '草稿正文' }
async function draftBase(detail: CheckedAnnouncement, current: typeof draft.value) {
  const source = !current && detail.referenceContent ? await readAnnouncementBody(detail, 'author') : undefined
  return { version: detail.etag, fields: { title: current?.title ?? detail.title ?? '', body: current?.body ?? source?.markdown ?? detail.body ?? '' }, updatedAt: current?.updatedAt ?? detail.updatedAt }
}
const localDraft = useContentDraft({
  key: () => [props.principalId, 'announcement', props.id],
  fields: () => ({ ...editing }),
  apply: (fields) => { editing.title = fields.title ?? ''; editing.body = fields.body ?? '' },
  async readRemote() {
    const detail = await readAnnouncement(props.id)
    if (!['DRAFT', 'PUBLISHED'].includes(detail.state) || !await readAnnouncementAuthority(props.id)) { canManage.value = false; return null }
    const fresh = await readAnnouncementDraft(detail)
    const files = fresh ? await readAnnouncementFiles(props.id, true) : null
    const remote = await draftBase(detail, fresh)
    if ((await readAnnouncement(props.id)).etag !== detail.etag) throw new Error('Representation changed')
    if (item.value?.etag !== detail.etag) referenceBody.value = undefined
    item.value = detail; draft.value = fresh; draftFiles.value = files
    return remote
  },
})
const presentation = reactive<Presentation>({ priority: 'NORMAL', requiresAck: false, visitorAdmission: false, expiresAt: null })
const replaceExpiry = ref(false)
const expiry = ref('')
const notifyAudience = ref(false)
const notifyMentions = ref<string[]>([])
function mentionCandidates(signal: AbortSignal) {
  return item.value ? readAnnouncementPublicationMentions(item.value, signal) : Promise.resolve([])
}
const explanation = ref('')
const file = shallowRef<File | null>(null)
const omitted = ref<string[]>([])
const pin = ref<'1' | '2' | '3' | ''>('')
const selectedAction = ref<ManageAction | ''>('')
const confirmed = ref(false)
const inputError = ref('')
let generation = 0
const { busy, unknown, error, snapshot, receipt, submit, reconcile } = useAnnouncementOperations()
const locked = computed(() => loading.value || busy.value || unknown.value || audienceBusy.value || savingText.value)
const contentEditable = computed(() => item.value?.state === 'DRAFT' || item.value?.state === 'PUBLISHED')
const textSaved = computed(() => localDraft.ready.value && !localDraft.conflict.value && draft.value !== null && editing.title === draft.value.title && editing.body === draft.value.body)
const draftClean = computed(() => textSaved.value && omitted.value.length === 0 && file.value === null)
const restorable = computed(() => !item.value?.expiresAt || Date.parse(item.value.expiresAt) > Date.now())
type ManageAction = Command | 'PIN_CHANGED' | 'DRAFT_DELETED' | 'DRAFT_FILES_CHANGED' | 'FILE_UPLOADED'
const labels: Record<ManageAction, string> = {
  SAVE_DRAFT: '保存正文草稿', PUBLISH: '正式发布', CORRECT: '发布更正修订', PRESENTATION: '更新优先级、受众与到期设置',
  ARCHIVE: '归档', RESTORE: '恢复发布', WITHDRAW: '撤回（不可恢复）', CANCEL_DRAFT: '丢弃纠正草稿',
  PIN_CHANGED: '更新置顶位置', DRAFT_DELETED: '删除未发布草稿', DRAFT_FILES_CHANGED: '从草稿移除所选附件', FILE_UPLOADED: '上传附件到草稿',
}
const draftWrite = computed((): ManageAction[] => localDraft.ready.value && !localDraft.conflict.value ? ['SAVE_DRAFT'] : [])
const options = computed((): ManageAction[] => {
  if (!item.value || !canManage.value) return []
  switch (item.value.state) {
    case 'DRAFT': return [...draftWrite.value, 'PRESENTATION', ...(draftClean.value && draftFiles.value !== null && restorable.value ? ['PUBLISH' as const] : []), 'DRAFT_DELETED']
    case 'PUBLISHED': return [...draftWrite.value, 'PRESENTATION', ...(draftClean.value && draftFiles.value !== null ? ['CORRECT' as const] : []), ...(draft.value ? ['CANCEL_DRAFT' as const] : []), 'PIN_CHANGED', 'ARCHIVE', 'WITHDRAW']
    case 'ARCHIVED': return ['PRESENTATION', ...(restorable.value ? ['RESTORE' as const] : []), ...(draft.value ? ['CANCEL_DRAFT' as const] : []), 'WITHDRAW']
    default: return []
  }
})
const applyable = computed(() => !draftError.value && selectedAction.value !== '' && (options.value.includes(selectedAction.value) || (canManage.value && contentEditable.value && textSaved.value && draftFiles.value !== null && ['DRAFT_FILES_CHANGED', 'FILE_UPLOADED'].includes(selectedAction.value))))
watch([selectedAction, notifyAudience, draftClean], () => { confirmed.value = false; inputError.value = '' })
watch(() => presentation.priority, (priority) => { if (priority === 'NORMAL') presentation.requiresAck = false })

async function load() {
  const request = ++generation
  loading.value = true; item.value = null; referenceBody.value = undefined; readError.value = ''; ownAck.value = null; ownAckError.value = ''
  publicFiles.value = null; publicFileError.value = ''; canManage.value = null; authorityError.value = ''
  draft.value = null; draftFiles.value = null; draftError.value = ''; audience.value = null; audienceError.value = ''
  progress.value = null; progressError.value = ''; progressBusy.value = false
  selectedAction.value = ''; confirmed.value = false; omitted.value = []; file.value = null
  try {
    const detail = await readAnnouncement(props.id)
    if (request !== generation) return
    if (props.scope && (detail.scopeKind !== props.scope.kind || detail.scopeId !== props.scope.id)) {
      readError.value = '未找到记录，或当前没有读取权限。'
      return
    }
    const [authority, ack, attachments, references] = await Promise.allSettled([
      detail.state === 'WITHDRAWN' ? Promise.resolve(false) : readAnnouncementAuthority(props.id),
      detail.state === 'PUBLISHED' && detail.requiresAck ? readAnnouncementOwnAck(props.id, props.principalId) : Promise.resolve(null),
      detail.state === 'PUBLISHED' || detail.state === 'ARCHIVED' ? readAnnouncementFiles(props.id, false) : Promise.resolve(null),
      detail.referenceContent ? readAnnouncementBody(detail, 'reader') : Promise.resolve(undefined),
    ])
    if (request !== generation) return
    let checkedDraft: Awaited<ReturnType<typeof readAnnouncementDraft>> = null
    let checkedFiles: Attachment[] | null = null
    if (authority.status === 'fulfilled' && authority.value) {
      try {
        checkedDraft = await readAnnouncementDraft(detail)
        if (checkedDraft) checkedFiles = await readAnnouncementFiles(props.id, true)
      }
      catch (cause) { if (request === generation) draftError.value = announcementFailure(cause) }
    }
    // Separate caller-dependent resources do not carry the stable detail's ETag.
    // Bracket their reads so we never attach their results to a changed revision.
    if ((await readAnnouncement(props.id)).etag !== detail.etag) throw new Error('Representation changed')
    if (request !== generation) return
    item.value = detail
    if (references.status === 'fulfilled') referenceBody.value = references.value
    if (authority.status === 'fulfilled') canManage.value = authority.value
    else authorityError.value = announcementFailure(authority.reason)
    if (ack.status === 'fulfilled') ownAck.value = ack.value
    else ownAckError.value = announcementFailure(ack.reason)
    if (attachments.status === 'fulfilled') publicFiles.value = attachments.value
    else publicFileError.value = announcementFailure(attachments.reason)
    draft.value = checkedDraft; draftFiles.value = checkedFiles
    if (canManage.value && contentEditable.value && !draftError.value) {
      const remote = await draftBase(detail, checkedDraft)
      if (request !== generation) return
      if (localDraft.ready.value) localDraft.review(remote)
      else await localDraft.open(remote)
      if (request !== generation) return
    } else localDraft.hide()
    Object.assign(presentation, { priority: detail.priority, requiresAck: detail.requiresAck, visitorAdmission: detail.visitorAdmission, expiresAt: detail.expiresAt })
    replaceExpiry.value = false; expiry.value = ''; notifyAudience.value = false; notifyMentions.value = []; explanation.value = ''
    pin.value = detail.pinPosition === 1 ? '1' : detail.pinPosition === 2 ? '2' : detail.pinPosition === 3 ? '3' : ''
    if (canManage.value && detail.state === 'PUBLISHED' && detail.requiresAck) void loadProgress()
  }
  catch (cause) {
    if (request === generation) {
      readError.value = announcementFailure(cause)
      if (cause instanceof ApiFailure && [401, 403, 404].includes(cause.status ?? 0)) localDraft.hide()
    }
  }
  finally { if (request === generation) loading.value = false }
}
async function loadProgress() {
  const revision = item.value?.revisionId
  if (!revision || !canManage.value || progressBusy.value) return
  const request = generation
  progressBusy.value = true; progress.value = null; progressError.value = ''
  try {
    const result = await readAnnouncementConfirmation(props.id, revision)
    if (request === generation) progress.value = result
  }
  catch (cause) { if (request === generation) progressError.value = announcementFailure(cause) }
  finally { if (request === generation) progressBusy.value = false }
}
async function loadAudience(cursor: string | null = null) {
  const current = item.value
  if (!current || !canManage.value || locked.value || !current.requiresAck || current.state !== 'PUBLISHED') return
  const request = generation
  audienceBusy.value = true; audience.value = null; audienceError.value = ''
  try {
    const result = await readAnnouncementAudience(props.id, cursor)
    const after = await readAnnouncement(props.id)
    if (request !== generation) return
    if (after.etag !== current.etag) throw new Error('Representation changed')
    audience.value = result
  }
  catch (cause) { if (request === generation) audienceError.value = announcementFailure(cause) }
  finally { if (request === generation) audienceBusy.value = false }
}
async function checkedBeforeWrite(baseline: CheckedAnnouncement, manage: boolean, checkDraft: boolean) {
  const latest = await readAnnouncement(props.id)
  if (latest.etag !== baseline.etag || (manage && !await readAnnouncementAuthority(props.id))) throw new Error('Read precondition changed')
  if (checkDraft) {
    const fresh = await readAnnouncementDraft(latest)
    const current = draft.value
    if (!fresh ? current !== null : !current || fresh.updatedAt !== current.updatedAt || fresh.title !== current.title || fresh.body !== current.body) throw new Error('Draft changed')
    if (fresh && draftFiles.value !== null) {
      const files = await readAnnouncementFiles(props.id, true)
      const ids = new Set(draftFiles.value.map(row => row.fileId))
      if (files.length !== ids.size || files.some(row => !ids.has(row.fileId))) throw new Error('Draft files changed')
    }
  }
  return latest
}
async function acknowledge() {
  const baseline = item.value
  if (!baseline || !baseline.revisionId || ownAck.value?.acknowledged !== false || locked.value) return
  const result = await submit({ action: 'ANNOUNCEMENT_ACKNOWLEDGED', announcementId: props.id, targetId: baseline.revisionId }, async () => {
    const latest = await checkedBeforeWrite(baseline, false, false)
    const currentAck = await readAnnouncementOwnAck(props.id, props.principalId)
    if (currentAck.acknowledged) throw new Error('Already acknowledged')
    return saved => acknowledgeAnnouncement(latest, saved)
  })
  if (result) await finish(result)
}
function chooseAction(action: ManageAction) {
  selectedAction.value = action; confirmed.value = false; inputError.value = ''; notifyMentions.value = []
}
async function saveDraftText() {
  savingText.value = true
  try {
    if (!await localDraft.prepareCommit()) return
    const expected = localDraft.base.value?.version
    const remote = await localDraft.refreshRemote()
    const checked = item.value
    if (!remote || !checked || remote.version !== expected || localDraft.conflict.value) return
    try { submittedText = announcementContent(editing) }
    catch { inputError.value = '请检查草稿标题和正文的文本限制。'; return }
    const content = submittedText
    const result = await submit({ action: 'ANNOUNCEMENT_SAVE_DRAFT', announcementId: props.id }, async () => (saved: OperationSnapshot) => {
      return commandAnnouncement(checked, 'SAVE_DRAFT', saved, content)
    })
    if (result) await finish(result)
    else if (!unknown.value) await localDraft.refreshRemote()
  } finally {
    savingText.value = false
    if (!unknown.value) localDraft.finishSubmission()
  }
}
async function apply() {
  const baseline = item.value, action = selectedAction.value
  if (!baseline || !action || !applyable.value || !confirmed.value || locked.value) return
  inputError.value = ''
  if (action === 'SAVE_DRAFT') { await saveDraftText(); return }
  let input: Partial<Content & Presentation & { explanation: string, notifyAudience: boolean, notifyMentions: string[] }> = {}
  const selectedFile = file.value, files = draftFiles.value ?? []
  const kept = files.filter(row => !omitted.value.includes(row.fileId))
  try {
    if (action === 'PRESENTATION') input = { ...presentation, expiresAt: replaceExpiry.value ? announcementExpiry(expiry.value) : baseline.expiresAt }
    if (action === 'PUBLISH' || action === 'CORRECT') input = { notifyAudience: notifyAudience.value, notifyMentions: [...notifyMentions.value] }
    if (action === 'WITHDRAW') {
      if (!explanation.value.trim() || /(?![\t\n\r])[\p{Cc}\p{Cs}]/u.test(explanation.value)) throw new Error('Invalid explanation')
      input = { explanation: explanation.value }
    }
    if (action === 'FILE_UPLOADED') { if (!selectedFile) throw new Error('File required'); validateAnnouncementFile(selectedFile, files) }
    if (action === 'DRAFT_FILES_CHANGED' && kept.length === files.length) throw new Error('Select files to remove')
  }
  catch { inputError.value = '请检查标题、到期时间、撤回说明或附件选择；文件限额为 10 件、单件 20 MB、总计 50 MB。'; return }
  const position = pin.value || null
  const result = await submit({ action: `ANNOUNCEMENT_${action}` as ReceiptAction, announcementId: props.id }, async () => {
    const latest = await checkedBeforeWrite(baseline, true, ['PUBLISH', 'CORRECT', 'CANCEL_DRAFT', 'DRAFT_DELETED', 'DRAFT_FILES_CHANGED', 'FILE_UPLOADED'].includes(action))
    return (saved: OperationSnapshot) => {
      if (action === 'PIN_CHANGED') return pinAnnouncement(latest, position, saved)
      if (action === 'DRAFT_DELETED') return deleteAnnouncementDraft(latest, saved)
      if (action === 'DRAFT_FILES_CHANGED') return replaceAnnouncementFiles(latest, kept, saved)
      if (action === 'FILE_UPLOADED') {
        if (!selectedFile) throw new Error('Missing upload')
        return uploadAnnouncementFile(latest, selectedFile, files, saved)
      }
      return commandAnnouncement(latest, action, saved, input)
    }
  })
  if (result) await finish(result)
}
async function finish(result: Receipt) {
  emit('changed')
  if (result.action === 'ANNOUNCEMENT_DRAFT_DELETED') { deleted.value = true; item.value = null; localDraft.hide(); return }
  if (result.action === 'ANNOUNCEMENT_SAVE_DRAFT' && submittedText) {
    await localDraft.markSynced({ ...submittedText }, `saved:${result.operationId}`)
    submittedText = null
  }
  await load()
}
async function readReceipt() {
  const unresolved = unknown.value
  const result = await reconcile()
  if (result && unresolved) await finish(result)
}
onMounted(load)
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <WorkspaceCard title="公告详情" icon="bell">
    <div class="actions">
      <button v-if="!deleted" class="button secondary" :disabled="locked" @click="load">重新读取详情</button>
      <NuxtLink class="button secondary" :to="returnTo ?? '/announcements'" :replace="!!returnTo">关闭详情</NuxtLink>
    </div>
    <p v-if="loading" class="state-message" role="status">正在读取公告与当前可用操作…</p>
    <p v-else-if="readError" class="state-message" role="alert">{{ readError }}</p>
    <p v-else-if="deleted" role="status">未发布草稿已删除。</p>
    <template v-else-if="item">
      <h3>{{ item.title ?? '已撤回公告' }}</h3>
      <p class="inline-tags">
        <span class="status-tag">{{ { DRAFT: '草稿', PUBLISHED: '已发布', ARCHIVED: '已归档', WITHDRAWN: '已撤回' }[item.state] }}</span>
        <span v-if="item.state !== 'WITHDRAWN'" class="status-tag">{{ { NORMAL: '普通', IMPORTANT: '重要', URGENT: '紧急' }[item.priority] }}</span>
        <span v-if="item.pinPosition" class="status-tag">置顶 {{ item.pinPosition }}</span>
      </p>
      <dl class="identity-details">
        <dt>作用域</dt><dd>{{ { PLATFORM: '平台', SERVER: '服务器', PROJECT: '项目' }[item.scopeKind] }}<span v-if="item.scopeId"> · {{ item.scopeId }}</span></dd>
        <template v-if="item.state !== 'WITHDRAWN'">
          <dt>要求阅读确认</dt><dd>{{ item.requiresAck ? '是' : '否' }}</dd>
          <dt>访客受众</dt><dd>{{ item.visitorAdmission ? '允许符合当前授权条件的访客' : '未启用访客准入' }}</dd>
          <dt>当前修订</dt><dd>{{ item.revisionId ?? '尚未发布' }}</dd>
          <dt>最近更新</dt><dd>{{ protectedLocalTime(item.updatedAt) }}</dd>
          <dt>到期</dt><dd>{{ item.expiresAt ? protectedLocalTime(item.expiresAt) : '未设到期时间' }}</dd>
        </template>
        <template v-else-if="item.withdrawnAt"><dt>撤回时间</dt><dd>{{ protectedLocalTime(item.withdrawnAt) }}</dd></template>
      </dl>
      <p v-if="item.state === 'WITHDRAWN'" class="announcement-text">{{ item.withdrawalExplanation }}</p>
      <p v-else-if="item.referenceContent && !referenceBody" role="alert">当前无法读取公告正文，请重新读取详情。</p>
      <ContentMarkdown v-else-if="referenceBody?.markdown || item.body" :source="referenceBody?.markdown ?? item.body ?? ''" :resources="referenceBody?.resources" />
      <LazyResourceBacklinks v-if="item.revisionId" :id="item.announcementId" kind="announcement" :revision="item.version" />
      <section v-if="item.state === 'PUBLISHED' || item.state === 'ARCHIVED'" aria-label="当前修订附件">
        <h4>当前修订附件</h4>
        <p v-if="publicFileError" role="alert">{{ publicFileError }}</p>
        <ul v-else-if="publicFiles?.length"><li v-for="row in publicFiles" :key="row.fileId"><a class="text-link" :href="announcementDownload(id, row.fileId)" download>{{ row.displayName }}</a> · {{ row.size.toLocaleString() }} 字节</li></ul>
        <p v-else-if="publicFiles">没有附件。</p>
      </section>
      <section v-if="item.state === 'PUBLISHED' && item.requiresAck" aria-label="本人阅读确认">
        <h4>本人阅读确认</h4>
        <p v-if="ownAckError" role="alert">{{ ownAckError }} 本人确认状态未知。</p>
        <p v-else-if="ownAck?.acknowledged && ownAck.acknowledgedAt">已确认当前修订 · {{ protectedLocalTime(ownAck.acknowledgedAt) }}</p>
        <template v-else-if="ownAck">
          <p>尚未确认当前修订。确认只表示已阅读，不代表同意。</p>
          <button class="button primary" :disabled="locked" @click="acknowledge">确认我已阅读此修订</button>
        </template>
      </section>
      <p v-if="authorityError" role="alert">管理权限尚未确认：{{ authorityError }}</p>
      <section v-if="canManage" class="announcement-form" aria-label="当前作用域公告管理">
        <h3>公告管理</h3>
        <p v-if="draftError" role="alert">草稿或附件状态未知：{{ draftError }}</p>
        <p v-if="contentEditable && !localDraft.ready.value && localDraft.error.value" role="alert">{{ localDraft.error.value }}</p>
        <fieldset v-if="contentEditable && !draftError && localDraft.ready.value" class="announcement-form" :disabled="locked">
          <legend>{{ item.state === 'DRAFT' ? '发布草稿' : '纠正草稿' }}</legend>
          <p v-if="item.state === 'PUBLISHED'">{{ draft ? '已有纠正草稿。当前读者仍看到已发布修订。' : '没有纠正草稿。编辑并明确保存后，才能提交新修订。' }}</p>
          <ContentDraftStatus :unsynced="localDraft.unsynced.value" :writing="localDraft.writing.value" :error="localDraft.error.value" :conflict="localDraft.conflict.value" :labels="draftLabels" :disabled="locked" @discard="localDraft.discard" @review="localDraft.refreshRemote" @resolve="localDraft.resolve" />
          <label>草稿标题 <input v-model="editing.title" required :readonly="!!localDraft.conflict.value"/></label>
          <LazyContentEditor v-model="editing.body" label="草稿正文" :readonly="!!localDraft.conflict.value" :reference-authoring="referenceAuthoring" />
          <p v-if="draft && !draftClean">存在未保存的草稿内容或附件选择。请先保存正文，再逐项提交附件变更。</p>
          <template v-if="draft && draftFiles">
            <h4>草稿附件（{{ draftFiles.length }} / 10）</h4>
            <p v-if="!draftFiles.length">草稿没有附件。</p>
            <ul v-else>
              <li v-for="row in draftFiles" :key="row.fileId">
                <label><input v-model="omitted" type="checkbox" :value="row.fileId"/> 移除草稿附件：{{ row.displayName }}</label>
                <a v-if="item.state === 'DRAFT'" class="text-link" :href="announcementDownload(id, row.fileId)" download>下载 {{ row.displayName }}</a>
              </li>
            </ul>
            <label>选择附件（单件最多 20 MB） <input type="file" :accept="announcementFileAccept" @change="file = ($event.target as HTMLInputElement).files?.[0] ?? null"/></label>
            <div class="actions">
              <button type="button" class="button secondary" :disabled="!file || !textSaved" @click="chooseAction('FILE_UPLOADED')">准备上传</button>
              <button type="button" class="button secondary" :disabled="!omitted.length || !textSaved" @click="chooseAction('DRAFT_FILES_CHANGED')">准备移除所选附件</button>
            </div>
          </template>
        </fieldset>
        <form class="announcement-form" @submit.prevent="apply">
          <fieldset class="announcement-form" :disabled="locked">
            <legend>选择并确认管理操作</legend>
            <label>操作
              <select v-model="selectedAction">
                <option value="">请选择</option>
                <option v-for="action in options" :key="action" :value="action">{{ labels[action] }}</option>
                <option v-if="selectedAction === 'FILE_UPLOADED'" value="FILE_UPLOADED">{{ labels.FILE_UPLOADED }}</option>
                <option v-if="selectedAction === 'DRAFT_FILES_CHANGED'" value="DRAFT_FILES_CHANGED">{{ labels.DRAFT_FILES_CHANGED }}</option>
              </select>
            </label>
            <template v-if="selectedAction === 'PRESENTATION'">
              <label>优先级 <select v-model="presentation.priority"><option value="NORMAL">普通</option><option value="IMPORTANT">重要</option><option value="URGENT">紧急</option></select></label>
              <label v-if="presentation.priority !== 'NORMAL'"><input v-model="presentation.requiresAck" type="checkbox"/> 要求阅读确认</label>
              <label><input v-model="presentation.visitorAdmission" type="checkbox"/> 允许已有匹配授权的访客阅读</label>
              <label><input v-model="replaceExpiry" type="checkbox"/> 更新到期时间</label>
              <label v-if="replaceExpiry">新的到期时间（本地时间，留空以清除） <input v-model="expiry" type="datetime-local"/></label>
            </template>
            <div v-if="selectedAction === 'PUBLISH' || selectedAction === 'CORRECT'" role="group" aria-label="发布前核对">
              <p>将发布「{{ draft?.title }}」 · {{ bulletinScopeLabels[item.scopeKind] }} <template v-if="item.scopeId">· {{ item.scopeId }}</template> · {{ bulletinPriorities[item.priority] }} · {{ draftFiles?.length ?? 0 }} 件附件。</p>
              <p>{{ item.requiresAck ? '需确认此修订' : '无需阅读确认' }} · {{ item.visitorAdmission ? '接纳获授权访客' : '不接纳访客' }} · {{ item.expiresAt ? `到期 ${protectedLocalTime(item.expiresAt)}` : '不限期' }}。</p>
              <label v-if="item.priority === 'NORMAL'"><input v-model="notifyAudience" type="checkbox"/> 向当前受众发送站内通知</label>
              <p v-else>会向当前受众发送站内通知。</p>
              <LazyPublicationMentions :key="`${item.version}:${selectedAction}`" v-model="notifyMentions" :candidates="mentionCandidates" :disabled="locked" />
            </div>
            <label v-if="selectedAction === 'WITHDRAW'">公开撤回说明（不含敏感信息） <textarea v-model="explanation" rows="3" required /></label>
            <label v-if="selectedAction === 'PIN_CHANGED'">置顶位置 <select v-model="pin"><option value="">取消置顶</option><option value="1">第 1 位</option><option value="2">第 2 位</option><option value="3">第 3 位</option></select></label>
            <p v-if="item.state === 'ARCHIVED' && !restorable">到期时间已过。请先更新或清除到期时间，再恢复发布。</p>
            <template v-if="selectedAction && applyable">
              <label><input v-model="confirmed" type="checkbox" required/> 我确认{{ labels[selectedAction] }}</label>
              <div class="actions"><button class="button primary" :disabled="!confirmed">{{ labels[selectedAction] }}</button></div>
            </template>
          </fieldset>
        </form>
        <p v-if="inputError" class="state-message" role="alert">{{ inputError }}</p>
        <section v-if="item.state === 'PUBLISHED' && item.requiresAck" aria-label="当前受众确认名单">
          <h4>当前受众确认名单</h4>
          <p>只包括当前需确认修订的当前受众，不是阅读次数或历史名单。</p>
          <p v-if="progressBusy" role="status">正在读取当前修订的确认进度…</p>
          <p v-else-if="progressError" role="alert">{{ progressError }}</p>
          <dl v-else-if="progress" class="identity-details">
            <dt>应确认</dt><dd>{{ progress.eligible }} 人</dd>
            <dt>已确认</dt><dd>{{ progress.confirmed }} 人</dd>
            <dt>待确认</dt><dd>{{ progress.pending }} 人</dd>
          </dl>
          <button class="button secondary" :disabled="locked" @click="loadAudience()">读取当前确认名单</button>
          <p v-if="audienceBusy" role="status">正在读取当前受众…</p>
          <p v-else-if="audienceError" role="alert">{{ audienceError }}</p>
          <template v-else-if="audience">
            <ul v-if="audience.items.length">
              <li v-for="row in audience.items" :key="row.principalId">
                <strong>{{ row.kind === 'DELETED_USER' ? '已删除用户' : row.displayName ?? (row.handle ? `@${row.handle}` : row.principalId) }}</strong>
                <span v-if="row.displayName && row.handle"> @{{ row.handle }}</span> ·
                <template v-if="row.acknowledgedAt">已确认 <time :datetime="row.acknowledgedAt">{{ protectedLocalTime(row.acknowledgedAt) }}</time></template>
                <template v-else>待确认</template>
              </li>
            </ul>
            <p v-else>{{ audience.nextCursor ? '本页没有名单条目，可以继续查询。' : '本页没有名单条目。' }}</p>
            <button v-if="audience.nextCursor" class="button secondary" :disabled="locked" @click="loadAudience(audience.nextCursor)">下一页确认名单</button>
          </template>
        </section>
      </section>
    </template>
    <p v-if="busy" role="status">正在处理操作…</p>
    <p v-else-if="error" class="state-message" role="alert">{{ error }}</p>
    <p v-else-if="receipt" role="status" class="announcement-text">服务端已确认{{ receipt.action === 'ANNOUNCEMENT_ACKNOWLEDGED' ? '本人阅读确认' : '此次操作' }}。<br/>回执：{{ receipt.operationId }} · {{ protectedLocalTime(receipt.acceptedAt) }}</p>
    <button v-if="snapshot" class="button secondary" :disabled="busy || loading || audienceBusy" @click="readReceipt">查询此次操作回执</button>
  </WorkspaceCard>
</template>

<style scoped>
.announcement-form {
  display: grid;
  gap: .75rem;
  min-inline-size: 0;
}
.announcement-form label { display: block; }

.announcement-form textarea {
  display: block;
  width: 100%;
}

.announcement-form :is(input:not([type="checkbox"]), select, textarea) {
  max-width: 100%;
  min-height: 44px;
}

.announcement-text {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-inline-size: 75ch;
}
</style>
