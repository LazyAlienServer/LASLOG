<script setup lang="ts">
import { fetchProjectAuthority } from '~/utils/projects'
import { describeWorkError, fetchWork, fetchWorkAuthority, fetchWorkDeletion, submitWorkOperation, workFileContent, workProjectCapability, workText } from '~/utils/works'
import type { Work, WorkAuthority, WorkDeletion, WorkVisibility } from '~/utils/works'
import { useWorkOperation } from '~/utils/works-operation'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{ id: string, principal: string | null }>()
const item = shallowRef<Work | null>(null)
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
const editor = shallowRef<Work | null>(null)
const title = ref(''), summary = ref(''), body = ref('')
const invalidDraft = ref('')
const fileBusy = ref(false)
const creditBusy = ref(false)
const inventoryGeneration = ref(0)
const labels = { DRAFT: '草稿', PUBLISHED: '已发布', ARCHIVED: '已归档' }
const lifecycleLabels = { PUBLISH: '发布', UNPUBLISH: '撤回为草稿', ARCHIVE: '归档', RESTORE: '恢复发布' }
let generation = 0
onBeforeUnmount(() => { generation++ })
const { busy, blocked, message, problem, unresolved, run, lookup, dismiss } = useWorkOperation(async (receipt, intent) => {
  if (intent.action === 'WORK_DRAFT_DELETED') { removed.value = true; item.value = null; editor.value = null; authority.value = null; return }
  if (intent.action === 'WORK_CONTENT_UPDATED') editor.value = null
  await load(receipt.workVersion, true)
  if (readError.value) throw new Error('Latest work unavailable')
  if (intent.action === 'WORK_CONTENT_UPDATED') inventoryGeneration.value++
})

async function load(expected: string | null = null, retain = false) {
  const stamp = ++generation
  loading.value = true; readError.value = ''; governanceError.value = ''; deletionReady.value = false; deletion.value = null; restore.value = false
  if (!retain) { item.value = null; authority.value = null }
  try {
    const current = await fetchWork(props.id)
    if (stamp !== generation) return
    if (expected !== null && BigInt(current.version) < BigInt(expected)) throw new Error('Stale work projection')
    item.value = current
    authority.value = null
    try {
      const access = await fetchWorkAuthority(props.id)
      if (stamp !== generation) return
      authority.value = access
      if (current.everPublished && (access.owner || access.platformReview || current.state === 'ARCHIVED' && current.owner.type === 'PROJECT')) {
        const request = await fetchWorkDeletion(props.id)
        if (stamp !== generation) return
        deletion.value = request; deletionReady.value = true
        if (current.state === 'ARCHIVED' && (!request || request.state === 'CANCELLED')) {
          if (current.owner.type === 'PERSONAL') restore.value = access.owner
          else if (access.owner || await workProjectCapability(current.owner.id, 'project.work.archive')) {
            const project = await fetchProjectAuthority(current.owner.id)
            if (stamp === generation) restore.value = project.mutable
          }
        }
      }
    }
    catch (error) { if (stamp === generation) governanceError.value = describeWorkError(error) }
  }
  catch (error) { if (stamp === generation) { item.value = null; authority.value = null; readError.value = describeWorkError(error) } }
  finally { if (stamp === generation) loading.value = false }
}
onMounted(() => { void load() })
const unavailable = computed(() => blocked.value || loading.value || fileBusy.value || creditBusy.value)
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
function startEdit() {
  if (!item.value || !authority.value?.mutable || unavailable.value) return
  if (editor.value && !window.confirm('丢弃未保存内容，从当前版本重新开始？')) return
  editor.value = item.value
  title.value = item.value.title; summary.value = item.value.summary ?? ''; body.value = item.value.body ?? ''; invalidDraft.value = ''
}
function insertImage(markdown: string) {
  if (!editor.value) startEdit()
  if (editor.value) body.value = `${body.value}${body.value ? '\n\n' : ''}${markdown}`
}
function change(current: Work, action: string, suffix: string, method: 'POST' | 'PUT' | 'DELETE', fields: Record<string, unknown> = {}, request?: WorkDeletion) {
  if (unavailable.value) return
  const version = action === 'WORK_DRAFT_DELETED' ? current.version : String(BigInt(current.version) + 1n)
  return run({ work: current.workId, action, target: request?.requestId ?? (action === 'WORK_DELETION_REQUESTED' ? undefined : current.workId), version }, operation => submitWorkOperation(`/api/v1/works/${current.workId}${suffix}`, method, operation, { version: current.version, ...fields }, request?.revision ?? current.version))
}
function save() {
  if (!editor.value || !item.value || editor.value.version !== item.value.version || !authority.value?.mutable || unavailable.value) return
  let content
  try { content = workText(title.value, summary.value, body.value) }
  catch (error) { invalidDraft.value = (error as Error).message; return }
  invalidDraft.value = ''
  return change(editor.value, 'WORK_CONTENT_UPDATED', '/content', 'PUT', content)
}
function lifecycle(action: keyof typeof lifecycleLabels) {
  if (!item.value || unavailable.value || !lifeActions.value.includes(action) || !window.confirm(`确认${lifecycleLabels[action]}此作品？`)) return
  const receipt = { PUBLISH: 'WORK_PUBLISHED', UNPUBLISH: 'WORK_UNPUBLISHED', ARCHIVE: 'WORK_ARCHIVED', RESTORE: 'WORK_RESTORED' }
  return change(item.value, receipt[action], '/lifecycle', 'PUT', { action })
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
    <p v-if="busy" role="status">正在处理操作…</p>
    <p v-if="message" role="status">{{ message }}</p>
    <p v-if="problem" role="alert">{{ problem }}</p>
    <p v-if="readError || governanceError" role="alert">{{ readError || governanceError }}</p>
    <div v-if="unresolved" class="actions"><button class="button secondary" :disabled="busy" @click="lookup">查询原操作</button><button class="button secondary" :disabled="busy" @click="dismiss">结束查证</button></div>
    <p v-if="removed">草稿已删除，文件清理由服务端处理。</p>
    <template v-if="item">
      <div class="inline-tags"><span class="status-tag">{{ labels[item.state] }}</span><span class="status-tag">{{ item.owner.type === 'PERSONAL' ? '个人作品' : '项目作品' }}</span></div>
      <p>更新于 <time :datetime="item.updatedAt">{{ protectedLocalTime(item.updatedAt) }}</time></p>
      <p v-if="item.summary" class="work-plain">{{ item.summary }}</p>
      <p v-if="item.coverFileId"><a class="text-link" :href="workFileContent(item.workId, item.coverFileId)" download>下载封面文件</a></p>
      <h3>正文原文</h3>
      <ContentMarkdown v-if="item.body !== null" :source="item.body" :work-id="item.workId" />
      <p v-else>这部作品暂无正文。</p>
      <div v-if="authority?.mutable && !editor" class="actions"><button class="button primary" :disabled="unavailable" @click="startEdit">编辑当前内容</button></div>
      <form v-if="editor" class="work-form" @submit.prevent="save">
        <h3>编辑内容</h3>
        <p v-if="editor.version !== item.version" role="alert">服务器版本已更改，当前草稿不会覆盖新版本。请先保留需要的文字，再从当前版本重新编辑。</p>
        <p v-if="!authority?.mutable && !loading" role="alert">当前写入权限不可用。可复制未保存文字，但不能提交。</p>
        <label>标题（必填） <input v-model="title" required :readonly="unavailable"/></label>
        <label>简介 <textarea v-model="summary" rows="3" :readonly="unavailable" /></label>
        <ContentEditor v-model="body" label="正文" :readonly="unavailable"  :work-id="item.workId" />
        <p v-if="invalidDraft" role="alert">{{ invalidDraft }}</p>
        <div class="actions"><button class="button primary" :disabled="unavailable || !authority?.mutable || editor.version !== item.version">保存内容</button><button type="button" class="button secondary" :disabled="unavailable || !authority?.mutable" @click="startEdit">从当前版本重新编辑</button><button type="button" class="button secondary" :disabled="unavailable" @click="editor = null">关闭编辑</button></div>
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
  <WorkAttachments v-if="item" :key="item.workId + ':' + inventoryGeneration" :work="item" :management="inventory" :editable="authority?.mutable === true" :blocked="blocked || loading || creditBusy" @image="insertImage" @working="fileBusy = $event" @changed="load($event, true)" />
  <WorkCredits v-if="item" :work="item" :principal="principal" :manage="authority?.attributionManage === true" :blocked="blocked || loading || fileBusy" @working="creditBusy = $event" @changed="load($event, true)" />
  <WorkAudit v-if="item && inventory" :id="item.workId" />
</template>

<style scoped>
.work-plain {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.work-form {
  display: grid;
  gap: .75rem;
  margin-block-start: 1.5rem;
}

.work-form :is(input, textarea) {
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
