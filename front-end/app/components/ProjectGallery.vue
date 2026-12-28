<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjects } from '~/utils/projects'
import type { ProjectPage, ProjectRelationship } from '~/utils/projects'
import { projectStatuses, projectTypes } from '~/utils/project-state'
import type { ProjectFilters } from '~/utils/project-state'
import type { ProjectCreateCommand, ProjectProfileReceipt } from '~/utils/project-profile'
import type { BrowserCommandRecovery } from '~/composables/useBrowserCommandRecovery'

const props = defineProps<{ principal: string | null, member: boolean, joinAllowed: boolean, recovery: BrowserCommandRecovery<ProjectCreateCommand> }>()
const localMarks = useContentDraftMarks(() => props.principal, 'project')
const introductionMarks = useContentDraftMarks(() => props.principal, 'project-description')
const route = useRoute()
const { canManage } = useOverview()
const views = { mine: '我的项目', discover: '项目广场', archived: '已归档', invitations: '邀请' } as const
type View = keyof typeof views
function filterState(relationship: ProjectRelationship) {
  return {
    relationship,
    type: '' as NonNullable<ProjectFilters['projectType']> | '',
    status: '' as NonNullable<ProjectFilters['businessStatus']> | '',
    input: '', search: '', cursors: [null] as (string | null)[], index: 0,
  }
}
const states = reactive({ mine: filterState('MINE'), discover: filterState('READABLE'), archived: filterState('READABLE') })
const view = computed<View>(() => typeof route.query.view === 'string' && Object.hasOwn(views, route.query.view) ? route.query.view as View : 'mine')
const filters = computed(() => view.value === 'invitations' ? null : states[view.value])
const page = shallowRef<ProjectPage | null>(null)
const busy = ref(true)
const problem = ref('')
const searchProblem = ref('')
const showingCreate = ref(false)
const invitationCursor = ref<string | null>(null)
const layout = ref<'cards' | 'list'>('cards')
const layoutKey = 'laslog.project-gallery.layout'
const { pending, checking } = props.recovery
const resultHeading = useTemplateRef('resultHeading')
let generation = 0

function viewLink(value: View) {
  return { path: '/projects', query: value === 'mine' ? {} : { view: value } }
}
function projectLink(id: string) {
  return { path: `/projects/${id}`, query: view.value === 'mine' ? {} : { from: view.value } }
}
function setLayout(value: typeof layout.value) {
  layout.value = value
  try { localStorage.setItem(layoutKey, value) } catch { /* Rendering does not require storage. */ }
}
async function load(focus = false) {
  const current = ++generation
  const currentView = view.value
  const selected = filters.value
  page.value = null
  problem.value = ''
  busy.value = selected !== null
  if (!selected) return
  const cursor = selected.cursors[selected.index] ?? null
  try {
    const result = await fetchProjects(selected.relationship, cursor, {
      projectType: selected.type || undefined,
      businessStatus: selected.status || undefined,
      lifecycle: currentView === 'archived' ? 'ARCHIVED' : 'ACTIVE',
      q: selected.search || undefined,
    })
    if (current === generation) page.value = result
  } catch (error) {
    if (current === generation) problem.value = cursor && error instanceof ApiFailure && error.code === 'INVALID_REQUEST'
      ? '续页已过期或不再适用。请回到第一页。'
      : '暂时无法读取项目。请重试；这不代表当前没有项目。'
  } finally {
    if (current === generation) {
      busy.value = false
      if (focus) {
        await nextTick()
        if (current === generation) resultHeading.value?.focus()
      }
    }
  }
}
function first() {
  if (!filters.value) return
  filters.value.cursors = [null]
  filters.value.index = 0
  return load()
}
function turn(direction: -1 | 1) {
  const selected = filters.value
  if (!selected || busy.value) return
  const next = page.value?.nextCursor
  if (direction === 1 && next) selected.cursors.splice(selected.index + 1, Infinity, next)
  else if (direction !== -1 || selected.index === 0) return
  selected.index += direction
  void load(true)
}
function search() {
  const selected = filters.value
  if (!selected) return
  const value = selected.input.trim()
  if ([...value].length > 64 || /[\p{Cc}\p{Cs}\u2028\u2029]/u.test(value)) {
    searchProblem.value = '请输入最多 64 个字符的单行关键词。'
    return
  }
  searchProblem.value = ''
  selected.search = value
  void first()
}
function clearFilters() {
  const current = view.value
  if (current === 'invitations') return
  states[current] = filterState(current === 'mine' ? 'MINE' : 'READABLE')
  searchProblem.value = ''
  void first()
}
function selectOption(field: 'type' | 'status' | 'relationship', event: Event) {
  const selected = filters.value
  if (!selected) return
  const value = (event.target as HTMLSelectElement).value
  if (field === 'type') selected.type = value as typeof selected.type
  else if (field === 'status') selected.status = value as typeof selected.status
  else selected.relationship = value as ProjectRelationship
  void first()
}
async function created(receipt: ProjectProfileReceipt) {
  showingCreate.value = false
  await navigateTo(`/projects/${receipt.projectId}`)
}
watch(view, () => {
  searchProblem.value = ''
  void load()
}, { flush: 'sync' })
watch([pending, checking], ([command, verifying], [previous, wasVerifying]) => {
  if ((command && !previous) || (verifying && !wasVerifying)) showingCreate.value = true
})
onMounted(() => {
  try { if (localStorage.getItem(layoutKey) === 'list') layout.value = 'list' } catch { /* Optional preference. */ }
  showingCreate.value = !!pending.value || checking.value
  void load()
})
onBeforeUnmount(() => { generation++ })
</script>

<template>
  <section class="project-gallery" aria-label="项目目录">
    <header class="gallery-header">
      <div>
        <p class="eyebrow"><AppIcon name="cube" :size="16" /> 协作空间</p>
        <h1>项目</h1>
        <p class="gallery-description">继续参与的项目，或在项目广场发现新的协作。</p>
      </div>
      <div class="gallery-actions">
        <NuxtLink v-if="canManage('PLATFORM')" to="/manage/projects" class="button secondary" aria-label="项目管理"><AppIcon name="settings" :size="16" />管理</NuxtLink>
        <button v-if="member || pending || checking" type="button" class="button primary" @click="showingCreate = true">
          {{ pending || checking ? '检查创建结果' : '＋ 新建项目' }}
        </button>
      </div>
    </header>

    <div class="gallery-controls">
      <nav class="gallery-nav" aria-label="项目目录视图">
        <NuxtLink v-for="(label, key) in views" :key="key" :to="viewLink(key)" :aria-current="view === key ? 'page' : undefined">{{ label }}</NuxtLink>
      </nav>
      <form v-if="filters" class="gallery-filters" role="search" aria-label="筛选项目" @submit.prevent="search">
        <div class="gallery-search">
          <label for="project-gallery-search">搜索项目</label>
          <div class="search-field">
            <input id="project-gallery-search" v-model="filters.input" type="search" placeholder="名称或简介" autocomplete="off" :aria-invalid="!!searchProblem" :aria-describedby="searchProblem ? 'project-search-error' : undefined" @input="searchProblem = ''" />
            <button class="button secondary" type="submit">搜索</button>
          </div>
        </div>
        <label>
          <span>类型</span>
          <select :value="filters.type" @change="selectOption('type', $event)">
            <option value="">所有类型</option>
            <option value="UNCLASSIFIED">未分类</option>
            <option v-for="(label, key) in projectTypes" :key="key" :value="key">{{ label }}</option>
          </select>
        </label>
        <label>
          <span>业务状态</span>
          <select :value="filters.status" @change="selectOption('status', $event)">
            <option value="">所有状态</option>
            <option value="UNCLASSIFIED">未分类</option>
            <option v-for="(label, key) in projectStatuses" :key="key" :value="key">{{ label }}</option>
          </select>
        </label>
        <label v-if="view !== 'mine'">
          <span>项目关系</span>
          <select :value="filters.relationship" @change="selectOption('relationship', $event)">
            <option value="READABLE">当前可读</option>
            <option value="MINE">我的项目</option>
            <option value="MANAGEABLE">可管理</option>
          </select>
        </label>
        <p v-if="searchProblem" id="project-search-error" role="alert">{{ searchProblem }}</p>
      </form>
    </div>

    <section v-if="filters" class="gallery-results" aria-labelledby="project-results" :aria-busy="busy">
      <header class="results-heading">
        <div>
          <h2 id="project-results" ref="resultHeading" tabindex="-1">{{ views[view] }}</h2>
          <p v-if="filters.search" class="result-query">搜索「{{ filters.search }}」</p>
        </div>
        <div class="layout-control" role="group" aria-label="项目显示方式">
          <button type="button" :aria-pressed="layout === 'cards'" @click="setLayout('cards')">
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" fill="none" stroke="currentColor"><path d="M1.5 1.5h5v5h-5zm8 0h5v5h-5zm0 8h5v5h-5zm-8 0h5v5h-5z" /></svg>卡片
          </button>
          <button type="button" :aria-pressed="layout === 'list'" @click="setLayout('list')">
            <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true" fill="none" stroke="currentColor"><path d="M1 3h14M1 8h14M1 13h14" /></svg>列表
          </button>
        </div>
      </header>
      <p v-if="busy" class="gallery-message" role="status">正在读取当前可见项目…</p>
      <div v-else-if="problem" class="gallery-message">
        <p role="alert">{{ problem }}</p>
        <button class="button secondary" @click="first">{{ filters.index ? '从第一页重读' : '重新读取' }}</button>
      </div>
      <ul v-else-if="page?.items.length" class="project-collection" :class="`project-collection-${layout}`">
        <li v-for="project in page.items" :key="project.projectId" class="project-item">
          <NuxtLink :to="projectLink(project.projectId)" class="project-tile">
            <span class="project-mark"><AppIcon name="cube" :size="22" /></span>
            <div class="tile-main">
              <h3>{{ project.name }}</h3>
              <ProjectBadges :state="project" :archived="project.lifecycle === 'ARCHIVED'" />
              <span v-if="localMarks.has(project.projectId)" class="status-tag">未同步云端</span>
              <span v-if="introductionMarks.has(project.projectId)" class="status-tag">长说明未同步云端</span>
              <p v-if="project.summary" class="tile-summary">{{ project.summary }}</p>
              <p v-if="project.progress?.primary" class="tile-summary">
                {{ project.projectType === 'ENGINEERING' ? '主要阶段' : '主要里程碑' }}：{{ project.progress.primary.title }}
                · {{ project.progress.primary.tasks.completed }}/{{ project.progress.primary.tasks.total }} 项完成
              </p>
              <p v-if="project.progress?.engineeringTasks" class="tile-summary">
                项目进度：<template v-if="project.progress.overallPercent !== null">{{ project.progress.overallPercent }}% · </template>
                {{ project.progress.engineeringTasks.completed }}/{{ project.progress.engineeringTasks.total }} 项完成
              </p>
            </div>
            <AppIcon name="arrow" :size="18" class="tile-arrow" />
          </NuxtLink>
          <NuxtLink v-if="view !== 'mine' && filters.relationship === 'MANAGEABLE'" class="text-link" :to="{ path: '/manage/projects', query: { project: project.projectId } }">检查项目治理</NuxtLink>
        </li>
      </ul>
      <div v-else-if="page" class="gallery-message" role="status">
        <AppIcon name="cube" :size="27" />
        <h3>{{ filters.search || filters.type || filters.status || (view !== 'mine' && filters.relationship !== 'READABLE') ? '未找到匹配的项目' : view === 'mine' ? '还没有参与的项目' : view === 'archived' ? '没有可查看的归档项目' : '没有可发现的项目' }}</h3>
        <button v-if="filters.search || filters.type || filters.status || (view !== 'mine' && filters.relationship !== 'READABLE')" class="button secondary" @click="clearFilters">清除筛选</button>
        <NuxtLink v-else-if="view === 'mine'" :to="viewLink('discover')" class="button secondary">打开项目广场</NuxtLink>
        <button v-else class="button secondary" @click="first">刷新项目</button>
      </div>
      <nav v-if="page && (filters.index || page.nextCursor)" class="gallery-pager" aria-label="项目分页">
        <button type="button" class="button secondary" :disabled="!filters.index" @click="turn(-1)">上一页</button>
        <span>第 {{ filters.index + 1 }} 页</span>
        <button type="button" class="button secondary" :disabled="!page.nextCursor" @click="turn(1)">下一页</button>
      </nav>
    </section>
    <ProjectInvitationPanel v-else v-model:directory-cursor="invitationCursor" :join-allowed="joinAllowed" gallery />
    <CommunityDialog v-if="showingCreate" title="新建项目" @close="showingCreate = false">
      <ProjectCreatePanel :recovery="recovery" @created="created" />
    </CommunityDialog>
  </section>
</template>

<style scoped>
.project-gallery {
  display: grid;
  gap: 1.25rem;
}

.gallery-header, .results-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: .75rem;
  flex-wrap: wrap;
}

.gallery-header h1 {
  margin-block: .15rem;
  font-size: clamp(1.9rem, 4vw, 2.65rem);
}

.gallery-header .eyebrow {
  display: flex;
  align-items: center;
  gap: .45rem;
  color: var(--color-primary-hover);
}

.gallery-description, .result-query, .gallery-pager span { color: var(--color-muted); }

.gallery-description, .result-query {
  font-size: .875rem;
  overflow-wrap: anywhere;
}

.gallery-actions {
  display: flex;
  flex-wrap: wrap;
  gap: .5rem;
}

.gallery-controls {
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: 1rem;
}

.gallery-nav {
  display: flex;
  flex-wrap: wrap;
  gap: 0 .65rem;
  padding-inline: .75rem;
}

.gallery-nav a {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-block-size: 3rem;
  padding-inline: .45rem;
  border-block-end: 3px solid transparent;
  color: var(--color-muted);
  font-weight: 600;
}

.gallery-nav a[aria-current='page'] {
  border-block-end-color: var(--color-primary);
  color: var(--color-primary-hover);
}
.gallery-nav a:hover { color: var(--color-primary-hover); }

.gallery-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .65rem;
  padding: .75rem;
  border-block-start: 1px solid var(--color-border);
}

.gallery-filters label {
  display: grid;
  gap: .2rem;
  flex: 1 1 8rem;
  min-inline-size: 0;
  color: var(--color-muted);
  font-size: .8125rem;
  font-weight: 600;
}

.gallery-search {
  display: grid;
  gap: .2rem;
  flex: 2 1 17rem;
  min-inline-size: 0;
}

.search-field {
  display: flex;
  gap: .4rem;
}

.gallery-filters :is(input, select) {
  min-inline-size: 0;
  inline-size: 100%;
  min-block-size: 2.75rem;
  border: 1px solid var(--color-border);
  border-radius: .55rem;
  padding: .35rem .6rem;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
  font-size: 1rem;
  font-weight: 400;
}
.search-field .button { flex: none; }

.gallery-filters [role='alert'] {
  flex: 0 0 100%;
  color: var(--color-warning);
}

.gallery-results {
  display: grid;
  gap: .75rem;
}
.results-heading h2 { font-size: 1.2rem; }

.layout-control {
  display: flex;
  gap: .15rem;
  padding: .15rem;
  border: 1px solid var(--color-border);
  border-radius: .65rem;
  background: var(--color-surface);
}

.layout-control button {
  display: flex;
  align-items: center;
  gap: .35rem;
  min-block-size: 2.75rem;
  padding: .25rem .55rem;
  border: 0;
  border-radius: .48rem;
  background: transparent;
  color: var(--color-muted);
  font-size: .875rem;
}

.layout-control button[aria-pressed='true'] {
  background: var(--color-soft);
  color: var(--color-primary-hover);
  font-weight: 600;
}

.project-collection {
  display: grid;
  gap: .75rem;
  margin: 0;
  padding: 0;
  list-style: none;
}
.project-collection-cards { grid-template-columns: repeat(auto-fit, minmax(min(100%, 17rem), 1fr)); }
.project-item { min-inline-size: 0; }

.project-tile {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: start;
  gap: .7rem;
  block-size: 100%;
  padding: .9rem;
  border: 1px solid var(--color-border);
  border-radius: .85rem;
  background: var(--color-surface);
  transition: border-color 150ms ease;
}
.project-tile:hover { border-color: var(--color-primary); }

.project-mark {
  display: grid;
  place-items: center;
  inline-size: 2.65rem;
  block-size: 2.65rem;
  border-radius: .65rem;
  background: var(--color-soft);
  color: var(--color-primary-hover);
}

.tile-main {
  display: grid;
  gap: .35rem;
  overflow-wrap: anywhere;
}
.tile-main h3 { font-size: 1rem; }

.tile-arrow {
  margin-block-start: .65rem;
  color: var(--color-primary-hover);
}

.tile-summary {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  color: var(--color-muted);
  font-size: .875rem;
}

.project-collection-list {
  gap: 0;
  border: 1px solid var(--color-border);
  border-radius: .85rem;
  background: var(--color-surface);
}

.project-collection-list .project-tile {
  border: 0;
  border-radius: 0;
  background: transparent;
  padding-block: .65rem;
}
.project-collection-list .project-item + .project-item { border-block-start: 1px solid var(--color-border); }
.project-collection-list .project-tile:hover { background: var(--color-soft); }
.project-collection-list .tile-summary { -webkit-line-clamp: 1; }

.gallery-message {
  display: grid;
  justify-items: center;
  gap: .6rem;
  padding: 1.5rem .85rem;
  border: 1px solid var(--color-border);
  border-radius: .85rem;
  background: var(--color-surface);
  color: var(--color-muted);
  text-align: center;
}
.gallery-message svg { color: var(--color-primary-hover); }

.gallery-message h3 {
  color: var(--color-foreground);
  font-size: 1rem;
}

.gallery-pager {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: .65rem;
}

@media (width >= 54rem) {
  .project-collection-cards { grid-template-columns: repeat(3, minmax(0, 1fr)); }

  .project-collection-list .tile-main {
    grid-template-columns: minmax(9rem, .9fr) minmax(9rem, .8fr) minmax(0, 1.4fr);
    align-items: center;
  }
}

@media (prefers-reduced-motion: reduce) {
  .project-tile { transition: none; }
}
</style>
