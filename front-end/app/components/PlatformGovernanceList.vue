<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchGovernancePeople } from '~/utils/people'
import { fetchProjectAuthority } from '~/utils/projects'
import { fetchWorkAuthority } from '~/utils/works'
import { checkPlatformGovernance, fetchPlatformGovernance } from '~/utils/platform-governance'
import type { GovernanceKind, GovernanceReturn, GovernanceRow } from '~/utils/platform-governance'
import type { ResourcePickerAdapter, ResourceProjection } from '~/utils/resource-picker'

const props = defineProps<{ kind: GovernanceKind; login: string; project?: string }>()
const emit = defineEmits<{ invalidated: [] }>()
const router = useRouter()
const projects = computed(() => props.kind === 'projects')
const routeBase = computed(() => `/manage/${props.kind}`)
const filters = shallowRef<Record<string, string>>(props.project ? { project: props.project, ownerType: 'PROJECT' } : {})
const term = ref('')
const cursors = shallowRef<(string | null)[]>([null])
const index = ref(0)
const selection = shallowRef<GovernanceRow>()
const drawer = useTemplateRef<HTMLDialogElement>('drawer')
const title = useId()
const problem = ref('')
const verifying = ref(false)
const picker = ref<'user' | 'project'>()
const labels = shallowRef<Record<string, string>>({})
const resume = useState<GovernanceReturn | null>('platform-governance-return', () => null)
let composing = false
let timer: ReturnType<typeof setTimeout> | undefined
let generation = 0
let focus: HTMLElement | undefined
let restoreY: number | undefined
const saved = props.project ? null : resume.value
if (!props.project) resume.value = null
if (saved?.login === props.login && saved.target === router.options.history.state.forward && saved.target.startsWith(routeBase.value + '/')) {
  filters.value = saved.filters
  cursors.value = saved.cursors
  index.value = saved.index
  labels.value = saved.labels
  term.value = saved.filters.q ?? ''
  restoreY = saved.y
}
const { state, refresh } = useListQuery(signal => fetchPlatformGovernance(props.kind, filters.value, cursors.value[index.value] ?? null, signal), () => props.login)
const data = computed(() => state.value.status === 'idle' ? undefined : state.value.data)
const failure = computed(() => state.value.status === 'error' ? state.value.error : undefined)
watch(failure, error => {
  if (error instanceof ApiFailure && [401, 403].includes(error.status ?? 0)) emit('invalidated')
})
watch(state, async result => {
  if (result.status === 'ready' && restoreY !== undefined) {
    const top = restoreY
    restoreY = undefined
    await nextTick()
    window.scrollTo({ top })
  }
})
function apply(key = 'q', value = term.value.trim()) {
  clearTimeout(timer)
  const next = { ...filters.value }
  if (key !== 'q' && !composing) {
    if (term.value.trim()) next.q = term.value.trim()
    else delete next.q
  }
  if (value) next[key] = value
  const applied = value ? next : Object.fromEntries(Object.entries(next).filter(([name]) => name !== key))
  if (key === 'ownerType' && value === 'PERSONAL') delete applied.project
  if (JSON.stringify(applied) === JSON.stringify(filters.value)) return
  cursors.value = [null]
  index.value = 0
  filters.value = applied
}
function input() {
  clearTimeout(timer)
  if (composing) return
  if (!term.value.trim()) apply()
  else timer = setTimeout(() => apply(), 300)
}
function compositionStart() { composing = true; clearTimeout(timer) }
function compositionEnd() { composing = false; input() }
function enter(event: KeyboardEvent) { if (event.isComposing || composing) event.preventDefault() }
function submit() { if (!composing) apply() }
function move(step: -1 | 1) {
  if (state.value.status !== 'ready') return
  const target = index.value + step
  if (target < 0 || step === 1 && !state.value.data.nextCursor) return
  if (step === 1) cursors.value = [...cursors.value.slice(0, target), state.value.data.nextCursor]
  index.value = target
}
function readAgain() {
  if (failure.value instanceof ApiFailure && failure.value.status === 400 && index.value) {
    index.value = 0
    cursors.value = [null]
  } else refresh()
}
function clearFilters() {
  clearTimeout(timer)
  term.value = ''
  labels.value = {}
  cursors.value = [null]
  index.value = 0
  filters.value = props.project ? { project: props.project, ownerType: 'PROJECT' } : {}
}
async function open(row: GovernanceRow, event: MouseEvent) {
  const token = ++generation
  focus = event.currentTarget instanceof HTMLElement ? event.currentTarget : undefined
  selection.value = undefined
  problem.value = ''
  verifying.value = true
  drawer.value?.showModal()
  try {
    const [login, authority] = await Promise.all([checkPlatformGovernance(), projects.value ? fetchProjectAuthority(row.id) : fetchWorkAuthority(row.id)])
    if (generation !== token) return
    if (login.ref !== props.login || !authority.platformReview) { emit('invalidated'); return }
    if (authority.readable) selection.value = row
    else problem.value = '该条记录已不可审阅。'
  } catch (error) {
    if (generation !== token) return
    if (error instanceof ApiFailure && [401, 403].includes(error.status ?? 0)) emit('invalidated')
    else problem.value = '不能确认此记录，未显示旧摘要。'
  } finally {
    if (generation === token) verifying.value = false
  }
}
function close() {
  generation++
  selection.value = undefined
  focus?.focus()
}
function remember(row: GovernanceRow) {
  if (props.project) return
  resume.value = { target: `${routeBase.value}/${row.id}`, login: props.login, filters: filters.value,
    cursors: cursors.value, index: index.value, y: window.scrollY, labels: labels.value, selected: row }
}
const options = new Map<string, ResourceProjection>()
const pickerAdapter = computed<ResourcePickerAdapter>(() => ({
  kinds: [picker.value ?? 'user'],
  async search(kind, q, _scope, cursor, signal) {
    if (kind === 'project') {
      const page = await fetchPlatformGovernance('projects', { q }, cursor ?? null, signal)
      const items = page.items.map(row => ({ kind: 'project' as const, id: row.id, title: row.title }))
      for (const item of items) options.set(item.id, item)
      return { items, next: page.nextCursor ?? undefined }
    }
    const page = await fetchGovernancePeople(q, '', '', '', cursor ?? null)
    return { items: page.items.flatMap(person => person.displayName || person.handle ? [{ kind: 'user' as const, id: person.principalId, title: person.displayName || `@${person.handle}` }] : []), next: page.nextCursor ?? undefined }
  },
  async qualify(target) {
    if (target.kind === 'project') return (await fetchProjectAuthority(target.id)).platformReview ? options.get(target.id) : undefined
    const page = await fetchGovernancePeople('', '', '', target.id, null)
    const person = page.items.find(item => item.principalId === target.id)
    if (person && (person.displayName || person.handle)) return { kind: 'user', id: person.principalId, title: person.displayName || `@${person.handle}` }
  },
}))
const pickerKey = computed(() => picker.value === 'project' ? 'project' : projects.value ? 'owner' : 'author')
function picked(item: ResourceProjection) {
  labels.value = { ...labels.value, [pickerKey.value]: item.title }
  apply(pickerKey.value, item.id)
  closePicker()
}
function closePicker() { picker.value = undefined; options.clear() }
function endingDate(value?: string) {
  if (!value) return ''
  const date = new Date(value)
  date.setUTCDate(date.getUTCDate() - 1)
  return date.toISOString().slice(0, 10)
}
function dateValue(value: string, exclusive: boolean) {
  if (!value) return ''
  const date = new Date(`${value}T00:00:00Z`)
  if (exclusive) date.setUTCDate(date.getUTCDate() + 1)
  return date.toISOString()
}
onBeforeUnmount(() => { generation++; clearTimeout(timer) })
</script>

<template>
  <section class="section" :aria-busy="state.status === 'loading'">
    <form class="governance-controls" role="search" @submit.prevent="submit">
      <label>{{ projects ? '搜索项目名称' : '搜索作品标题' }}
        <input v-model="term" type="search" maxlength="120" @input="input" @compositionstart="compositionStart" @compositionend="compositionEnd" @keydown.enter="enter" />
      </label>
      <button type="submit" class="button secondary">搜索</button>
      <template v-if="projects">
        <label>状态<select :value="filters.phase ?? ''" @change="apply('phase', ($event.target as HTMLSelectElement).value)"><option value="">全部项目</option><option value="SUSPENDED">已暂停</option><option value="ARCHIVED">已归档</option><option value="DELETING">待删除</option></select></label>
        <label>类型<select :value="filters.projectType ?? ''" @change="apply('projectType', ($event.target as HTMLSelectElement).value)"><option value="">全部类型</option><option value="LONG_TERM">长期型</option><option value="ENGINEERING">工程型</option><option value="UNCLASSIFIED">未分类</option></select></label>
        <label>可见范围<select :value="filters.visibility ?? ''" @change="apply('visibility', ($event.target as HTMLSelectElement).value)"><option value="">不限</option><option value="MEMBER_VISIBLE">成员可见</option><option value="PROJECT_PRIVATE">项目私密</option></select></label>
      </template>
      <template v-else>
        <label v-if="!project">归属<select :value="filters.ownerType ?? ''" @change="apply('ownerType', ($event.target as HTMLSelectElement).value)"><option value="">不限</option><option value="PERSONAL">个人</option><option value="PROJECT">项目</option></select></label>
        <label>发布状态<select :value="filters.state ?? ''" @change="apply('state', ($event.target as HTMLSelectElement).value)"><option value="">已发布（默认）</option><option value="DRAFT">草稿</option><option value="ARCHIVED">已归档</option><option value="ALL">所有授权状态</option></select></label>
        <label>可见范围<select :value="filters.visibility ?? ''" @change="apply('visibility', ($event.target as HTMLSelectElement).value)"><option value="">当前社区可见（默认）</option><option value="PRIVATE">私密</option><option value="ALL">全部授权范围</option></select></label>
        <label>更新自（UTC）<input type="date" :value="filters.updatedFrom?.slice(0, 10)" @change="apply('updatedFrom', dateValue(($event.target as HTMLInputElement).value, false))" /></label>
        <label>更新至（含当日 UTC）<input type="date" :value="endingDate(filters.updatedBefore)" @change="apply('updatedBefore', dateValue(($event.target as HTMLInputElement).value, true))" /></label>
        <button v-if="!project && filters.ownerType !== 'PERSONAL'" type="button" class="button secondary" @click="picker = 'project'">{{ filters.project ? `项目：${labels.project}` : '选择项目' }}</button>
        <button v-if="!project && filters.project" type="button" class="button secondary" @click="apply('project', '')">清除项目筛选</button>
      </template>
      <button type="button" class="button secondary" @click="picker = 'user'">{{ projects ? '负责人' : '作者' }}{{ filters[projects ? 'owner' : 'author'] ? `：${labels[projects ? 'owner' : 'author']}` : '：选择' }}</button>
      <button v-if="filters[projects ? 'owner' : 'author']" type="button" class="button secondary" @click="apply(projects ? 'owner' : 'author', '')">清除人员筛选</button>
    </form>
    <LazyResourcePicker v-if="picker" :adapter="pickerAdapter" select-only @select="picked" @close="closePicker" />
    <ListState
      :loading="state.status === 'loading'" :mode="state.status === 'loading' ? state.mode : undefined"
      :empty="!data?.items.length" :error="failure ? '无法读取当前授权范围。可重试；过期续页将重新从第一页读取。' : ''"
      :empty-message="Object.keys(filters).length ? '没有符合条件的记录。' : '此范围没有可审阅的记录。'" @retry="readAgain" />
    <ul v-if="data?.items.length" class="governance-rows" :aria-label="projects ? '项目治理结果' : '作品治理结果'">
      <li v-for="row in data.items" :key="row.id">
        <button class="button secondary" type="button" @click="open(row, $event)">{{ row.title }}</button>
        <PlatformGovernanceSummary :row="row" compact />
      </li>
    </ul>
    <nav class="governance-controls" aria-label="治理结果续页">
      <button class="button secondary" type="button" :disabled="!Object.keys(filters).some(key => !project || !['project', 'ownerType'].includes(key)) && !term" @click="clearFilters">重置筛选</button>
      <button class="button secondary" type="button" :disabled="!index || state.status !== 'ready'" @click="move(-1)">上一批</button>
      <button class="button secondary" type="button" :disabled="!data?.nextCursor || state.status !== 'ready'" @click="move(1)">下一批</button>
      <button class="button secondary" type="button" :disabled="state.status === 'loading'" @click="readAgain">刷新</button>
    </nav>
    <dialog ref="drawer" class="governance-drawer" :aria-labelledby="title" @close="close">
      <h2 :id="title">{{ selection?.title ?? '核验所选记录' }}</h2>
      <form method="dialog"><button class="button secondary">关闭摘要</button></form>
      <p v-if="verifying" role="status">正在检查当前审阅权限…</p>
      <p v-else-if="problem" role="alert">{{ problem }}</p>
      <template v-else-if="selection">
        <PlatformGovernanceSummary :row="selection" />
        <NuxtLink class="button primary" :to="`${routeBase}/${selection.id}`" @click="remember(selection)">进入完整治理详情</NuxtLink>
      </template>
    </dialog>
  </section>
</template>

<style scoped>
.governance-controls {
  display: flex;
  flex-wrap: wrap;
  gap: .75rem;
  align-items: end;
  margin-block: .75rem;
}

.governance-controls label { display: grid; }
.governance-controls :is(input, select, button) { min-height: 44px; }

.governance-rows {
  display: grid;
  padding: 0;
  list-style: none;
}

.governance-rows li {
  display: grid;
  grid-template-columns: minmax(10rem, 1fr) 3fr;
  align-items: start;
  gap: .75rem;
  border-block-start: 1px solid var(--color-border);
  padding-block: .75rem;
}

.governance-drawer {
  inset: 0 0 0 auto;
  margin: 0;
  inline-size: min(100%, 37rem);
  max-inline-size: 100%;
  block-size: 100%;
  max-block-size: 100%;
  padding: 1.25rem;
  background: var(--color-surface);
  color: var(--color-foreground);
}

@media (width <= 600px) {
  .governance-rows li { grid-template-columns: 1fr; }
}
</style>
