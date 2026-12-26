<script setup lang="ts">
import { announcementFailure } from '~/utils/announcements'
import { bulletinPriorities, bulletinScopeLabels, bulletinSorts, bulletinStateOptions, bulletinStates, fetchBulletins } from '~/utils/bulletins'
import type { BulletinDomain, BulletinFilters, BulletinPriority, BulletinScope, BulletinSort, BulletinState } from '~/utils/bulletins'
import { lastPage, pageNumber } from '~/utils/numbered-page'
import type { ListPageSize } from '~/utils/numbered-page'
import { pollError, pollUuid } from '~/utils/polls'
import { protectedLocalTime } from '~/utils/protected-page'

const props = defineProps<{
  domain: BulletinDomain, fixed?: BulletinScope | null, manageAllowed: boolean, selected: string | null,
  principalId: string, locallyEdited: ReadonlySet<string>, managementConsole?: boolean, refresh?: number,
}>()
const route = useRoute()
const router = useRouter()
const name = computed(() => props.domain === 'announcements' ? '公告' : '投票')
const isGlobal = computed(() => props.fixed === undefined)
const mode = ref<'browse' | 'manage'>(props.managementConsole || isGlobal.value && props.manageAllowed && route.query.view === 'manage' ? 'manage' : 'browse')
const statusChoices = computed(() => bulletinStateOptions(props.domain).filter(state => mode.value === 'manage' ? state !== 'WITHDRAWN' : state !== 'DRAFT'))
const detailKey = computed(() => props.domain === 'announcements' ? 'id' : 'poll')
const scopeKinds = Object.keys(bulletinScopeLabels)
const initialState = route.query.state as BulletinState
const initialPriority = route.query.priority as BulletinPriority
const filter = reactive<BulletinFilters>({
  kind: isGlobal.value && scopeKinds.includes(route.query.scopeKind as string) ? route.query.scopeKind as BulletinFilters['kind'] : '',
  id: '', q: '',
  sort: isGlobal.value && Object.hasOwn(bulletinSorts, route.query.sort as string) ? route.query.sort as BulletinSort : 'NEWEST',
  archived: isGlobal.value && route.query.archived === 'true',
  state: isGlobal.value && statusChoices.value.includes(initialState) ? initialState : '',
  priority: isGlobal.value && props.domain === 'announcements' && Object.hasOwn(bulletinPriorities, initialPriority) ? initialPriority : '',
})
const applied = shallowRef<BulletinFilters>({ ...filter })
const page = ref(isGlobal.value ? pageNumber(route.query.page) ?? 1 : 1)
const { size, set: setSize } = useListPageSize()
const pageStatus = ref<HTMLElement | null>(null)
const inputError = ref('')
let focusPage = false

const { state, refresh } = useListQuery((signal) => {
  if (props.fixed === null) return
  const checked = props.fixed ? { ...applied.value, kind: props.fixed.kind, id: props.fixed.id ?? '' } : applied.value
  return fetchBulletins(props.domain, mode.value === 'manage', checked, page.value, size.value, signal)
}, () => props.principalId)
const result = computed(() => state.value.status === 'ready' ? state.value.data : undefined)
const error = computed(() => {
  if (props.fixed === null) return '此处缺少明确的作用域，无法读取。'
  if (state.value.status !== 'error') return ''
  return props.domain === 'announcements' ? announcementFailure(state.value.error) : pollError(state.value.error)
})
const emptyMessage = computed(() => mode.value === 'manage' ? `暂无符合条件、可由你管理的${name.value}。` : `暂无符合条件的${name.value}。`)

function publishLocation() {
  if (!isGlobal.value) return
  const { kind, sort, state, priority, archived } = applied.value
  // Search text and exact scope stay in this login's mounted list, not in history URLs.
  const query = { [detailKey.value]: route.query[detailKey.value], view: mode.value === 'manage' && !props.managementConsole ? 'manage' : undefined,
    page: page.value > 1 ? String(page.value) : undefined, scopeKind: kind || undefined, sort: sort !== 'NEWEST' ? sort : undefined,
    state: state || undefined, priority: priority || undefined, archived: archived ? 'true' : undefined }
  const next = { path: route.path, query }
  if (router.resolve(next).fullPath !== route.fullPath) void router.replace(next)
}

function detailLink(id: string) {
  if (props.fixed?.kind !== 'PROJECT' || props.domain === 'polls')
    return { path: route.path, query: { ...route.query, [detailKey.value]: id } }
  return { path: `/${props.domain}`, query: { [detailKey.value]: id, view: mode.value === 'manage' ? 'manage' : undefined } }
}

function submitFilters() {
  inputError.value = ''
  if (!props.fixed && filter.id && !pollUuid.test(filter.id)) {
    inputError.value = '请输入有效的服务器或项目标识，或留空查看该类型的全部内容。'
    return
  }
  applied.value = { ...filter }
  page.value = 1
  publishLocation()
}
function goToPage(target: number) {
  focusPage = true
  page.value = target
  publishLocation()
}
function changeSize(next: ListPageSize) {
  page.value = 1
  setSize(next)
  publishLocation()
}
function switchMode(value: 'browse' | 'manage', publish = true) {
  if (value === mode.value || props.managementConsole) return
  mode.value = value
  if (filter.state && !statusChoices.value.includes(filter.state)) filter.state = ''
  applied.value = { ...applied.value, state: statusChoices.value.includes(applied.value.state as BulletinState) ? applied.value.state : '' }
  page.value = 1
  if (publish) publishLocation()
}
watch(() => props.fixed, () => { page.value = 1 })
watch(() => props.refresh, refresh)
watch(() => props.manageAllowed, allowed => { if (!allowed) switchMode('browse') })
watch(() => route.query.view, view => {
  if (isGlobal.value) switchMode(view === 'manage' && props.manageAllowed ? 'manage' : 'browse', false)
})
watch(result, async (value) => {
  if (!value) return
  const last = lastPage(value.total, size.value)
  if (page.value > last) { page.value = last; publishLocation(); return }
  if (focusPage) {
    focusPage = false
    await nextTick()
    pageStatus.value?.focus({ preventScroll: true })
  }
})
</script>

<template>
  <WorkspaceCard :title="fixed ? `${bulletinScopeLabels[fixed.kind]}${name}` : `${name}中心`" :icon="domain === 'announcements' ? 'bell' : 'cube'">
    <div v-if="manageAllowed && !managementConsole" class="index-actions" role="group" :aria-label="`${name}视图`">
      <button type="button" class="button" :class="mode === 'browse' ? 'primary' : 'secondary'" :aria-pressed="mode === 'browse'" @click="switchMode('browse')">浏览{{ name }}</button>
      <button type="button" class="button" :class="mode === 'manage' ? 'primary' : 'secondary'" :aria-pressed="mode === 'manage'" @click="switchMode('manage')">我可管理</button>
    </div>
    <p class="caption">{{ mode === 'browse' ? '显示当前账号可读的内容。' : '仅显示你在当前作用域可直接管理的内容。' }}</p>
    <form v-if="fixed !== null" class="index-filter" role="search" :aria-label="`筛选${name}`" @submit.prevent="submitFilters">
      <label v-if="!fixed">作用域
        <select v-model="filter.kind" @change="filter.id = ''"><option value="">全部作用域</option><option v-for="(label, key) in bulletinScopeLabels" :key="key" :value="key">{{ label }}</option></select>
      </label>
      <BulletinScopePicker v-if="!fixed && (filter.kind === 'SERVER' || filter.kind === 'PROJECT')" v-model="filter.id" :kind="filter.kind" :management="mode === 'manage'" />
      <label>标题 <input v-model="filter.q" type="search" maxlength="200" autocomplete="off" placeholder="输入标题关键词" /></label>
      <label>状态
        <select v-model="filter.state"><option value="">全部状态</option><option v-for="value in statusChoices" :key="value" :value="value">{{ bulletinStates[value] }}</option></select>
      </label>
      <label v-if="domain === 'announcements'">优先级
        <select v-model="filter.priority"><option value="">全部优先级</option><option v-for="(label, key) in bulletinPriorities" :key="key" :value="key">{{ label }}</option></select>
      </label>
      <label>排序
        <select v-model="filter.sort"><option v-for="(label, key) in bulletinSorts" :key="key" :value="key">{{ label }}</option></select>
      </label>
      <label class="index-check"><input v-model="filter.archived" type="checkbox" /> 包含已归档{{ name }}</label>
      <button type="submit" class="button secondary">应用筛选</button>
    </form>
    <p v-if="inputError" role="alert">{{ inputError }}</p>
    <p v-if="fixed === null" class="state-message" role="alert">{{ error }}</p>
    <ListState
      v-else :loading="state.status === 'loading'" :mode="state.status === 'loading' ? state.mode : undefined" :error="error"
      :empty="result?.total === 0" :empty-message="emptyMessage" @retry="refresh"
    />
    <template v-if="result?.total">
      <ul v-if="result.items.length" class="index-list">
        <li v-for="item in result.items" :key="item.id" class="index-row">
          <NuxtLink class="text-link index-title" :to="detailLink(item.id)" :aria-current="item.id === selected ? 'true' : undefined">{{ item.title ?? '已撤回公告' }}</NuxtLink>
          <div class="index-tags">
            <span class="status-tag">{{ bulletinScopeLabels[item.scopeKind] }}<template v-if="item.scopeName"> · {{ item.scopeName }}</template></span>
            <span class="status-tag">{{ bulletinStates[item.state] }}</span>
            <span v-if="item.archived && item.state !== 'ARCHIVED'" class="status-tag">已归档</span>
            <span v-if="item.pinPosition !== null" class="status-tag">置顶 {{ item.pinPosition }}</span>
            <span v-if="item.priority && item.priority !== 'NORMAL'" class="status-tag">{{ item.priority === 'URGENT' ? '紧急' : '重要' }}</span>
            <span v-if="locallyEdited.has(item.id)" class="status-tag">未同步云端</span>
          </div>
          <time v-if="item.state !== 'WITHDRAWN'" class="caption" :datetime="item.updatedAt">更新于 {{ protectedLocalTime(item.updatedAt) }}</time>
          <p v-if="item.confirmation" class="index-progress">当前修订：应确认 {{ item.confirmation.eligible }} · 已确认 {{ item.confirmation.confirmed }} · 待确认 {{ item.confirmation.pending }}</p>
        </li>
      </ul>
      <div ref="pageStatus" tabindex="-1" role="group" :aria-label="`${name}结果分页`">
        <AppPagination :page="page" :size="size" :total="result.total" @page="goToPage" @size="changeSize" />
      </div>
    </template>
  </WorkspaceCard>
</template>

<style scoped>
.index-filter, .index-row {
  display: grid;
  gap: .5rem;
  min-inline-size: 0;
}

.index-filter {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 11rem), 1fr));
  align-items: start;
  margin-block: .75rem;
}

.index-filter label {
  display: grid;
  gap: .25rem;
}

.index-filter .index-check {
  display: flex;
  align-items: center;
  min-block-size: 44px;
}

.index-filter :is(select, input:not([type="checkbox"])) {
  min-block-size: 44px;
  inline-size: 100%;
}

.index-filter button { place-self: end start; }

.index-actions, .index-tags {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
  align-items: center;
}

.index-actions { margin-block: .5rem; }
.index-actions button, .index-filter button, .state-message button { min-block-size: 44px; }

.index-list {
  list-style: none;
  margin-block: .5rem;
  padding: 0;
}

.index-row {
  padding-block: .75rem;
  overflow-wrap: anywhere;
}

.index-row + .index-row { border-block-start: 1px solid var(--color-border); }

.index-title {
  display: flex;
  align-items: center;
  min-block-size: 44px;
  justify-self: start;
  font-weight: 600;
}

.index-progress {
  margin: 0;
  font-variant-numeric: tabular-nums;
}
</style>
