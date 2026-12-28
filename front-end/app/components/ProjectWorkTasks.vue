<script setup lang="ts">
import { exactActivityTime } from '~/utils/activity-display'
import { fetchProgressAuthority, fetchProjectWorkList, fetchWorkProgress, taskPriorities, taskStates, workReadError, workReference } from '~/utils/project-work'
import type { ProjectWorkRow, TaskState, WorkTaskInput } from '~/utils/project-work'
import { scopedReferenceAuthoring } from '~/utils/reference-authoring'

const props = defineProps<{ projectId: string, principal: string | null }>()
const taskMarks = useContentDraftMarks(() => props.principal, 'task')
const noteMarks = useContentDraftMarks(() => props.principal, 'task-completion')
function hasDraft(task: string) {
  const key = `${props.projectId}:${task}`
  return taskMarks.value.has(key) || noteMarks.value.has(key)
}
const route = useRoute()
const router = useRouter()
const ungrouped = computed(() => route.query.grouping === 'UNGROUPED')
const outstanding = computed(() => route.query.completion === 'OUTSTANDING')
const unassigned = computed(() => route.query.assignment === 'UNASSIGNED')
const queryStage = computed(() => ungrouped.value ? null : workReference(route.query.stage))
const participant = computed<{ assignee?: string, completedBy?: string } | null>(() => {
  const { assignee, completedBy } = route.query
  if (assignee !== undefined && completedBy !== undefined) return null
  if (assignee !== undefined) {
    const id = workReference(assignee)
    return id ? { assignee: id } : null
  }
  if (completedBy !== undefined) {
    const id = workReference(completedBy)
    return id ? { completedBy: id } : null
  }
  return {}
})
const taskId = computed(() => workReference(route.query.task))
const malformedTask = computed(() => route.query.task !== undefined && !taskId.value)
const project = computed(() => workReference(props.projectId))
const newTaskAuthoring = computed(() => project.value ? scopedReferenceAuthoring({ kind: 'task', projectId: project.value }) : undefined)
const root = useTemplateRef('root')
const listHeading = useTemplateRef('listHeading')
const quickTitle = useTemplateRef('quickTitle')
const quick = ref('')
const form = shallowRef<WorkTaskInput | null>(null)
const formDirty = ref(false)
const compact = ref(false)
const desktopView = ref<'list' | 'board'>('list')
const mobileView = ref<'list' | 'board'>('list')
const view = computed(() => compact.value ? mobileView.value : desktopView.value)
const dragId = ref<string | null>(null)
const dragTarget = ref<TaskState | null>(null)
const move = shallowRef<{ taskId: string, to: TaskState } | null>(null)
const storageKey = 'laslog.project-tasks.view'
let openedHere = false
let restoreTask: string | null = null
const awaitingFocus = ref<string | null>(null)
let focusQuickAfterRefresh = false
let viewport: MediaQueryList | undefined

const projectRead = useProjectWorkRead(() => project.value, async (key, signal) => {
  const [progress, authority] = await Promise.all([
    fetchWorkProgress(key, signal),
    fetchProgressAuthority(key, signal),
  ])
  return { progress, authority }
})
const progress = computed(() => projectRead.data.value?.progress)
const authority = computed(() => projectRead.data.value?.authority)
const stageName = computed(() => progress.value?.projectType === 'LONG_TERM' ? '里程碑' : '阶段')
const stageById = computed(() => new Map(progress.value?.stages.map(stage => [stage.stageId, stage])))
const stageFilter = computed(() => queryStage.value && stageById.value.has(queryStage.value) ? queryStage.value : null)
const canRead = computed(() => !!projectRead.login.value && authority.value?.canReadTasks === true)
const list = useProjectWorkList(
  () => canRead.value && project.value && participant.value ? `${project.value}:${stageFilter.value ?? ''}:${ungrouped.value}:${outstanding.value}:${unassigned.value}:${participant.value.assignee ?? ''}:${participant.value.completedBy ?? ''}` : null,
  (filters, signal) => fetchProjectWorkList(project.value!, {
    ...filters,
    ...(ungrouped.value ? { grouping: 'UNGROUPED' } : {}),
    ...(outstanding.value ? { completion: 'OUTSTANDING' } : {}),
    ...(unassigned.value ? { assignment: 'UNASSIGNED' } : {}),
  }, stageFilter.value, signal, participant.value ?? undefined),
  // A readiness or member drilldown opens its own scope, not old hidden search filters.
  { browserLogin: () => projectRead.login.value, continuity: () => outstanding.value || participant.value?.assignee || participant.value?.completedBy ? null : `project:${project.value}` },
)
const { state, data, ready, filters, size, setSize, refresh: refreshList } = list
const states = Object.entries(taskStates) as [TaskState, string][]
const columns = computed(() => {
  const byState: Record<TaskState, ProjectWorkRow[]> = { TODO: [], IN_PROGRESS: [], BLOCKED: [], COMPLETED: [] }
  for (const row of data.value?.items ?? []) byState[row.state].push(row)
  return byState
})
const { run, busy, error, command, receipt, retryConfirmed, retry, lookup, forget } = useProjectWorkCommand((_result, action) => {
  if (action.kind === 'taskCreate') {
    const consecutive = form.value === null
    quick.value = ''
    form.value = null
    formDirty.value = false
    focusQuickAfterRefresh = consecutive
  }
  void projectRead.refresh()
}, () => { void projectRead.refresh() })
const disabled = computed(() => !projectRead.login.value || busy.value || !!command.value)
watch(disabled, async (unavailable) => {
  if (unavailable || !focusQuickAfterRefresh) return
  focusQuickAfterRefresh = false
  await nextTick()
  quickTitle.value?.focus()
})
const dirty = computed(() => formDirty.value || (quick.value.trim() !== '') || busy.value || !!command.value)
useProjectWorkDraftGuard(() => dirty.value, (to, from) => to.path === from.path && to.query.tab === from.query.tab
  && to.query.stage === from.query.stage && to.query.grouping === from.query.grouping
  && to.query.assignee === from.query.assignee && to.query.completedBy === from.query.completedBy
  && (to.query.task !== from.query.task || !busy.value && !command.value))

function resize() { compact.value = viewport?.matches ?? false }
onMounted(() => {
  try { desktopView.value = window.localStorage.getItem(storageKey) === 'board' ? 'board' : 'list' } catch { /* This visit defaults to the list. */ }
  viewport = window.matchMedia('(max-width: 700px)')
  resize()
  viewport.addEventListener('change', resize)
})
onBeforeUnmount(() => viewport?.removeEventListener('change', resize))
function setView(value: 'list' | 'board') {
  if (compact.value) { mobileView.value = value; return }
  desktopView.value = value
  try { window.localStorage.setItem(storageKey, value) } catch { /* The current visit retains its selection. */ }
}
const originQuery = computed(() => route.query.from === 'archived' || route.query.from === 'discover' ? { from: route.query.from } : {})
function taskLocation(id?: string) {
  return {
    path: route.path,
    query: {
      ...originQuery.value,
      tab: 'tasks',
      stage: queryStage.value ?? undefined,
      grouping: ungrouped.value ? 'UNGROUPED' : undefined,
      completion: outstanding.value ? 'OUTSTANDING' : undefined,
      assignment: unassigned.value ? 'UNASSIGNED' : undefined,
      ...participant.value,
      task: id,
    },
  }
}
async function openTask(id: string, target?: TaskState) {
  const replacing = !!taskId.value
  if (taskId.value === id) return
  move.value = target ? { taskId: id, to: target } : null
  const previous = restoreTask
  if (!replacing) restoreTask = id
  const failed = await (replacing ? router.replace(taskLocation(id)) : router.push(taskLocation(id)))
  if (failed) { move.value = null; restoreTask = previous }
  else if (!replacing) openedHere = true
}
function linkClick(event: MouseEvent, id: string) {
  if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.altKey || event.shiftKey) return
  event.preventDefault()
  void openTask(id)
}
function closeTask() {
  if (openedHere && taskId.value) router.back()
  else void router.replace(taskLocation())
}
watch(taskId, async (now, before) => {
  if (now || !before) return
  openedHere = false
  move.value = null
  awaitingFocus.value = restoreTask ?? before
  restoreTask = null
  await nextTick()
  if (!ready.value && !taskId.value) listHeading.value?.focus({ preventScroll: true })
})
watch([ready, awaitingFocus], async ([ready, focusId]) => {
  if (!ready || !focusId || taskId.value) return
  await nextTick()
  if (awaitingFocus.value !== focusId || taskId.value) return
  const focused = document.activeElement
  if (focused === document.body || focused === listHeading.value || !root.value?.contains(focused)) {
    const link = root.value?.querySelector<HTMLElement>(`[data-task-link="${focusId}"]`)
    const target = link ?? listHeading.value
    target?.focus({ preventScroll: true })
  }
  awaitingFocus.value = null
})
async function setStage(event: Event) {
  const select = event.target as HTMLSelectElement
  const grouping = select.value === 'UNGROUPED' ? select.value : undefined
  const stage = workReference(select.value)
  select.value = ungrouped.value ? 'UNGROUPED' : stageFilter.value ?? ''
  if (stage === stageFilter.value && !!grouping === ungrouped.value) return
  const location = taskLocation()
  const rejected = await router.replace({ ...location, query: { ...location.query, stage: stage ?? undefined, grouping } })
  if (!rejected) { quick.value = ''; form.value = null; formDirty.value = false }
}
function setTaskScope(field: 'completion' | 'assignment', event: Event) {
  const checkbox = event.target as HTMLInputElement
  const checked = checkbox.checked
  checkbox.checked = field === 'completion' ? outstanding.value : unassigned.value
  const location = taskLocation()
  void router.replace({ ...location, query: { ...location.query, [field]: checked ? (field === 'completion' ? 'OUTSTANDING' : 'UNASSIGNED') : undefined } })
}
function taskUpdated(progressChanged: boolean) {
  if (progressChanged) void projectRead.refresh()
  else refreshList()
}
function canMove(row: ProjectWorkRow, target: TaskState) {
  if (!ready.value || row.state === target || disabled.value) return false
  if (target === 'COMPLETED') return row.actions.canComplete
  if (row.state === 'COMPLETED') return target === 'IN_PROGRESS' && row.actions.canReopen
  return row.actions.canChangeState
}
function moves(row: ProjectWorkRow) { return states.filter(([state]) => canMove(row, state)) }
function startDrag(event: DragEvent, row: ProjectWorkRow) {
  if (!event.dataTransfer || !moves(row).length) { event.preventDefault(); return }
  event.dataTransfer.effectAllowed = 'move'
  event.dataTransfer.setData('text/plain', 'project-task')
  dragId.value = row.taskId
}
function canDrop(status: TaskState) {
  const row = data.value?.items.find(row => row.taskId === dragId.value)
  return row && canMove(row, status) ? row : undefined
}
function dragOver(event: DragEvent, status: TaskState) {
  if (!canDrop(status)) return
  event.preventDefault()
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
  dragTarget.value = status
}
function finishDrag() { dragId.value = null; dragTarget.value = null }
function drop(event: DragEvent, status: TaskState) {
  const row = canDrop(status)
  finishDrag()
  if (!row) return
  event.preventDefault()
  void openTask(row.taskId, status)
}
function selectMove(event: Event, row: ProjectWorkRow) {
  const select = event.target as HTMLSelectElement
  const target = select.value as TaskState
  select.value = ''
  if (canMove(row, target)) void openTask(row.taskId, target)
}
function create(input: WorkTaskInput) {
  if (progress.value && !disabled.value && authority.value?.canCreateTask) run(progress.value, projectRead.login.value, { kind: 'taskCreate', input })
}
function quickCreate() {
  if (quick.value.trim()) create({ title: quick.value, description: null, priority: 'NORMAL', stageId: stageFilter.value, deadline: null, participantCap: null })
}
function openCreate() {
  form.value = { title: quick.value, description: null, priority: 'NORMAL', stageId: stageFilter.value, deadline: null, participantCap: null }
}
function cancelCreate() {
  if (formDirty.value && !window.confirm('放弃未保存的任务资料？')) return
  formDirty.value = false
  form.value = null
}
</script>

<template>
  <section ref="root" class="tasks-work">
    <header class="tasks-header">
      <div><p class="tasks-kicker">PROJECT TASKS</p><h2 ref="listHeading" tabindex="-1">项目任务</h2></div>
      <div class="tasks-actions">
        <NuxtLink class="text-link" to="/me/tasks">我的任务</NuxtLink>
        <NuxtLink v-if="progress" class="text-link" :to="{ path: route.path, query: { ...originQuery, tab: 'progress', ...(queryStage ? { stage: queryStage } : {}) } }">查看进度</NuxtLink>
        <NuxtLink v-if="canRead && project" class="text-link" :to="{ path: `/projects/${project}/graph`, query: originQuery }" no-prefetch>查看依赖图谱</NuxtLink>
      </div>
    </header>
    <ListState v-if="!projectRead.data.value" :loading="projectRead.loading.value" :error="projectRead.failure.value ? workReadError(projectRead.failure.value) : undefined" :empty="!project" empty-message="未找到可访问的项目。" @retry="projectRead.refresh(false)" />
    <p v-else-if="authority?.canReadTasks === false" role="status">当前无法查看项目任务。此处需要有效的项目成员关系。</p>
    <p v-else-if="!participant" role="alert">成员筛选链接无效。<NuxtLink class="text-link" :to="taskLocation()" replace>清除成员筛选</NuxtLink></p>
    <template v-else>
      <div v-if="authority?.canCreateTask" class="tasks-create">
        <div class="tasks-create-title"><strong>快速新增</strong><span>{{ stageFilter ? stageById.get(stageFilter)?.title : '未分组' }} · 仅填写标题，创建不会自动领取</span></div>
        <form v-if="!form" class="tasks-actions quick-create" @submit.prevent="quickCreate">
          <input ref="quickTitle" v-model="quick" aria-label="快速新增任务标题" required :disabled="disabled" />
          <button class="button primary" :disabled="disabled || !quick.trim()">添加任务</button>
          <button type="button" class="button secondary" :disabled="disabled" @click="openCreate">填写完整任务</button>
        </form>
        <ProjectWorkTaskForm
          v-else :initial="form" :stages="progress?.stages ?? []" :stage-label="stageName" :disabled="disabled"
          :reference-authoring="newTaskAuthoring" @dirty="formDirty = $event" @save="create" @cancel="cancelCreate" />
      </div>
      <ProjectWorkFeedback v-model:retry-confirmed="retryConfirmed" :busy="busy" :error="error" :pending="!!command" :saved="!!receipt" @lookup="lookup" @retry="retry" @forget="forget" />
      <ProjectWorkFilters v-model="filters">
        <label>{{ stageName }} <select :aria-label="stageName" :value="ungrouped ? 'UNGROUPED' : stageFilter ?? ''" @change="setStage"><option value="">全部{{ stageName }}</option><option value="UNGROUPED">仅未分组</option><option v-for="stage in progress?.stages ?? []" :key="stage.stageId" :value="stage.stageId">{{ stage.title }}</option></select></label>
      </ProjectWorkFilters>
      <div class="tasks-actions task-scope" role="group" aria-label="任务范围">
        <label class="checkbox-label"><input type="checkbox" :checked="outstanding" @change="setTaskScope('completion', $event)" />仅未完成任务</label>
        <label class="checkbox-label"><input type="checkbox" :checked="unassigned" @change="setTaskScope('assignment', $event)" />仅未分配执行者</label>
      </div>
      <p v-if="queryStage && !stageFilter" role="status">原{{ stageName }}已不可用，已清除此分组限制。</p>
      <div class="tasks-toolbar">
        <div class="tasks-actions" role="group" aria-label="任务视图">
          <button type="button" class="button secondary" :aria-pressed="view === 'list'" @click="setView('list')">列表</button>
          <button type="button" class="button secondary" :aria-pressed="view === 'board'" @click="setView('board')">看板</button>
        </div>
        <span v-if="data">{{ data.total }} 项匹配任务<span v-if="view === 'board'"> · 看板展示当前分页</span></span>
      </div>
      <ListState :loading="state.status === 'loading'" :error="state.status === 'error' ? workReadError(state.error) : undefined" :empty="state.status === 'ready' && !data?.items.length" empty-message="没有匹配的任务。可调整筛选条件或添加新任务。" @retry="refreshList" />
      <template v-if="data?.items.length">
        <ul v-if="view === 'list'" class="task-list">
          <li v-for="row in data.items" :key="row.taskId" class="task-row">
            <a class="task-name" :data-task-link="row.taskId" :href="router.resolve(taskLocation(row.taskId)).href" @click="linkClick($event, row.taskId)">{{ row.title }}</a>
            <span v-if="hasDraft(row.taskId)" class="status-tag">未同步云端</span>
            <span>{{ stageById.get(row.stageId ?? '')?.title ?? '未分组' }}</span>
            <span>{{ taskStates[row.state] }} · {{ taskPriorities[row.priority] }}优先级</span>
            <time v-if="row.deadline" :datetime="row.deadline">{{ exactActivityTime(row.deadline) }}</time><span v-else>无截止时间</span>
          </li>
        </ul>
        <div v-else class="task-board" aria-label="按状态显示当前页的任务" @dragleave.self="dragTarget = null">
          <section v-for="[status, label] in states" :key="status" class="task-column" :class="{ 'drop-target': dragTarget === status }" :aria-label="label" @dragover="dragOver($event, status)" @drop="drop($event, status)">
            <h3>{{ label }} <span>{{ columns[status].length }}</span></h3>
            <p v-if="!columns[status].length">此页无任务</p>
            <ul v-else>
              <li v-for="row in columns[status]" :key="row.taskId" class="task-card" :draggable="moves(row).length > 0" @dragstart="startDrag($event, row)" @dragend="finishDrag">
                <a class="task-name" :data-task-link="row.taskId" :href="router.resolve(taskLocation(row.taskId)).href" draggable="false" @click="linkClick($event, row.taskId)">{{ row.title }}</a>
                <span v-if="hasDraft(row.taskId)" class="status-tag">未同步云端</span>
                <span>{{ taskPriorities[row.priority] }}优先级 · {{ stageById.get(row.stageId ?? '')?.title ?? '未分组' }}</span>
                <time v-if="row.deadline" :datetime="row.deadline">{{ exactActivityTime(row.deadline) }}</time>
                <label v-if="moves(row).length">移动到 <select :aria-label="`移动任务：${row.title}`" @change="selectMove($event, row)"><option value="">选择状态</option><option v-for="[destination, name] in moves(row)" :key="destination" :value="destination">{{ name }}</option></select></label>
              </li>
            </ul>
          </section>
        </div>
      </template>
      <AppPagination v-if="data" :page="filters.page" :size="size" :total="data.total" @page="filters = { ...filters, page: $event }" @size="setSize" />
    </template>
    <div v-if="malformedTask" class="entry-confirm" role="alert">任务链接无效。<NuxtLink class="text-link" :to="taskLocation()" replace>返回任务列表</NuxtLink></div>
    <ProjectWorkTaskDrawer v-if="project && participant && taskId && progress && authority?.canReadTasks" :key="`${project}:${taskId}`" :project-id="project" :task-id="taskId" :stages="progress.stages" :stage-label="stageName" :move-to="move?.taskId === taskId ? move.to : undefined" @open="openTask" @close="closeTask" @changed="taskUpdated" @deleted="taskUpdated(true); closeTask()" />
  </section>
</template>

<style scoped>

.tasks-work {
  display: grid;
  gap: 1rem;
  min-width: 0;
}
.tasks-work :is(h2, h3, p) { margin: 0; }

.tasks-header, .tasks-toolbar, .tasks-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .5rem;
}
.tasks-header, .tasks-toolbar { justify-content: space-between; }
.tasks-kicker, .tasks-create-title span, .task-column > p, .task-card > span, .task-card time { color: var(--color-muted); }

.tasks-kicker {
  font-size: .875rem;
  font-weight: 650;
}

.tasks-create {
  display: grid;
  gap: .6rem;
  padding: .85rem;
  border: 1px solid var(--color-border);
  border-radius: .75rem;
  background: var(--color-surface);
}

.tasks-create-title {
  display: flex;
  flex-wrap: wrap;
  gap: .35rem .8rem;
}
.quick-create { min-width: 0; }
.quick-create input { flex: 1 1 13rem; }
.tasks-work :is(.button, input:not([type='checkbox']), select), .task-scope label { min-height: 44px; }

.quick-create input, .task-card select {
  min-width: 0;
  max-width: 100%;
  padding: .4rem .55rem;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  color: inherit;
  background: var(--color-surface);
  font: inherit;
}

.tasks-toolbar .button[aria-pressed='true'] {
  border-color: var(--color-primary);
  box-shadow: inset 0 0 0 1px var(--color-primary);
  font-weight: 700;
}

.task-list, .task-column ul {
  list-style: none;
  padding: 0;
  margin: 0;
}

.task-list {
  border: 1px solid var(--color-border);
  border-radius: .75rem;
  overflow: hidden;
}

.task-row {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 1fr) minmax(0, 1fr) minmax(0, 1fr);
  align-items: center;
  gap: .5rem 1rem;
  padding: .6rem .85rem;
  overflow-wrap: anywhere;
}
.task-row + .task-row { border-block-start: 1px solid var(--color-border); }
.task-row:nth-child(even) { background: var(--color-soft); }

.task-name {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  text-decoration: underline;
  text-underline-offset: .15em;
  color: var(--color-primary-hover);
  font-weight: 650;
  overflow-wrap: anywhere;
}

.task-board {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  align-items: stretch;
  gap: .55rem;
}

.task-column {
  min-width: 0;
  min-height: 9rem;
  padding: .6rem;
  border: 1px solid var(--color-border);
  border-radius: .75rem;
  background: var(--color-soft);
}

.task-column.drop-target {
  border-color: var(--color-primary);
  box-shadow: inset 0 0 0 2px var(--color-primary);
}

.task-column h3 {
  display: flex;
  justify-content: space-between;
  padding-block-end: .55rem;
  font-size: 1rem;
}
.task-column h3 span { font-variant-numeric: tabular-nums; }
.task-column li + li { margin-top: .4rem; }

.task-card {
  display: grid;
  gap: .2rem;
  min-width: 0;
  padding: .5rem;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  background: var(--color-surface);
  overflow-wrap: anywhere;
}
.task-card[draggable='true'] { cursor: grab; }

.task-card label {
  display: grid;
  font-size: .9rem;
}

@media (width <= 900px) {
  .task-board { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}

@media (width <= 700px) {
  .task-row { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .task-row .task-name { grid-column: 1 / -1; }
}

@media (width <= 500px) {
  .task-board { grid-template-columns: minmax(0, 1fr); }
}
</style>
