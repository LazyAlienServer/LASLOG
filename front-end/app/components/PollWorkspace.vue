<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { explainAuthorization, fetchAuthorizationCatalog } from '~/utils/authorization'
import { fetchProjectAuthority, fetchProjects } from '~/utils/projects'
import { fetchAvailableServers } from '~/utils/server-rules'
import { inspectPoll, listPolls, pendingPolls, pollError, pollUuid, readPollReceipt, submitPoll } from '~/utils/polls'
import type { EntryState } from '~/utils/entry'
import type { CheckedPoll, Poll, PollAttempt, PollDraftOutcome, PollReceipt, PollScope, PollWrite } from '~/utils/polls'
const props = defineProps<{ entry: EntryState, serverId?: string, overview?: boolean }>()
const localMarks = useContentDraftMarks(() => props.entry.principalId, 'poll')
let finishDraft: PollDraftOutcome | undefined
const route = useRoute(), router = useRouter()
const kind = ref<PollScope>(props.serverId ? 'SERVER' : 'PLATFORM'), scopeId = ref(props.serverId ?? ''), archived = ref(false)
const scopes = ref<{ id: string, name: string }[]>([]), scopeCursor = ref<string | null>(null), scopeBusy = ref(false), scopeError = ref('')
const list = ref<Poll[]>([]), cursor = ref<string | null>(null), listBusy = ref(false), listError = ref(''), listRead = ref(false)
const pending = ref<Poll[]>([]), pendingCursor = ref<string | null>(null), pendingBusy = ref(false), pendingError = ref(''), pendingRead = ref(false)
const selected = shallowRef<CheckedPoll | null>(null), detailBusy = ref(false), detailError = ref('')
const creating = ref(false), busy = ref(false), receipt = shallowRef<PollReceipt | null>(null), unknown = ref(false), notice = ref(''), attempt = shallowRef<PollAttempt | null>(null)
const createMode = ref<'routine' | 'intervention' | null>(null), createBusy = ref(false), createError = ref('')
const canInterveneOnCreate = ref(false)
const createRoutineAvailable = ref(false)
const createContext = ref(''), createReason = ref('')
const scopeValid = computed(() => kind.value === 'PLATFORM' || pollUuid.test(scopeId.value.trim()))
const canCreate = computed(() => props.entry.relationship === 'MEMBER' && scopeValid.value && (kind.value !== 'PLATFORM' || props.entry.administrator))
let listGeneration = 0, detailGeneration = 0, scopeGeneration = 0
let createGeneration = 0
watch(kind, () => { scopeId.value = ''; scopes.value = []; scopeCursor.value = null; scopeError.value = ''; scopeBusy.value = false; scopeGeneration++; if (kind.value !== 'PLATFORM') void loadScopes(false) })
watch([kind, scopeId, archived], () => {
  listGeneration++; list.value = []; cursor.value = null; listBusy.value = false; listRead.value = false; listError.value = ''
  createGeneration++; creating.value = false; createMode.value = null; createError.value = ''; createBusy.value = false
})
async function startCreation() {
  if (creating.value) { creating.value = false; return }
  if (!canCreate.value || !props.entry.principalId || createBusy.value) return
  const generation = ++createGeneration, scope = kind.value, id = scopeId.value.trim().toLowerCase()
  createBusy.value = true; createError.value = ''; createMode.value = null; createContext.value = ''; createReason.value = ''
  canInterveneOnCreate.value = false
  createRoutineAvailable.value = false
  try {
    if (scope === 'PLATFORM') createMode.value = 'routine'
    else if (scope === 'PROJECT') {
      const authority = await fetchProjectAuthority(id)
      if (generation !== createGeneration) return
      canInterveneOnCreate.value = authority.mutable && authority.platformReview
      createRoutineAvailable.value = authority.mutable && (authority.relationship === 'OWNER' || authority.relationship === 'ADMINISTRATOR')
      if (createRoutineAvailable.value) createMode.value = 'routine'
      else if (canInterveneOnCreate.value) createMode.value = 'intervention'
      else { createError.value = '此项目没有可用的当前管理关系或干预候选。'; return }
    }
    else {
      const explanation = await explainAuthorization(await fetchAuthorizationCatalog(), 'server.poll.manage', scope, id, null, props.entry.principalId)
      if (generation !== createGeneration) return
      if (explanation.decision === 'CANDIDATE') createMode.value = 'routine'
      else { createError.value = explanation.decision === 'DENIED' ? '此服务器没有当前投票管理权限。' : '暂不能确认此服务器的管理权限。'; return }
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
async function loadScopes(more: boolean) {
  if (scopeBusy.value || kind.value === 'PLATFORM') return
  const generation = ++scopeGeneration
  scopeBusy.value = true; scopeError.value = ''
  try {
    if (kind.value === 'PROJECT') {
      const page = await fetchProjects('READABLE', more ? scopeCursor.value : null)
      if (generation !== scopeGeneration) return
      scopes.value = [...(more ? scopes.value : []), ...page.items.map(p => ({ id: p.projectId, name: p.name }))]; scopeCursor.value = page.nextCursor
    }
    else {
      const result = await fetchAvailableServers()
      if (generation === scopeGeneration) scopes.value = result.items.map(s => ({ id: s.serverId, name: s.name }))
    }
  }
  catch (e) { if (generation === scopeGeneration) scopeError.value = pollError(e) }
  finally { if (generation === scopeGeneration) scopeBusy.value = false }
}
async function loadList(more = false) {
  if (listBusy.value || !scopeValid.value) return
  const generation = ++listGeneration
  listBusy.value = true; listError.value = ''
  if (!more) { list.value = []; cursor.value = null; listRead.value = false }
  try {
    const page = await listPolls(kind.value, scopeId.value.trim().toLowerCase(), archived.value, more ? cursor.value : null, props.overview)
    if (generation !== listGeneration) return
    list.value = [...list.value, ...page.items]; cursor.value = page.cursor; listRead.value = true
  }
  catch (e) { if (generation === listGeneration) listError.value = pollError(e) }
  finally { if (generation === listGeneration) listBusy.value = false }
}
async function loadPending(more = false) {
  if (pendingBusy.value) return
  pendingBusy.value = true; pendingError.value = ''
  if (!more) { pending.value = []; pendingCursor.value = null; pendingRead.value = false }
  try {
    const page = await pendingPolls(more ? pendingCursor.value : null)
    pending.value = [...pending.value, ...page.items]; pendingCursor.value = page.cursor; pendingRead.value = true
  }
  catch (e) { pendingError.value = pollError(e) }
  finally { pendingBusy.value = false }
}
async function loadDetail(id: string | null) {
  const generation = ++detailGeneration
  selected.value = null; detailError.value = ''; detailBusy.value = false
  if (!id) return
  if (!pollUuid.test(id)) { detailError.value = '投票标识格式无效。'; return }
  detailBusy.value = true
  try { const data = await inspectPoll(id.toLowerCase()); if (generation === detailGeneration) selected.value = data }
  catch (e) { if (generation === detailGeneration) detailError.value = pollError(e) }
  finally { if (generation === detailGeneration) detailBusy.value = false }
}
const currentId = computed(() => !props.serverId && typeof route.query.poll === 'string' ? route.query.poll : null)
watch(currentId, id => { void loadDetail(id) })
onMounted(() => {
  void loadList()
  if (!props.serverId) { void loadPending(); void loadDetail(currentId.value) }
})
onBeforeUnmount(() => { listGeneration++; detailGeneration++; createGeneration++; scopeGeneration++ })
async function accepted(data: PollReceipt) {
  await finishDraft?.(data)
  finishDraft = undefined
  receipt.value = data; unknown.value = false; notice.value = ''; creating.value = false
  if (attempt.value) attempt.value = { ...attempt.value, operationId: data.operationId }
  const selectedId = currentId.value?.toLowerCase()
  if (data.action === 'POLL_DRAFT_DELETED' && selectedId === data.pollId) await router.replace({ query: {} })
  else if (data.action === 'POLL_CREATED' && selectedId !== data.pollId && data.pollId) await router.replace({ query: { poll: data.pollId } })
  else if (selectedId && selectedId === data.pollId) void loadDetail(selectedId)
  void loadList(); void loadPending()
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
    if (!completion && e instanceof ApiFailure && [403, 409, 412, 428].includes(e.status ?? 0) && currentId.value?.toLowerCase() === command.pollId) void loadDetail(currentId.value)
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
  unknown.value = false; attempt.value = null; notice.value = ''; void loadList(); void loadPending(); void loadDetail(currentId.value)
}
</script>

<template>
  <div class="poll-workspace">
    <WorkspaceCard v-if="!serverId" title="我的待决策" icon="bell">
      <p>这里仅列出服务确认当前有资格、仍开放且没有当前选票的决策。</p>
      <p v-if="pendingBusy" role="status">正在读取待决策…</p>
      <p v-if="pendingError" role="alert">{{ pendingError }}</p>
      <p v-if="pendingRead && !pending.length && !pendingCursor">目前没有待决策。</p>
      <ul v-if="pending.length"><li v-for="p in pending" :key="p.id"><NuxtLink :to="{ path: '/polls', query: { poll: p.id } }">{{ p.title }}</NuxtLink></li></ul>
      <button class="button secondary" :disabled="pendingBusy" @click="loadPending()">刷新待决策</button>
      <button v-if="pendingCursor" class="button secondary" :disabled="pendingBusy" @click="loadPending(true)">更多待决策</button>
    </WorkspaceCard>
    <WorkspaceCard :title="overview ? '进行中的投票' : serverId ? '服务器投票' : '按作用域查找投票'" icon="cube">
      <form v-if="!overview" class="poll-filter" @submit.prevent="loadList()">
        <template v-if="!serverId">
        <label>作用域 <select v-model="kind"><option value="PLATFORM">平台</option><option value="SERVER">服务器</option><option value="PROJECT">项目</option></select></label>
        <template v-if="kind !== 'PLATFORM'">
          <label v-if="scopes.length">快速选择 <select v-model="scopeId"><option value="">请选择</option><option v-if="scopeId && !scopes.some(s => s.id === scopeId)" :value="scopeId">{{ scopeId }}</option><option v-for="s in scopes" :key="s.id" :value="s.id">{{ s.name }}</option></select></label>
          <label>具体作用域 UUID <input v-model="scopeId" required autocomplete="off"/></label>
          <p v-if="scopeBusy" role="status">正在读取可选作用域…</p>
          <p v-if="scopeError" role="alert">{{ scopeError }} 也可直接填写已知 UUID。</p>
          <button v-if="scopeCursor || scopeError" type="button" class="button secondary" :disabled="scopeBusy" @click="loadScopes(!!scopeCursor)">{{ scopeCursor ? '更多项目' : '重读作用域' }}</button>
        </template>
        </template>
        <label><input v-model="archived" type="checkbox"/> 仅查看已归档</label>
        <div class="poll-actions"><button class="button primary" :disabled="listBusy || !scopeValid">读取投票</button><button v-if="!serverId && canCreate" class="button secondary" type="button" :disabled="createBusy || busy || unknown" @click="startCreation">{{ creating ? '收起新建表单' : '检查权限并新建草稿' }}</button></div>
      </form>
      <p v-if="listBusy" role="status">正在读取投票…</p>
      <p v-if="createBusy" role="status">正在检查所选作用域的管理权限…</p>
      <p v-if="createError" role="alert">{{ createError }}</p>
      <div v-if="listError">
        <p role="alert">{{ listError }}</p>
        <button v-if="overview" class="button secondary" type="button" @click="loadList()">重新读取投票</button>
      </div>
      <p v-if="listRead && !list.length && !cursor">{{ overview ? '暂无可展示的进行中投票。' : '此作用域没有当前账号可读的投票。' }}</p>
      <ul v-if="list.length" class="poll-list"><li v-for="p in list" :key="p.id"><NuxtLink class="text-link" :to="{ path: '/polls', query: { poll: p.id } }">{{ p.title }}</NuxtLink><span v-if="!overview"> · {{ p.state }}</span> <span v-if="localMarks.has(p.id)" class="status-tag">未同步云端</span></li></ul>
      <button v-if="cursor" class="button secondary" :disabled="listBusy" @click="loadList(true)">更多投票</button>
      <slot name="more" />
    </WorkspaceCard>
    <WorkspaceCard v-if="creating" title="新建投票草稿" icon="cube">
      <p>检查结果仅表示当前作用域存在管理候选。创建时由服务复核，包括项目管理员是否有投票管理委派。</p>
      <label v-if="canInterveneOnCreate">创建方式 <select v-model="createMode" :disabled="busy || unknown"><option v-if="createMode === 'routine' || createRoutineAvailable" value="routine">常规项目管理</option><option value="intervention">平台项目干预</option></select></label>
      <div v-if="createMode === 'intervention'" class="poll-filter">
        <p>作为平台项目干预创建，操作将单独记录并通知项目负责人。</p>
        <label>干预背景 <select v-model="createContext" :disabled="busy || unknown"><option value="">请选择</option><option value="VIOLATION">违规</option><option value="SECURITY_EVENT">安全事件</option><option value="OWNER_UNAVAILABLE">负责人不可用</option><option value="DISPUTE">争议</option><option value="OWNER_REQUEST">负责人请求</option></select></label>
        <label>干预理由 <input v-model="createReason" maxlength="512" :disabled="busy || unknown"/></label>
      </div>
      <PollDraftForm :key="createMode ?? 'unchecked'" :kind="kind" :scope-id="scopeId.trim().toLowerCase()" :disabled="busy || unknown || (createMode === 'intervention' && (!createContext || !createReason.trim()))" @save="createDraft" />
    </WorkspaceCard>
    <WorkspaceCard v-if="busy || notice || receipt || attempt" title="本次操作回执" icon="ticket">
      <p v-if="busy" role="status">正在处理请求…</p>
      <p v-if="notice" role="alert">{{ notice }}</p>
      <p v-if="receipt" role="status">服务已确认 {{ receipt.action }}，版本 {{ receipt.version }}，回执 {{ receipt.operationId }}。</p>
      <div class="poll-actions"><button v-if="attempt" class="button secondary" :disabled="busy" @click="checkReceipt">读取本次回执</button><button v-if="unknown" class="button secondary" :disabled="busy" @click="endTracking">结束跟踪并刷新</button></div>
    </WorkspaceCard>
    <p v-if="detailBusy" role="status">正在读取投票详情…</p>
    <div v-else-if="detailError"><p role="alert">{{ detailError }}</p><button class="button secondary" @click="loadDetail(currentId)">重读详情</button></div>
    <PollDetail v-else-if="selected" :key="selected.id" :poll="selected" :entry="entry" :blocked="busy || unknown" :pending-eligible="pending.some(p => p.id === selected?.id)" @mutate="write" @refresh="loadDetail(currentId)" />
  </div>
</template>

<style scoped>
.poll-workspace, .poll-filter {
  display: grid;
  gap: 1rem;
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
