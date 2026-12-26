<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchCurrentBrowserSessionRef } from '~/utils/browser-sessions'
import { fetchProjects } from '~/utils/projects'
import { describeWorkError } from '~/utils/works'
import type { WorkRelationship, WorkState } from '~/utils/works'
import { fetchWorkCatalogue } from '~/utils/work-catalogue'
import type { CataloguePage, Tag, WorkFilters, WorkSort } from '~/utils/work-catalogue'

const props = defineProps<{ member: boolean; principal: string | null; linked?: string | null; invalidLink?: boolean; project?: string; projectCreate?: boolean; person?: string }>()
const session = useSession()
const router = useRouter()
const returning = useWorkCatalogueReturn()
const localMarks = useContentDraftMarks(() => props.principal, 'work')
const labels = { PUBLISHED: '已发布', DRAFT: '草稿', ARCHIVED: '已归档' }
const initial = router.currentRoute.value.query
const filters = shallowRef<WorkFilters>({
  q: '', project: props.project, person: props.person, tags: [], anyTag: false, author: '',
  relationship: !props.person && !props.project && initial.relationship === 'MINE' ? 'MINE' : 'READABLE',
  state: !props.person && (initial.state === 'DRAFT' || initial.state === 'ARCHIVED') ? initial.state : 'PUBLISHED',
  sort: initial.sort === 'PUBLISHED_DESC' || initial.sort === 'PUBLISHED_ASC' || initial.sort === 'UPDATED_DESC' ? initial.sort : '',
})
const search = ref('')
const author = ref('')
const pending = ref(true)
const showingCreate = ref(false)
const createOpened = ref(false)
const canCreate = computed(() => !props.person && (props.project ? props.projectCreate === true : props.member))
function toggleCreate() {
  createOpened.value = true
  showingCreate.value = !showingCreate.value
}
const showCredit = ref(false)
const participating = computed(() => !props.project && !props.person && filters.value.relationship === 'PARTICIPATING')
const choices = shallowRef<{ projectId: string; name: string }[]>([])
const projectCursor = ref<string | null>(null)
const projectLoad = ref(false)
let projectsChecked = false
let timer: ReturnType<typeof setTimeout> | undefined
let composition = false
let saved: { work: string; top: number } | undefined
const layout = useState<'grid' | 'list' | null>('work-catalogue-layout', () => {
  try {
    const value = localStorage.getItem('laslog.work-layout')
    return value === 'grid' || value === 'list' ? value : null
  } catch { return null }
})
const grid = computed(() => (layout.value ?? (filters.value.state === 'PUBLISHED' ? 'grid' : 'list')) === 'grid')
const owner = () => session.state.value.status === 'authenticated' && !session.resuming.value ? session.state.value.user.sub : null
const { state, refresh, append } = useListQuery((signal) => {
  if (pending.value || props.linked || props.invalidLink) return
  const scope = filters.value
  const id = saved?.work
  return fetchWorkCatalogue(scope, null, signal, id).catch((error: unknown) => {
    if (id && !signal.aborted && error instanceof ApiFailure && error.status === 404) {
      saved = undefined
      return fetchWorkCatalogue(scope, null, signal)
    }
    throw error
  })
}, owner)
const data = computed(() => state.value.status === 'idle' ? undefined : state.value.data)
const likeSession = ref<string | null>(null)
const likeLogin = computed(() => data.value?.items.some(item => item.likes?.canSeePeople) ? owner() : null)
watch(likeLogin, async (subject, _, onCleanup) => {
  likeSession.value = null
  if (!subject) return
  let current = true
  onCleanup(() => { current = false })
  const reference = await fetchCurrentBrowserSessionRef().catch(() => null)
  if (current && owner() === subject) likeSession.value = reference
}, { flush: 'sync' })
const loading = computed(() => pending.value || state.value.status === 'loading')
const problem = computed(() => state.value.status === 'error' ? describeWorkError(state.value.error) : '')
const canContinue = computed(() => state.value.status !== 'error' && !!data.value?.nextCursor)
const root = useTemplateRef<HTMLElement>('root')
const tagModel = computed({ get: () => filters.value.tags, set: (tags: Tag[]) => apply({ tags }) })
const authorOptions = useId()
const normalizedQuery = () => search.value.trim().replace(/\s+/gu, ' ')

function location() {
  const route = router.currentRoute.value
  if (route.path !== '/works' || props.linked || props.invalidLink) return
  const { state, sort, relationship } = filters.value
  const next = { path: '/works', query: { ...(state === 'PUBLISHED' ? {} : { state }), ...(sort ? { sort } : {}), ...(relationship === 'MINE' ? { relationship } : {}) } }
  if (route.fullPath !== router.resolve(next).fullPath) void router.replace(next)
}
function apply(change: Partial<WorkFilters>) {
  clearTimeout(timer)
  const next = { ...filters.value, ...(composition ? {} : { q: normalizedQuery() }), ...change }
  if (next.state !== 'PUBLISHED' && next.relationship === 'PARTICIPATING') next.relationship = 'READABLE'
  if (JSON.stringify(filters.value) === JSON.stringify(next)) return
  filters.value = next
  if (next.relationship !== 'PARTICIPATING') showCredit.value = false
  saved = undefined
  location()
  if (root.value && root.value.getBoundingClientRect().top < 0) root.value.scrollIntoView({ block: 'start' })
}
function toggleParticipation() {
  if (participating.value) apply({ relationship: 'READABLE' })
  else apply({ relationship: 'PARTICIPATING', state: 'PUBLISHED', sort: '' })
}
function input() {
  clearTimeout(timer)
  if (composition) return
  if (!normalizedQuery()) apply({ q: '' })
  else timer = setTimeout(() => apply({}), 300)
}
function compositionStart() { composition = true; clearTimeout(timer) }
function compositionEnd() { composition = false; input() }
function submit() { if (!composition) apply({}) }
function enter(event: KeyboardEvent) { if (event.isComposing || composition) event.preventDefault() }
function reset() {
  search.value = ''; author.value = ''
  apply({ q: '', author: '', tags: [], anyTag: false, project: props.project, sort: '' })
}
function applyAuthor() {
  const key = author.value.trim().replace(/^@/, '').toLowerCase()
  if (!key || /^[a-z0-9]+(?:[-_][a-z0-9]+)*$/.test(key) && key.length >= 3 && key.length <= 32) apply({ author: key })
}
function addTag(tag: Tag) {
  if (filters.value.tags.length < 5 && !filters.value.tags.some(item => item.key === tag.key)) tagModel.value = [...filters.value.tags, tag]
}
function setLayout(value: 'grid' | 'list') {
  layout.value = value
  try { localStorage.setItem('laslog.work-layout', value) } catch { /* Keep the choice for this visit. */ }
}
async function loadProjects(more = false) {
  if (props.project || props.person || projectLoad.value || (!more && projectsChecked)) return
  const login = owner()
  if (!login) return
  projectLoad.value = true
  try {
    const response = await fetchProjects('READABLE', more ? projectCursor.value : null)
    if (owner() !== login) return
    const existing = more ? choices.value : []
    choices.value = [...existing, ...response.items.filter(item => !existing.some(row => row.projectId === item.projectId))]
    projectCursor.value = response.nextCursor
    projectsChecked = true
  } catch { choices.value = []; projectCursor.value = null }
  finally { projectLoad.value = false }
}
function more() {
  append(async (current, signal): Promise<CataloguePage> => {
    if (!current.nextCursor) return current
    const result = await fetchWorkCatalogue(filters.value, current.nextCursor, signal)
    const known = new Set(current.items.map(item => item.workId))
    return { items: [...current.items, ...result.items.filter(item => !known.has(item.workId))], nextCursor: result.nextCursor }
  })
}
function retry() {
  if (state.value.status === 'error' && state.value.mode === 'append' && state.value.data?.nextCursor
    && !(state.value.error instanceof ApiFailure && state.value.error.status === 400)) more()
  else if (state.value.status === 'error' && state.value.mode === 'append' && state.value.data?.items.length) {
    saved = { work: state.value.data.items.at(-1)!.workId, top: window.innerHeight / 2 }
    refresh()
  } else refresh()
}
function visit(work: string, event: MouseEvent) {
  if (event.button !== 0 || event.ctrlKey || event.shiftKey || event.altKey || event.metaKey) return
  const target = event.currentTarget
  if (!(target instanceof Element)) return
  returning.remember({ work, filters: filters.value, source: router.currentRoute.value.fullPath, top: target.getBoundingClientRect().top })
}
watch(state, async (result) => {
  if (result.status !== 'ready' || !saved) return
  const { work, top } = saved
  saved = undefined
  await nextTick()
  requestAnimationFrame(() => {
    if (state.value !== result) return
    const row = root.value?.querySelector(`[data-work="${work}"]`)
    if (row) {
      if (document.activeElement === document.body || document.activeElement === document.querySelector('#main-content'))
        row.querySelector<HTMLAnchorElement>('h3 > a')?.focus({ preventScroll: true })
      window.scrollBy({ top: row.getBoundingClientRect().top - top })
    }
  })
})
onMounted(async () => {
  const previous = await returning.restore(props.project, props.person)
  if (previous) {
    filters.value = previous.filters
    search.value = previous.filters.q
    author.value = previous.filters.author
    saved = { work: previous.work, top: previous.top }
  }
  pending.value = false
  location()
})
onBeforeUnmount(() => clearTimeout(timer))
</script>

<template>
  <div ref="root" class="stack-cards work-library">
    <template v-if="linked || invalidLink">
      <NuxtLink class="text-link" to="/works">返回作品列表</NuxtLink>
      <p v-if="invalidLink" role="alert">此作品链接无效。</p>
      <WorkReader v-else-if="linked" :id="linked" :key="linked" :principal="principal" />
    </template>
    <template v-else>
      <nav v-if="principal && participating" class="work-controls" aria-label="参与创作">
        <button class="button secondary" type="button" @click="toggleParticipation">返回全部作品</button>
        <button class="button secondary" type="button" :aria-pressed="!showCredit" @click="showCredit = false">参与作品</button>
        <button class="button secondary" type="button" :aria-pressed="showCredit" @click="showCredit = true">署名管理</button>
      </nav>
      <WorkspaceCard v-show="!participating || !showCredit" :title="person ? '创作作品' : project ? '项目作品' : '作品列表'" icon="cube">
        <template #action>
          <button v-if="canCreate" class="button secondary" type="button" :aria-expanded="showingCreate" @click="toggleCreate">{{ showingCreate ? '关闭新建表单' : '新建草稿' }}</button>
        </template>
        <WorkCreate v-if="canCreate && createOpened" v-show="showingCreate" :principal="principal" :project-id="project" />
        <nav v-if="!person && member" class="work-controls" aria-label="作品状态">
          <button v-for="(label, status) in labels" :key="status" type="button" class="button secondary" :aria-pressed="filters.state === status" @click="apply({ state: status as WorkState, sort: '' })">{{ label }}</button>
        </nav>
        <form class="work-controls" role="search" aria-label="搜索作品" @submit.prevent="submit">
          <label>搜索标题和简介<input v-model="search" type="search" autocomplete="off" maxlength="120" @input="input" @compositionstart="compositionStart" @compositionend="compositionEnd" @keydown.enter="enter" /></label>
          <button class="button secondary" type="submit">搜索</button>
          <label>排序<select :value="filters.sort" @change="apply({ sort: ($event.target as HTMLSelectElement).value as WorkSort })">
            <option value="">{{ filters.q ? '匹配优先' : filters.state === 'PUBLISHED' ? '最新发布（默认）' : '最近更新（默认）' }}</option><option value="PUBLISHED_DESC">最新发布</option><option value="UPDATED_DESC">最近更新</option><option value="PUBLISHED_ASC">最早发布</option>
          </select></label>
          <label v-if="member && !person">范围<select :value="filters.relationship" @change="apply({ relationship: ($event.target as HTMLSelectElement).value as WorkRelationship })">
            <option value="READABLE">当前可读</option><option value="MINE">我创建的</option><option value="PARTICIPATING" :disabled="filters.state !== 'PUBLISHED'">参与创作</option><option value="MANAGEABLE">我可管理的</option>
          </select></label>
        </form>
        <details>
          <summary>作者、项目与标签</summary>
          <form class="work-controls" @submit.prevent="applyAuthor">
            <label>作者 @handle<input v-model="author" placeholder="例如 @builder" :list="authorOptions" autocomplete="off" maxlength="33" /></label>
            <datalist :id="authorOptions"><option v-for="handle in [...new Set(data?.items.flatMap(item => item.authors.flatMap(author => author.handle ? [`@${author.handle}`] : [])))]" :key="handle" :value="handle" /></datalist>
            <button class="button secondary" type="submit">应用作者</button>
            <template v-if="!project && !person && member">
              <label>项目<select :value="filters.project ?? ''" @focus="loadProjects()" @change="apply({ project: ($event.target as HTMLSelectElement).value || undefined })">
                <option value="">全部可读项目</option><option v-for="choice in choices" :key="choice.projectId" :value="choice.projectId">{{ choice.name }}</option>
              </select></label>
              <button v-if="projectCursor" class="button secondary" type="button" :disabled="projectLoad" @click="loadProjects(true)">更多项目</button>
            </template>
          </form>
          <WorkTagInput v-model="tagModel" :project="filters.project" :person="person" :state="filters.state" fixed />
          <label v-if="filters.tags.length > 1" class="tag-match">标签匹配 <select :value="filters.anyTag ? 'ANY' : 'ALL'" @change="apply({ anyTag: ($event.target as HTMLSelectElement).value === 'ANY' })"><option value="ALL">包含全部</option><option value="ANY">包含任意</option></select></label>
        </details>
        <div class="work-controls">
          <button class="button secondary" type="button" :aria-pressed="grid" @click="setLayout('grid')">卡片</button>
          <button class="button secondary" type="button" :aria-pressed="!grid" @click="setLayout('list')">列表</button>
          <button class="button secondary" type="button" @click="reset">重置筛选</button>
          <button class="button secondary" type="button" :disabled="loading" @click="refresh">刷新作品</button>
        </div>
        <div v-if="loading && !data" class="catalogue-skeleton" :class="{ grid }" aria-hidden="true"><span v-for="n in 3" :key="n" /></div>
        <ListState v-if="!data" :loading="loading" :mode="state.status === 'loading' ? state.mode : undefined" :error="problem" :empty="false" empty-message="" @retry="retry" />
        <VirtualList v-if="data?.items.length" :items="data.items" :grid="grid" :more="canContinue" :busy="loading" label="作品结果" @more="more">
          <template #default="{ item }">
            <WorkCatalogueCard :work="item" :grid="grid" :member="member" :draft="localMarks.has(item.workId)" @visit="visit" @tag="addTag">
              <ContentLikeControl v-if="item.likes" :target="{ kind: 'WORK', id: item.workId }" :state="item.likes" :session-ref="likeSession" @invalidated="refresh" />
            </WorkCatalogueCard>
          </template>
        </VirtualList>
        <ListState v-if="data" :loading="loading" :mode="state.status === 'loading' ? state.mode : undefined" :error="problem" :empty="!data.items.length" :empty-message="filters.q || filters.tags.length || filters.author || filters.project && !project ? '没有匹配作品。可重置筛选后再试。' : '此范围暂无可查看的作品。'" @retry="retry" />
        <p v-if="state.status === 'ready' && data?.items.length && !data.nextCursor" role="status">已显示全部可读结果。</p>
      </WorkspaceCard>
      <button v-if="principal && !project && !person && !participating" class="button secondary" type="button" @click="toggleParticipation">参与创作</button>
      <WorkCreditInbox v-if="participating && showCredit && principal" :principal="principal" @changed="refresh()" />
    </template>
  </div>
</template>

<style scoped>
.work-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .5rem;
  margin-block: .5rem;
}

.work-controls label {
  display: grid;
  gap: .25rem;
  min-width: 0;
}

.work-library :is(input, select, button, summary) {
  min-height: 44px;
  max-width: 100%;
}

.work-library summary {
  cursor: pointer;
  align-content: center;
}

.work-library [aria-pressed='true'] {
  border-color: currentcolor;
  font-weight: 700;
}

.tag-match {
  display: block;
  margin-block: .5rem;
}

.catalogue-skeleton {
  display: grid;
  gap: .75rem;
  padding-block: .75rem;
}

.catalogue-skeleton.grid { grid-template-columns: repeat(auto-fit, minmax(min(12rem, 100%), 1fr)); }

.catalogue-skeleton span {
  min-height: 4rem;
  border-radius: .75rem;
  background: var(--color-border);
}

.catalogue-skeleton.grid span { min-height: 11rem; }
</style>
