<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { bulletinCreationScope, bulletinScopeLabels, bulletinStates, fixedBulletinScope } from '~/utils/bulletins'
import { fetchProjectAuthority } from '~/utils/projects'
import { inspectPoll, listPolls, pendingPolls, pollError, pollUuid, readPollReceipt, submitPoll } from '~/utils/polls'
import type { EntryState } from '~/utils/entry'
import type { CheckedPoll, Poll, PollAttempt, PollDraftOutcome, PollReceipt, PollScope, PollWrite } from '~/utils/polls'
const props = defineProps<{ entry: EntryState, serverId?: string, projectId?: string, projectCompose?: boolean, overview?: boolean, managementConsole?: boolean }>()
const localMarks = useContentDraftMarks(() => props.entry.principalId, 'poll')
const route = useRoute(), router = useRouter()
const session = useSession()
const fixed = computed(() => fixedBulletinScope(props.serverId, props.projectId))
const serverOverview = computed(() => props.overview && fixed.value?.kind === 'SERVER')
const member = computed(() => props.entry.relationship === 'MEMBER')
const platformAllowed = computed(() => member.value && props.entry.administrator)
const kind = ref<PollScope | ''>(platformAllowed.value ? 'PLATFORM' : ''), scopeId = ref('')
const createScope = computed(() => fixed.value === undefined ? (kind.value && (kind.value === 'PLATFORM'
  ? platformAllowed.value : pollUuid.test(scopeId.value)) ? { kind: kind.value, id: kind.value === 'PLATFORM' ? null : scopeId.value.toLowerCase() } : null) : fixed.value)
const list = ref<Poll[]>([]), listBusy = ref(false), listError = ref(''), listRead = ref(false)
const refresh = ref(0)
const pending = ref<Poll[]>([]), pendingCursor = ref<string | null>(null), pendingBusy = ref(false), pendingError = ref(''), pendingRead = ref(false)
let pendingRequested = false
let finishDraft: PollDraftOutcome | undefined
const selected = shallowRef<CheckedPoll | null>(null), detailBusy = ref(false), detailError = ref('')
const creating = ref(false), busy = ref(false), receipt = shallowRef<PollReceipt | null>(null), unknown = ref(false), notice = ref(''), attempt = shallowRef<PollAttempt | null>(null)
const createMode = ref<'routine' | 'intervention' | null>(null), createBusy = ref(false), createError = ref('')
const canInterveneOnCreate = ref(false)
const createRoutineAvailable = ref(false)
const createContext = ref(''), createReason = ref('')
let listGeneration = 0, createGeneration = 0
let pendingRequest: AbortController | undefined
let detailRequest: AbortController | undefined
let disposed = false
watch(kind, () => { scopeId.value = '' })
watch(createScope, () => {
  createGeneration++; creating.value = false; createMode.value = null; createError.value = ''; createBusy.value = false
})
watch(fixed, () => { listGeneration++; listBusy.value = false; void loadList() })
async function startCreation() {
  if (creating.value) { creating.value = false; return }
  const scope = createScope.value
  if (!scope || !member.value || !props.entry.principalId || createBusy.value) return
  const generation = ++createGeneration
  createBusy.value = true; createError.value = ''; createMode.value = null; createContext.value = ''; createReason.value = ''
  canInterveneOnCreate.value = false
  createRoutineAvailable.value = false
  try {
    if (scope.kind === 'PROJECT' && scope.id && platformAllowed.value) {
      const [direct, project] = await Promise.allSettled([bulletinCreationScope('polls', scope), fetchProjectAuthority(scope.id)])
      if (generation !== createGeneration) return
      canInterveneOnCreate.value = project.status === 'fulfilled' && project.value.mutable && project.value.platformReview
      createRoutineAvailable.value = direct.status === 'fulfilled'
      if (createRoutineAvailable.value) createMode.value = 'routine'
      else if (canInterveneOnCreate.value) createMode.value = 'intervention'
      else if (direct.status === 'rejected') throw direct.reason
    }
    else {
      await bulletinCreationScope('polls', scope)
      if (generation !== createGeneration) return
      createMode.value = 'routine'
    }
    creating.value = true
  }
  catch (e) { if (generation === createGeneration) createError.value = pollError(e) }
  finally { if (generation === createGeneration) createBusy.value = false }
}
function createDraft(body: Record<string, unknown>) {
  if (!createMode.value) return
  const intervention = createMode.value === 'intervention'
  const reason = createReason.value.trim()
  if (intervention && (!createContext.value || !reason || [...reason].length > 512 || /[\p{Cc}]/u.test(reason))) {
    createError.value = '平台项目干预需要选择背景并填写理由。'; return
  }
  void write({ path: intervention ? '/api/v1/platform/poll-interventions' : '/api/v1/polls', method: 'POST', action: 'POLL_CREATED', pollId: null,
    payload: { body: intervention ? { ...body, context: createContext.value, reason } : body } })
}
async function loadList() {
  const scope = fixed.value
  if (!serverOverview.value || !scope?.id || listBusy.value) return
  const generation = ++listGeneration
  listBusy.value = true; listError.value = ''; list.value = []; listRead.value = false
  try {
    const page = await listPolls(scope.kind, scope.id, false, null, true)
    if (generation !== listGeneration) return
    list.value = page.items; listRead.value = true
  }
  catch (e) { if (generation === listGeneration) listError.value = pollError(e) }
  finally { if (generation === listGeneration) listBusy.value = false }
}
function resetPending() {
  pendingRequest?.abort()
  pendingRequest = undefined
  pending.value = []; pendingCursor.value = null; pendingRead.value = false
  pendingBusy.value = false; pendingError.value = ''
}
async function loadPending(more = false) {
  if (disposed || session.resuming.value || fixed.value !== undefined || (more && pendingBusy.value)) return
  if (!more) resetPending()
  pendingRequested = true
  const request = pendingRequest = new AbortController()
  pendingBusy.value = true; pendingError.value = ''
  try {
    const page = await pendingPolls(more ? pendingCursor.value : null, request.signal)
    if (request.signal.aborted) return
    pending.value = more ? [...pending.value, ...page.items] : page.items
    pendingCursor.value = page.cursor; pendingRead.value = true
  }
  catch (e) { if (!request.signal.aborted) pendingError.value = pollError(e) }
  finally {
    if (pendingRequest === request) { pendingRequest = undefined; pendingBusy.value = false }
  }
}
async function loadDetail(id: string | null) {
  detailRequest?.abort()
  detailRequest = undefined
  selected.value = null; detailError.value = ''; detailBusy.value = false
  if (disposed || session.resuming.value || !id) return
  if (!pollUuid.test(id)) { detailError.value = '投票标识格式无效。'; return }
  const request = detailRequest = new AbortController()
  detailBusy.value = true
  try {
    const data = await inspectPoll(id.toLowerCase(), request.signal)
    if (request.signal.aborted) return
    if (fixed.value && (data.kind !== fixed.value.kind || data.scopeId !== fixed.value.id)) {
      detailError.value = '记录不存在或当前账号不可读取。'; return
    }
    selected.value = data
  }
  catch (e) { if (!request.signal.aborted) detailError.value = pollError(e) }
  finally {
    if (detailRequest === request) { detailRequest = undefined; detailBusy.value = false }
  }
}
const currentId = computed(() => !props.overview && fixed.value !== null && typeof route.query.poll === 'string' ? route.query.poll : null)
const { detail: detailRef, location } = useBulletinDetail('polls')
function draftLocation(id: string) {
  return location(id, fixed.value === undefined && !props.managementConsole ? 'manage' : undefined)
}
watch([currentId, fixed, () => props.entry.principalId, session.resuming, session.resumeRevision], ([id]) => {
  void loadDetail(id)
}, { flush: 'sync' })
watch([fixed, () => props.entry.principalId, session.resuming, session.resumeRevision], () => {
  if (pendingRequested && fixed.value === undefined && !session.resuming.value) void loadPending()
  else resetPending()
}, { flush: 'sync' })
onMounted(() => {
  void loadList()
  void loadDetail(currentId.value)
})
onBeforeUnmount(() => {
  disposed = true; listGeneration++; createGeneration++
  pendingRequest?.abort(); detailRequest?.abort()
})
async function accepted(data: PollReceipt) {
  await finishDraft?.(data)
  finishDraft = undefined
  if (disposed) return
  receipt.value = data; unknown.value = false; notice.value = ''; creating.value = false
  if (attempt.value) attempt.value = { ...attempt.value, operationId: data.operationId }
  const selectedId = currentId.value?.toLowerCase()
  const target = data.pollId ?? attempt.value?.pollId
  if (data.action === 'POLL_DRAFT_DELETED' && selectedId === data.pollId) await router.replace(location())
  else if (data.action === 'POLL_CREATED' && fixed.value !== null && selectedId !== data.pollId && data.pollId) {
    await router.replace(draftLocation(data.pollId))
  }
  else if (selectedId && selectedId === target) void loadDetail(selectedId)
  if (disposed) return
  refresh.value++; void loadList()
  if (pendingRequested) void loadPending()
}
async function write(command: PollWrite, completion?: PollDraftOutcome) {
  if (busy.value || unknown.value) { await completion?.(null); return }
  finishDraft = completion
  busy.value = true; notice.value = ''; receipt.value = null
  const snapshot: PollAttempt = { key: crypto.randomUUID(), action: command.action, pollId: command.pollId }
  attempt.value = snapshot
  try { await accepted(await submitPoll(command, snapshot)) }
  catch (e) {
    unknown.value = e instanceof ApiFailure && (e.kind === 'network' || e.kind === 'invalid-response' || (e.status !== null && e.status >= 500))
    notice.value = unknown.value ? '提交结果未知。请先用本次请求标识读取回执，不会自动重发。' : pollError(e)
    if (!unknown.value) {
      attempt.value = null
      await finishDraft?.(null)
      finishDraft = undefined
    }
    if (e instanceof ApiFailure && [403, 409, 412, 428].includes(e.status ?? 0) && currentId.value?.toLowerCase() === command.pollId) void loadDetail(currentId.value)
  }
  finally { busy.value = false }
}
async function checkReceipt() {
  if (!attempt.value || busy.value) return
  const snapshot = attempt.value
  busy.value = true; notice.value = ''
  try { await accepted(await readPollReceipt(snapshot)) }
  catch (e) { notice.value = e instanceof ApiFailure && e.status === 404 ? '尚未读到本次回执；这不证明操作未执行。可再次读取，或读取投票状态后结束跟踪。' : pollError(e) }
  finally { busy.value = false }
}
async function endTracking() {
  if (!window.confirm('结束跟踪不会撤销可能已执行的操作。确定结束跟踪并重新读取吗？')) return
  await finishDraft?.(null)
  finishDraft = undefined
  unknown.value = false; attempt.value = null; notice.value = ''; refresh.value++; void loadList(); void loadDetail(currentId.value)
  if (pendingRequested) void loadPending()
}
</script>

<template>
  <div class="poll-workspace">
    <BulletinIndex v-if="!serverOverview && entry.principalId" domain="polls" :principal-id="entry.principalId" :locally-edited="localMarks" :fixed="fixed" :selected="currentId" :manage-allowed="member && (!projectId || !!projectCompose)" :management-console="managementConsole" :refresh="refresh" />
    <WorkspaceCard v-if="fixed === undefined && !managementConsole" title="我的待决策" icon="bell">
      <p>这里仅列出服务确认当前有资格、仍开放且没有当前选票的决策。</p>
      <p v-if="pendingBusy" role="status">正在读取待决策…</p>
      <p v-if="pendingError" role="alert">{{ pendingError }}</p>
      <p v-if="pendingRead && !pending.length && !pendingCursor">目前没有待决策。</p>
      <ul v-if="pending.length"><li v-for="p in pending" :key="p.id"><NuxtLink :to="{ path: '/polls', query: { poll: p.id } }">{{ p.title }}</NuxtLink></li></ul>
      <button class="button secondary" :disabled="pendingBusy" @click="loadPending()">{{ pendingRead ? '刷新待决策' : '读取待决策' }}</button>
      <button v-if="pendingCursor" class="button secondary" :disabled="pendingBusy" @click="loadPending(true)">更多待决策</button>
    </WorkspaceCard>
    <WorkspaceCard v-if="serverOverview" title="进行中的投票" icon="cube">
      <p v-if="listBusy" role="status">正在读取投票…</p>
      <div v-else-if="listError">
        <p role="alert">{{ listError }}</p>
        <button class="button secondary" type="button" @click="loadList()">重新读取投票</button>
      </div>
      <p v-else-if="listRead && !list.length">暂无可展示的进行中投票。</p>
      <ul v-if="list.length" class="poll-list">
        <li v-for="p in list" :key="p.id">
          <NuxtLink class="text-link" :to="{ path: '/polls', query: { poll: p.id } }">{{ p.title }}</NuxtLink> · {{ bulletinStates[p.state] }}
          <span v-if="localMarks.has(p.id)" class="status-tag">未同步云端</span>
        </li>
      </ul>
      <slot name="more" />
    </WorkspaceCard>
    <WorkspaceCard v-if="!overview && fixed !== null && member && (!projectId || projectCompose)" title="新建投票草稿" icon="cube" subtitle="先选择并核验发布范围。保存草稿不会立即开放。">
      <form class="poll-filter" @submit.prevent="startCreation">
        <p v-if="fixed">创建范围：{{ bulletinScopeLabels[fixed.kind] }}</p>
        <template v-else>
          <label>创建范围 <select v-model="kind" required :disabled="createBusy || busy || unknown"><option value="">请选择</option><option v-if="platformAllowed" value="PLATFORM">平台</option><option value="SERVER">服务器</option><option value="PROJECT">项目</option></select></label>
          <BulletinScopePicker v-if="kind === 'SERVER' || kind === 'PROJECT'" v-model="scopeId" :kind="kind" required management :disabled="createBusy || busy || unknown" />
        </template>
        <div class="poll-actions"><button class="button secondary" :disabled="!createScope || createBusy || busy || unknown">{{ creating ? '收起草稿表单' : '核验发布范围' }}</button></div>
      </form>
      <p v-if="createBusy" role="status">正在核验权限…</p>
      <p v-if="createError" role="alert">{{ createError }}</p>
      <template v-if="creating && createScope">
        <label v-if="canInterveneOnCreate">创建方式 <select v-model="createMode" :disabled="busy || unknown"><option v-if="createMode === 'routine' || createRoutineAvailable" value="routine">常规项目管理</option><option value="intervention">平台项目干预</option></select></label>
        <div v-if="createMode === 'intervention'" class="poll-filter">
          <p>作为平台项目干预创建，操作将单独记录并通知项目负责人。</p>
          <label>干预背景 <select v-model="createContext" :disabled="busy || unknown"><option value="">请选择</option><option value="VIOLATION">违规</option><option value="SECURITY_EVENT">安全事件</option><option value="OWNER_UNAVAILABLE">负责人不可用</option><option value="DISPUTE">争议</option><option value="OWNER_REQUEST">负责人请求</option></select></label>
          <label>干预理由 <input v-model="createReason" maxlength="512" :disabled="busy || unknown"/></label>
        </div>
        <PollDraftForm :key="createMode ?? 'unchecked'" :kind="createScope.kind" :scope-id="createScope.id ?? ''" :disabled="busy || unknown || (createMode === 'intervention' && (!createContext || !createReason.trim()))" @save="createDraft" />
      </template>
    </WorkspaceCard>
    <WorkspaceCard v-if="busy || notice || receipt || attempt" title="本次操作回执" icon="ticket">
      <p v-if="busy" role="status">正在处理请求…</p>
      <p v-if="notice" role="alert">{{ notice }}</p>
      <p v-if="receipt" role="status">服务已确认 {{ receipt.action }}，版本 {{ receipt.version }}，回执 {{ receipt.operationId }}。</p>
      <NuxtLink v-if="receipt?.action === 'POLL_CREATED' && receipt.pollId && receipt.pollId !== selected?.id" class="text-link" :to="draftLocation(receipt.pollId)">打开草稿继续设置</NuxtLink>
      <div class="poll-actions"><button v-if="attempt" class="button secondary" :disabled="busy" @click="checkReceipt">读取本次回执</button><button v-if="unknown" class="button secondary" :disabled="busy" @click="endTracking">结束跟踪并刷新</button></div>
    </WorkspaceCard>
    <section v-if="currentId" ref="detailRef" class="poll-selection" tabindex="-1" aria-label="投票详情">
      <div class="poll-actions">
        <NuxtLink class="button secondary" :to="location()" replace>关闭详情</NuxtLink>
        <button v-if="detailError" class="button secondary" type="button" @click="loadDetail(currentId)">重读详情</button>
      </div>
      <p v-if="detailBusy" role="status">正在读取投票详情…</p>
      <p v-else-if="detailError" role="alert">{{ detailError }}</p>
      <PollDetail v-else-if="selected" :key="selected.id" :poll="selected" :entry="entry" :blocked="busy || unknown" :pending-eligible="pending.some(p => p.id === selected?.id)" @mutate="write" @refresh="loadDetail(currentId)" />
    </section>
  </div>
</template>

<style scoped>
.poll-workspace, .poll-filter, .poll-selection {
  display: grid;
  min-inline-size: 0;
  gap: 1rem;
}

.poll-selection:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 3px;
}

.poll-list {
  margin: 0;
  padding: 0;
  list-style: none;
  overflow-wrap: anywhere;
}

.poll-list li + li { border-top: 1px solid var(--color-border); }
.poll-list .text-link { margin-block-start: 0; }

.poll-actions {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}
label { display: block; }

input:not([type="checkbox"]), select {
  display: block;
  width: 100%;
  min-height: 2.75rem;
  font: inherit;
}
</style>
