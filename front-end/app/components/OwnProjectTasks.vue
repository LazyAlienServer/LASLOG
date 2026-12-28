<script lang="ts">
import { exactActivityTime } from '~/utils/activity-display'
import { onSessionInvalidated } from '~/utils/api'
import { fetchOwnWorkList, taskPriorities, taskRelations, taskStates, workReadError, workReference } from '~/utils/project-work'
import type { OwnTaskFilters } from '~/utils/project-work'
import { fetchProjects } from '~/utils/projects'
import { projectStatuses } from '~/utils/project-state'

type PickedProject = { projectId: string, name: string }
let previousView: { login: string, relation: OwnTaskFilters['relation'], business: OwnTaskFilters['businessStatus'], archived: boolean, picked: PickedProject | null } | null = null
</script>

<script setup lang="ts">
const relation = ref<OwnTaskFilters['relation']>('ASSIGNED')
const business = ref<OwnTaskFilters['businessStatus']>('')
const archived = ref(false)
const picked = shallowRef<PickedProject | null>(null)
const picker = ref(false)
let lastOwner: string | null = null
function restoreScope(login: string) {
  if (login === lastOwner) return
  const previous = previousView?.login === login ? previousView : null
  if (!previous) previousView = null
  picked.value = previous?.picked ?? null
  picker.value = false
  relation.value = previous?.relation ?? 'ASSIGNED'
  business.value = previous?.business ?? ''
  archived.value = previous?.archived ?? false
  lastOwner = login
}
const stop = onSessionInvalidated(() => { previousView = null; lastOwner = null })
onScopeDispose(stop)
const list = useProjectWorkList(
  () => `${relation.value}:${business.value}:${archived.value}:${picked.value?.projectId ?? ''}`,
  (filters, signal) => fetchOwnWorkList({ ...filters, relation: relation.value, businessStatus: business.value, includeArchived: archived.value, projectId: picked.value?.projectId }, signal),
  { continuity: () => 'own', restoreScope },
)
const { state, data, filters, size, setSize, refresh, owner, loginFailure, verifyLogin } = list
const projects = useListQuery(() => picker.value && owner.value ? fetchProjects('MINE') : undefined, () => owner.value)
const projectsState = projects.state
const projectsPage = computed(() => projectsState.value.status === 'idle' ? undefined : projectsState.value.data)
watch([owner, relation, business, archived, picked], ([login, nextRelation, nextBusiness, includeArchived, project]) => {
  if (login) previousView = { login, relation: nextRelation, business: nextBusiness, archived: includeArchived, picked: project }
})
function selectProject(event: Event) {
  const id = workReference((event.target as HTMLSelectElement).value)
  const row = projectsPage.value?.items.find(item => item.projectId === id)
  picked.value = row ? { projectId: row.projectId, name: row.name } : null
}
function moreProjects() {
  projects.append(async (current) => {
    if (!current.nextCursor) return current
    const next = await fetchProjects('MINE', current.nextCursor)
    return { items: [...current.items, ...next.items], nextCursor: next.nextCursor }
  })
}
</script>

<template>
  <section class="own-tasks">
    <div class="own-relations" role="group" aria-label="我与任务的关系">
      <button v-for="(label, key) in taskRelations" :key="key" type="button" class="button secondary" :aria-pressed="key === relation" @click="relation = key">{{ label }}</button>
    </div>
    <div class="own-project-picker">
      <button type="button" class="button secondary" :aria-expanded="picker" @click="picker = !picker">{{ picker ? '关闭项目筛选' : '按项目筛选' }}</button>
      <span v-if="picked">{{ picked.name }} <button type="button" class="button secondary" @click="picked = null">清除项目筛选</button></span>
    </div>
    <div v-if="picker" class="entry-confirm">
      <ListState :loading="projectsState.status === 'loading'" :error="projectsState.status === 'error' ? workReadError(projectsState.error) : undefined" :empty="projectsState.status === 'ready' && !projectsPage?.items.length" empty-message="没有可供选择的项目。" @retry="projects.refresh" />
      <label v-if="projectsPage?.items.length">选择项目 <select :value="picked?.projectId ?? ''" @change="selectProject"><option value="">所有项目</option><option v-for="row in projectsPage.items" :key="row.projectId" :value="row.projectId">{{ row.name }}</option></select></label>
      <button v-if="projectsPage?.nextCursor" type="button" class="button secondary" :disabled="projectsState.status === 'loading'" @click="moreProjects">更多项目</button>
    </div>
    <ProjectWorkFilters v-model="filters">
      <label>项目业务状态 <select v-model="business"><option value="">活动项目（准备中、进行中）</option><option value="ALL">不限业务状态</option><option v-for="(name, key) in projectStatuses" :key="key" :value="key">{{ name }}</option></select></label>
    </ProjectWorkFilters>
    <label class="checkbox-label"><input v-model="archived" type="checkbox" /> 包含已归档项目</label>
    <ListState :loading="state.status === 'loading' || (!owner && !loginFailure)" :error="state.status === 'error' ? workReadError(state.error) : loginFailure ? workReadError(loginFailure) : undefined" :empty="state.status === 'ready' && !data?.items.length" empty-message="没有匹配的任务。请检查任务关系、项目状态或筛选条件。" @retry="loginFailure ? verifyLogin(false) : refresh()" />
    <ul v-if="data?.items.length" class="own-task-list">
      <li v-for="row in data.items" :key="row.taskId">
        <NuxtLink class="text-link own-task-title" :to="{ path: `/projects/${row.projectId}`, query: { tab: 'tasks', task: row.taskId } }">{{ row.title }}</NuxtLink>
        <span>{{ row.projectName }}<span v-if="row.stageTitle"> · {{ row.stageTitle }}</span></span>
        <span>{{ taskStates[row.state] }} · {{ taskPriorities[row.priority] }}优先级<span v-if="row.lifecycle === 'ARCHIVED'"> · 项目已归档</span></span>
        <time v-if="row.deadline" :datetime="row.deadline">{{ exactActivityTime(row.deadline) }}</time><span v-else>无截止时间</span>
      </li>
    </ul>
    <AppPagination v-if="data" :page="filters.page" :size="size" :total="data.total" @page="filters = { ...filters, page: $event }" @size="setSize" />
  </section>
</template>

<style scoped>

.own-tasks {
  display: grid;
  gap: .85rem;
  min-width: 0;
}

.own-relations, .own-project-picker {
  display: flex;
  flex-wrap: wrap;
  gap: .45rem;
  align-items: center;
}
.own-tasks :is(.button, select) { min-height: 44px; }

.own-relations [aria-pressed='true'] {
  box-shadow: inset 0 0 0 1px var(--color-primary);
  border-color: var(--color-primary);
  font-weight: 650;
}

.own-tasks select {
  max-width: 100%;
  padding: .4rem .5rem;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  background: var(--color-surface);
  color: inherit;
  font: inherit;
}

.own-task-list {
  list-style: none;
  margin: 0;
  padding: 0;
  border: 1px solid var(--color-border);
  border-radius: .75rem;
}

.own-task-list li {
  display: grid;
  grid-template-columns: minmax(0, 2fr) repeat(3, minmax(0, 1fr));
  align-items: center;
  gap: .35rem .7rem;
  padding: .5rem .7rem;
  overflow-wrap: anywhere;
}
.own-task-list li + li { border-block-start: 1px solid var(--color-border); }

.own-task-title {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  font-weight: 650;
}

@media (width <= 700px) {
  .own-task-list li { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .own-task-title { grid-column: 1 / -1; }
}
</style>
