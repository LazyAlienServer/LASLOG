<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { personName } from '~/utils/known-principals'
import { pageTimeKey } from '~/utils/protected-page'
import { fetchServerQueue, queueStates, serverQueueId } from '~/utils/server-queues'
import type { LedgerEntry, QueuePage, QueueRecord, QueueView, ServerQueueFilters } from '~/utils/server-queues'
import { fetchManagedServers } from '~/utils/servers'
import type { ExecutionReference } from '~/utils/game-execution'

const props = withDefaults(defineProps<{ view: QueueView, title: string, fixedServer?: string }>(), { fixedServer: '' })
const route = useRoute()
const router = useRouter()
const session = useSession()
const fromQuery = (key: string) => typeof route.query[key] === 'string' ? route.query[key] : ''
const fields = reactive<ServerQueueFilters>({
  serverId: props.fixedServer || (props.view === 'summary' ? '' : fromQuery('serverId')),
  principalId: props.view !== 'summary' && !props.fixedServer ? fromQuery('principalId') : '',
  q: '', state: '', kind: '', from: '', to: '',
})
const dates = reactive({ from: '', to: '' })
const current = shallowRef<ServerQueueFilters | null>(null)
const page = shallowRef<QueuePage | null>(null)
const options = shallowRef<{ serverId: string, name: string }[]>([])
const selected = shallowRef<QueueRecord | LedgerEntry | null>(null)
const creating = ref(false)
const error = ref('')
const status = ref('')
const dialogRecord = useTemplateRef('dialogRecord')
const busy = ref(false)
const detailBusy = ref(false)
const reviewChecked = ref(false)
const continuous = ref(false)
const execution = shallowRef<ExecutionReference | null>(null)
const trail = ref<(string | null)[]>([null])
const reviewing = computed(() => props.view === 'applications' || props.view === 'appeals')
const containsActions = computed(() => props.view !== 'administrators' && props.view !== 'summary')
const allowDates = computed(() => reviewing.value || props.view === 'bans')
const reviewableDetail = computed(() => reviewing.value && reviewChecked.value && selected.value
  && 'state' in selected.value && selected.value.state === 'SUBMITTED' && (props.view !== 'appeals' || !selected.value.self))
const captions = queueStates as Record<QueueView, Record<string, string>>
let generation = 0
let live = true

function report(cause: unknown) {
  const failure = cause instanceof ApiFailure ? cause : null
  if (failure?.status === 403 || failure?.status === 404) return '当前账号不能读取该管理范围。请核对服务器任命。'
  if (failure?.status === 400 || failure?.status === 422) return '筛选或分页已失效；请核对输入并从第一页重读。'
  return '暂时无法确认当前记录。请重读，不会把错误显示成空列表。'
}

async function load(cursor: string | null, preserve = false) {
  if (!live || !current.value) return false
  const token = ++generation
  const filter = current.value
  busy.value = true
  error.value = ''
  if (!preserve) page.value = null
  try {
    const result = await fetchServerQueue(props.view, filter, cursor)
    if (!live || token !== generation) return false
    page.value = result
    return true
  } catch (cause) {
    if (!live || token !== generation) return false
    error.value = report(cause)
    page.value = null
    continuous.value = false
    selected.value = null
    return false
  } finally {
    if (live && token === generation) busy.value = false
  }
}

function search(updateRoute: boolean) {
  if (busy.value) return
  const choice = { ...fields, serverId: fields.serverId.trim().toLowerCase(), principalId: fields.principalId.trim().toLowerCase(), q: fields.q.trim(),
    from: dates.from && allowDates.value ? `${dates.from}T00:00:00Z` : '', to: dates.to && allowDates.value ? `${dates.to}T00:00:00Z` : '' }
  if ((choice.serverId && !serverQueueId(choice.serverId)) || (choice.principalId && !serverQueueId(choice.principalId))
    || (choice.from && choice.to && choice.from >= choice.to)) {
    error.value = '请核对服务器或主体引用，以及起止日期。'
    page.value = null
    return
  }
  current.value = choice
  status.value = ''
  selected.value = null
  continuous.value = false
  reviewChecked.value = false
  trail.value = [null]
  if (updateRoute && props.view !== 'summary' && props.view !== 'administrators' && !props.fixedServer) {
    const query = {
      serverId: choice.serverId || undefined,
      principalId: choice.principalId || undefined,
      tab: props.view === 'appeals' || props.view === 'bans' ? props.view : undefined,
    }
    void router.replace({ query })
  }
  void load(null)
}

async function nextPage() {
  const cursor = page.value?.nextCursor
  if (!cursor || busy.value) return
  if (await load(cursor)) trail.value.push(cursor)
}
async function previousPage() {
  if (trail.value.length < 2 || busy.value) return
  if (await load(trail.value.at(-2) ?? null)) trail.value.pop()
}

async function moveNext(changed: boolean) {
  const row = selected.value
  if (!row || !('id' in row)) return
  if (!continuous.value) {
    if (changed) {
      reviewChecked.value = false
      status.value = '已处理这一条记录。'
      void load(trail.value.at(-1) ?? null, true)
    }
    return
  }
  const cursor = trail.value.at(-1) ?? null
  if (!await load(cursor, true) || !continuous.value || selected.value !== row) return
  const time = pageTimeKey(row.at)
  const follows = (item: QueueItem): item is QueueRecord => {
    if (!('id' in item) || item.state !== 'SUBMITTED' || (props.view === 'appeals' && item.self)) return false
    const at = pageTimeKey(item.at)
    return at < time || (at === time && item.id < row.id)
  }
  let next = page.value?.items.find(follows)
  const nextCursor = page.value?.nextCursor
  if (!next && nextCursor) {
    if (!await load(nextCursor, true) || !continuous.value || selected.value !== row) return
    trail.value.push(nextCursor)
    next = page.value?.items.find(follows)
  }
  detailBusy.value = false
  reviewChecked.value = false
  selected.value = next ?? null
  if (!next) {
    continuous.value = false
    status.value = '当前页没有其他可处理记录；可继续翻页，或重新筛选。'
  }
}

function stop() {
  continuous.value = false
  reviewChecked.value = false
  status.value = '连续处理已停止；已重查列表，请检查当前记录后再开启。'
  void load(trail.value.at(-1) ?? null, true)
}

function close() {
  selected.value = null
  creating.value = false
  continuous.value = false
  detailBusy.value = false
  reviewChecked.value = false
}

function moderationSaved(result: string) {
  if (reviewing.value) {
    void moveNext(true)
    return
  }
  status.value = `封禁治理结果已确认：${result}。游戏执行状态另行确认。`
  close()
  void load(trail.value.at(-1) ?? null, true)
}

watch(() => [route.query.serverId, route.query.principalId], () => {
  if (props.fixedServer || props.view === 'summary') return
  const serverId = fromQuery('serverId')
  const principalId = fromQuery('principalId')
  if (serverId === current.value?.serverId && principalId === current.value?.principalId) return
  ++generation
  busy.value = false
  fields.serverId = serverId
  fields.principalId = principalId
  search(false)
})
watch(selected, (row, previous) => {
  if (row && previous) dialogRecord.value?.focus()
}, { flush: 'post' })
watch(() => session.state.value.status === 'authenticated' ? session.state.value.user.sub : null, () => {
  live = false
  generation++
  options.value = []
  page.value = null
  execution.value = null
  close()
}, { flush: 'sync' })
onMounted(() => {
  if (props.view !== 'summary' && !props.fixedServer)
    void fetchManagedServers().then(result => { if (live) options.value = result.items }, cause => { if (live && !page.value) error.value = report(cause) })
  search(false)
})
onBeforeUnmount(() => { live = false; generation++ })
</script>

<template>
  <WorkspaceCard :title="title" :icon="view === 'summary' ? 'server' : view === 'entitlements' ? 'key' : 'shield'">
    <form class="queue-filters" @submit.prevent="search(true)">
      <label v-if="view !== 'summary' && !fixedServer">服务器
        <select v-model="fields.serverId" :disabled="busy">
          <option value="">全部可管理服务器</option>
          <option v-if="fields.serverId && !options.some(option => option.serverId === fields.serverId)" :value="fields.serverId">{{ fields.serverId }}</option>
          <option v-for="option in options" :key="option.serverId" :value="option.serverId">{{ option.name }}</option>
        </select>
      </label>
      <label>{{ view === 'summary' ? '搜索服务器名称' : '搜索显示名或社区标识' }}<input v-model="fields.q" type="search" maxlength="64" :disabled="busy" /></label>
      <label v-if="view !== 'summary'">精确 LAS LOG 主体引用<input v-model.trim="fields.principalId" autocomplete="off" maxlength="36" :disabled="busy" /></label>
      <label v-if="view === 'summary' || view === 'bans' || reviewing">状态
        <select v-model="fields.state" :disabled="busy">
          <option value="">{{ reviewing ? '待审核' : view === 'bans' ? '生效中' : '全部生命周期' }}</option>
          <option v-if="view !== 'summary'" value="ALL">全部状态</option>
          <option v-if="view === 'bans'" value="HISTORY">历史封禁</option>
          <template v-for="(label, value) in captions[view]" :key="value">
            <option v-if="!(reviewing && value === 'SUBMITTED') && !(view === 'bans' && value === 'ACTIVE')" :value="value">{{ label }}</option>
          </template>
        </select>
      </label>
      <label v-if="view === 'summary'">申请入口<select v-model="fields.kind"><option value="">任意</option><option value="OPEN">开放</option><option value="PAUSED">暂停</option></select></label>
      <label v-if="view === 'applications'">申请类型<select v-model="fields.kind"><option value="">全部类型</option><option value="INITIAL">首次申请</option><option value="RENEWAL">续期申请</option></select></label>
      <label v-if="allowDates">UTC 起始日期（含）<input v-model="dates.from" type="date" :disabled="busy" /></label>
      <label v-if="allowDates">UTC 截止日期（不含）<input v-model="dates.to" type="date" :disabled="busy" /></label>
      <div class="actions">
        <button class="button primary" :disabled="busy">筛选记录</button>
        <button v-if="view === 'bans' && current?.serverId && page" type="button" class="button secondary" :disabled="busy" @click="creating = true">创建此服封禁</button>
      </div>
    </form>
    <p v-if="busy" role="status">正在核对当前作用域与记录…</p>
    <p v-if="error" class="notice warning" role="alert">{{ error }}</p>
    <p v-if="status && !selected" role="status">{{ status }}</p>
    <p v-if="page && !page.items.length && !busy" class="state-message" role="status">当前筛选没有可查看的记录。</p>
    <ul v-if="page?.items.length" class="server-queue-list">
      <li v-for="row in page.items" :key="'id' in row ? row.id : 'principalId' in row ? `${row.serverId}:${row.principalId}` : row.serverId">
        <template v-if="'pendingApplications' in row">
          <div><strong>{{ row.name }}</strong><p>{{ captions.summary[row.state] }} · {{ row.intake === 'OPEN' ? '开放申请' : '暂停申请' }}</p></div>
          <div class="queue-actions">
            <NuxtLink v-if="row.state === 'ACTIVE'" class="text-link" :to="{ path: '/manage/whitelist', query: { serverId: row.serverId } }">待审核 {{ row.pendingApplications }}</NuxtLink>
            <span v-else>待审核 {{ row.pendingApplications }}</span>
            <NuxtLink class="text-link" :to="{ path: '/manage/server-moderation', query: { serverId: row.serverId, tab: 'appeals' } }">待申诉 {{ row.pendingAppeals }}</NuxtLink>
            <span>当前管理员 {{ row.administrators }}</span>
            <NuxtLink class="button secondary" :to="{ path: '/manage/servers', query: { serverId: row.serverId } }">配置详情</NuxtLink>
          </div>
        </template>
        <template v-else>
          <div><strong>{{ personName(row.person) }}</strong><p>{{ row.serverName }} · {{ row.person.handle ? '@' + row.person.handle : row.principalId }}</p></div>
          <div v-if="'sourceCount' in row" class="queue-actions">
            <span>{{ row.sourceCount }} 个有效来源 · <ProtectedLocalTime v-if="row.effectiveUntil" :instant="row.effectiveUntil" /><template v-else>无限期</template></span>
            <button class="button secondary" type="button" :disabled="busy" @click="selected = row">查看独立来源</button>
          </div>
          <div v-else class="queue-actions">
            <span v-if="row.kind">{{ row.kind === 'INITIAL' ? '首次申请' : '续期申请' }}</span>
            <span>{{ captions[view][row.state] }} · <ProtectedLocalTime :instant="row.at" /></span>
            <span v-if="view === 'bans' || view === 'administrators'">
              <template v-if="row.expiresAt">到期：<ProtectedLocalTime :instant="row.expiresAt" /></template>
              <template v-else>无限期</template>
            </span>
            <NuxtLink v-if="!containsActions" class="button secondary" :to="{ path: '/manage/servers', query: { serverId: row.serverId, assignment: row.id } }">管理精确任命</NuxtLink>
            <button v-else class="button secondary" type="button" :disabled="busy" @click="selected = row">查看详情</button>
          </div>
        </template>
      </li>
    </ul>
    <div v-if="page && (trail.length > 1 || page.nextCursor)" class="queue-actions">
      <button class="button secondary" type="button" :disabled="busy || trail.length < 2" @click="previousPage">上一页</button>
      <span>第 {{ trail.length }} 页</span>
      <button class="button secondary" type="button" :disabled="busy || !page.nextCursor" @click="nextPage">下一页</button>
    </div>
  </WorkspaceCard>
  <CommunityDialog v-if="selected || (creating && current?.serverId)" :title="selected ? `${selected.serverName} · ${personName(selected.person)}` : '创建服务器封禁'" :locked="detailBusy" @close="close">
    <p v-if="selected" ref="dialogRecord" tabindex="-1" autofocus class="caption">当前记录：{{ selected.serverName }} · {{ personName(selected.person) }}</p>
    <p v-if="status" role="status">{{ status }}</p>
    <div v-if="reviewing && selected && 'state' in selected && selected.state === 'SUBMITTED' && (view !== 'appeals' || !selected.self)" class="queue-actions">
      <label class="checkbox-label"><input v-model="continuous" type="checkbox" :disabled="busy || detailBusy || !reviewableDetail" />逐条处理后自动打开下一条</label>
      <button v-if="continuous" class="button secondary" type="button" :disabled="busy || detailBusy || !reviewableDetail" @click="moveNext(false)">跳过当前记录</button>
    </div>
    <template v-if="selected && 'id' in selected">
      <WhitelistReviewPanel v-if="view === 'applications'" :key="selected.id" :server-ref="selected.serverId" :focus="{ id: selected.id, principal: selected.principalId, self: selected.self, pending: selected.state === 'SUBMITTED' }" @busy="detailBusy = $event" @inspected="reviewChecked = true" @stopped="stop" @settled="$event ? moveNext(true) : stop()" />
      <BanManagementPanel v-else :key="selected.id" :server-ref="selected.serverId" :focus="{ action: view === 'appeals' ? 'REVIEW' : 'LIFT', id: selected.id, principal: selected.principalId, pending: selected.state === 'SUBMITTED', self: selected.self }" @busy="detailBusy = $event" @inspected="reviewChecked = true" @stopped="stop" @changed="moderationSaved" />
    </template>
    <EntitlementGovernancePanel v-else-if="selected" :key="`${selected.serverId}:${selected.principalId}`" :server-ref="selected.serverId" :focus-principal="selected.principalId" @changed="load(trail.at(-1) ?? null, true)" />
    <BanManagementPanel v-else-if="current?.serverId" :server-ref="current.serverId" :focus="{ action: 'CREATE' }" @busy="detailBusy = $event" @execution="execution = $event" @changed="moderationSaved" />
  </CommunityDialog>
  <GameExecutionState v-if="execution" :key="execution.reference" :checked="execution" />
</template>

<style scoped>
.queue-filters,
.server-queue-list {
  display: grid;
  gap: 12px;
  margin-block: 12px;
}

.queue-filters {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 13rem), 1fr));
  align-items: end;
}

.queue-filters label {
  display: grid;
  gap: 4px;
  font-size: .9em;
}

.queue-filters :is(input, select) {
  min-width: 0;
  min-height: 44px;
  padding-inline: 9px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  color: var(--color-foreground);
  background: white;
}

.server-queue-list {
  padding: 0;
  list-style: none;
}

.server-queue-list li {
  display: grid;
  gap: 8px;
  min-width: 0;
  padding: 14px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  overflow-wrap: anywhere;
}

.server-queue-list p {
  margin: 2px 0;
  color: var(--color-muted);
}

.queue-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 14px;
}
</style>
