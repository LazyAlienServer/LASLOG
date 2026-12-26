<script setup lang="ts">
import { exactActivityTime } from '~/utils/activity-display'
import { fetchProjectTaskBody, fetchTaskAuthority, fetchWorkTask, taskPriorities, taskStates, workReadError } from '~/utils/project-work'
import { scopedReferenceAuthoring } from '~/utils/reference-authoring'
import type { TaskPriority, TaskState, WorkAction, WorkStage, WorkTaskInput } from '~/utils/project-work'
import type { ProjectWorkDocument } from '~/utils/content-markdown'

const props = defineProps<{ projectId: string, taskId: string, stages: WorkStage[], stageLabel: string, moveTo?: TaskState }>()
const emit = defineEmits<{ close: [], open: [string], changed: [progressChanged: boolean], deleted: [] }>()
const heading = useId()
const dialog = useTemplateRef('dialog')
const closeButton = useTemplateRef('closeButton')
const checklist = useTemplateRef('checklist')
const assignments = useTemplateRef('assignments')
const dependencies = useTemplateRef('dependencies')
const editing = shallowRef<{ initial: WorkTaskInput, tag: string } | null>(null)
const editDirty = ref(false)
const checklistDirty = ref(false)
const completing = ref(false)
const note = ref('')
const taskText = ref('')
function document(purpose: 'task' | 'task-completion'): ProjectWorkDocument {
  return { projectId: props.projectId, purpose, documentId: props.taskId }
}
const authoring = computed(() => scopedReferenceAuthoring({ kind: 'task', projectId: props.projectId, id: props.taskId }))
const completionAuthoring = computed(() => scopedReferenceAuthoring({ kind: 'task-completion', projectId: props.projectId, id: props.taskId }))
async function readText(owner: ProjectWorkDocument) {
  const latest = await fetchWorkTask(owner.projectId, owner.documentId)
  if (owner.purpose === 'task-completion' && latest.state === 'COMPLETED') return null
  const raw = owner.purpose === 'task-completion' ? latest.completionNote
    : latest.descriptionReferences ? (await fetchProjectTaskBody(latest, 'description', true)).markdown : latest.description
  return { version: latest.tag, body: raw ?? '' }
}
const taskDraft = useProjectDocumentDraft(taskText, readText)
const noteDraft = useProjectDocumentDraft(note, readText)
const copied = ref('')
const notice = ref('')
const { data, loading, failure, login, refresh } = useProjectWorkRead(() => props.taskId, async (taskId, signal) => {
  const [task, authority] = await Promise.all([
    fetchWorkTask(props.projectId, taskId, signal),
    fetchTaskAuthority(props.projectId, taskId, signal),
  ])
  const [description, completion] = await Promise.all([
    task.descriptionReferences ? fetchProjectTaskBody(task, 'description', false, signal).catch(() => undefined) : undefined,
    task.completionReferences ? fetchProjectTaskBody(task, 'completion', false, signal).catch(() => undefined) : undefined,
  ])
  return { task, authority, description, completion }
})
const task = computed(() => data.value?.task)
const authority = computed(() => data.value?.authority ?? null)
const stale = computed(() => !!editing.value && editing.value.tag !== task.value?.tag)
const { run, busy, error, command, receipt, retryConfirmed, retry, lookup, forget } = useProjectWorkCommand((_result, action) => {
  if (action.kind === 'taskDelete') {
    editDirty.value = false
    checklistDirty.value = false
    note.value = ''
    emit('deleted')
    return
  }
  if (action.kind === 'taskEdit' && editing.value) {
    void taskDraft.accepted(action.input.description ?? '')
    editing.value = null; editDirty.value = false
  }
  if (action.kind === 'taskComplete') {
    void noteDraft.accepted(action.note ?? '')
    completing.value = false
  }
  if (action.kind === 'checkEdit' || action.kind === 'checkCreate') checklist.value?.reset()
  if (action.kind === 'assign' || action.kind === 'unassign') assignments.value?.reset()
  if (action.kind === 'addEdge' || action.kind === 'removeEdge') dependencies.value?.updated()
  emit('changed', !['claim', 'exit', 'assign', 'unassign'].includes(action.kind))
  void refresh()
}, () => {
  taskDraft.finishSubmission(); noteDraft.finishSubmission()
  if (editing.value) void taskDraft.refreshRemote()
  if (completing.value) void noteDraft.refreshRemote()
  emit('changed', true); void refresh()
})
const disabled = computed(() => busy.value || loading.value || !login.value || !!command.value || taskDraft.staging.value || noteDraft.staging.value)
const dirty = computed(() => editDirty.value || checklistDirty.value || note.value !== '' || busy.value || !!command.value)
useProjectWorkDraftGuard(() => dirty.value)

onMounted(() => { dialog.value?.showModal(); closeButton.value?.focus() })
onBeforeUnmount(() => dialog.value?.close())
function transition(next: TaskState) {
  const row = task.value
  const permitted = authority.value
  if (!row || !permitted || next === row.state || disabled.value) return
  notice.value = ''
  if (next === 'COMPLETED' && permitted.canComplete) { void beginCompletion(); return }
  if (row.state === 'COMPLETED') {
    if (next === 'IN_PROGRESS' && permitted.canReopen) submit({ kind: 'taskReopen', taskId: row.taskId })
  } else if (next !== 'COMPLETED' && permitted.canChangeState) submit({ kind: 'taskState', state: next, taskId: row.taskId })
}
let offeredMove = false
watch(login, (login) => {
  if (!login || offeredMove || !props.moveTo) return
  offeredMove = true
  const row = task.value
  const current = authority.value
  if (!row || !current || (props.moveTo === 'COMPLETED' ? !current.canComplete
    : row.state === 'COMPLETED' ? !current.canReopen || props.moveTo !== 'IN_PROGRESS' : !current.canChangeState)) {
    notice.value = '当前已不能移入该状态，未提交更改。'
    return
  }
  transition(props.moveTo)
}, { flush: 'post' })
function submit(action: WorkAction) {
  if (task.value && !disabled.value) run(task.value, login.value, action)
}
async function beginEdit() {
  if (!task.value || !authority.value?.canEdit || disabled.value) return
  if (!await taskDraft.start(document('task')) || !task.value || !authority.value?.canEdit) return
  editing.value = { initial: task.value, tag: task.value.tag }
}
async function beginCompletion() {
  if (!authority.value?.canComplete || !await noteDraft.start(document('task-completion'))) return
  if (authority.value?.canComplete) completing.value = true
}
async function cancelEdit() {
  if (!await taskDraft.close()) return
  editing.value = null
  editDirty.value = false
}
async function saveEdit(input: WorkTaskInput) {
  const source = task.value
  if (!source || stale.value || !authority.value?.canEdit || disabled.value) return
  const markdown = await taskDraft.prepare(source.tag)
  if (markdown === undefined) return
  if (task.value?.tag !== source.tag || !authority.value?.canEdit || disabled.value) { taskDraft.finishSubmission(); return }
  if (!run(source, login.value, { kind: 'taskEdit', taskId: source.taskId, input: { ...input, description: markdown || null } })) taskDraft.finishSubmission()
}
async function finish() {
  const source = task.value
  if (!source || !authority.value?.canComplete || disabled.value) return
  const markdown = await noteDraft.prepare(source.tag)
  if (markdown === undefined) return
  if (task.value?.tag !== source.tag || !authority.value?.canComplete || disabled.value) { noteDraft.finishSubmission(); return }
  if (!run(source, login.value, { kind: 'taskComplete', taskId: source.taskId, note: markdown })) noteDraft.finishSubmission()
}
async function discardCompletion() {
  if (await noteDraft.close()) completing.value = false
}
function removeTask() {
  if (task.value && authority.value?.canDelete && window.confirm(`永久删除「${task.value.title}」？执行者分配、检查清单以及此任务的前置和后续关联会一并移除；其他任务不会被删除。此操作不可撤销。`)) {
    submit({ kind: 'taskDelete', taskId: task.value.taskId })
  }
}
async function copyLink() {
  const url = window.location.href
  try { await navigator.clipboard.writeText(url); copied.value = '已复制任务链接。' }
  catch { copied.value = '无法访问剪贴板；可从地址栏复制当前任务链接。' }
}
async function changePriority(event: Event) {
  const row = task.value
  const select = event.target as HTMLSelectElement
  if (!row || editing.value || !authority.value?.canEdit) return
  const priority = select.value as TaskPriority
  select.value = row.priority
  if (priority !== row.priority) {
    const { title, stageId, deadline, participantCap } = row
    const caller = login.value
    try {
      const description = row.descriptionReferences ? (await fetchProjectTaskBody(row, 'description', true)).markdown : row.description
      if (caller !== login.value || row.tag !== task.value?.tag || !authority.value?.canEdit || editing.value) return
      submit({ kind: 'taskEdit', taskId: row.taskId, input: { title, description, stageId, deadline, participantCap, priority } })
    } catch {
      if (caller === login.value) notice.value = '未能确认当前任务说明与版本，优先级未更改。'
    }
  }
}
function changeStatus(event: Event) {
  const select = event.target as HTMLSelectElement
  const status = select.value as TaskState
  if (task.value) select.value = task.value.state
  transition(status)
}
</script>

<template>
  <dialog ref="dialog" class="project-task-drawer" :aria-labelledby="heading" @cancel.prevent="emit('close')" @click.self="emit('close')">
    <div class="drawer-frame">
      <header class="drawer-header">
        <div><p class="drawer-kicker">项目任务</p><h2 :id="heading">{{ task?.title ?? '任务详情' }}</h2></div>
        <div class="drawer-actions">
          <button v-if="task" type="button" class="button secondary" @click="copyLink">复制任务链接</button>
          <button ref="closeButton" type="button" class="button secondary" @click="emit('close')">关闭任务</button>
        </div>
      </header>
      <p v-if="copied" role="status">{{ copied }}</p>
      <ProjectWorkFeedback v-model:retry-confirmed="retryConfirmed" :busy="busy" :error="error" :pending="!!command" :saved="!!receipt" @lookup="lookup" @retry="retry" @forget="forget" />
      <p v-if="notice" role="alert">{{ notice }}</p>
      <p v-if="(!editing || !taskDraft.ready.value) && (taskDraft.mediaError.value || taskDraft.error.value)" role="alert">{{ taskDraft.mediaError.value || taskDraft.error.value }}</p>
      <p v-if="(!completing || !noteDraft.ready.value) && (noteDraft.mediaError.value || noteDraft.error.value)" role="alert">{{ noteDraft.mediaError.value || noteDraft.error.value }}</p>
      <div v-if="failure" class="entry-confirm">
        <p role="alert">{{ workReadError(failure) }}</p>
        <button type="button" class="button secondary" @click="refresh(false)">重新读取任务</button>
      </div>
      <p v-else-if="!task" role="status">正在读取任务…</p>
      <template v-else>
        <div class="drawer-facts" :aria-busy="loading">
          <span>{{ taskStates[task.state] }}</span><span>{{ taskPriorities[task.priority] }}优先级</span>
          <span>{{ stages.find(stage => stage.stageId === task?.stageId)?.title ?? (task.stageId ? `原${stageLabel}` : '未分组') }}</span>
          <span v-if="task.deadline">截止：<time :datetime="task.deadline">{{ exactActivityTime(task.deadline) }}</time></span>
          <span v-else>无截止时间</span>
        </div>
        <ActivityTimeDisclosure :at="task.updatedAt" label="任务更新" />
        <p v-if="authority?.isCreator && !authority.isAssigned" class="drawer-kicker">你创建了此任务，但不是当前执行者。</p>
        <div class="drawer-actions">
          <label v-if="authority?.canChangeState && task.state !== 'COMPLETED'">改变任务状态
            <select aria-label="改变任务状态" :value="task.state" :disabled="disabled" @change="changeStatus">
              <option value="TODO">待办</option><option value="IN_PROGRESS">进行中</option><option value="BLOCKED">受阻</option>
            </select>
          </label>
          <button v-if="authority?.canComplete && !completing" type="button" class="button primary" :disabled="disabled" @click="transition('COMPLETED')">完成任务</button>
          <button v-if="authority?.canReopen" type="button" class="button secondary" :disabled="disabled" @click="transition('IN_PROGRESS')">重新打开任务</button>
          <label v-if="authority?.canEdit && !editing">快速调整优先级
            <select aria-label="快速调整优先级" :value="task.priority" :disabled="disabled" @change="changePriority"><option v-for="(label, key) in taskPriorities" :key="key" :value="key">{{ label }}</option></select>
          </label>
          <button v-if="authority?.canEdit && (!editing || !taskDraft.ready.value)" type="button" class="button secondary" :disabled="disabled" @click="beginEdit">编辑任务资料</button>
        </div>
        <form v-if="completing && authority?.canComplete && noteDraft.ready.value" class="entry-confirm" @submit.prevent="finish">
          <ProjectMediaCapacity :capacity="noteDraft.capacity.value" />
          <p>完成备注仅自动保存在此设备。确认完成后才同步到云端。</p>
          <ContentEditor v-model="note" label="完成备注（可选）" :disabled="disabled || !!noteDraft.conflict.value" :media-document="document('task-completion')" :local-images="noteDraft.images.value" :image-budget="noteDraft.budget.value ?? undefined" :reference-authoring="completionAuthoring" @images="noteDraft.images.value = $event" />
          <ContentDraftStatus :unsynced="noteDraft.unsynced.value" :writing="noteDraft.writing.value" :error="noteDraft.mediaError.value || noteDraft.error.value" :conflict="noteDraft.conflict.value" :labels="{ body: '完成备注' }" :disabled="disabled" @discard="noteDraft.discard" @review="noteDraft.refreshRemote" @resolve="noteDraft.resolve" />
          <div class="drawer-actions"><button class="button primary" :disabled="disabled || !!noteDraft.conflict.value">确认完成任务</button><button type="button" class="button secondary" :disabled="disabled" @click="discardCompletion">取消完成</button></div>
        </form>
        <section class="drawer-section">
          <h3>任务说明</h3>
          <ContentMarkdown v-if="task.description || data?.description?.markdown" :source="data?.description?.markdown ?? task.description ?? ''" :resources="data?.description?.resources" :media-document="document('task')" />
          <p v-else-if="task.descriptionReferences" role="status">当前无法读取任务说明。</p>
          <p v-else>暂无说明。</p>
          <ProjectWorkTaskForm v-if="editing && authority?.canEdit && taskDraft.ready.value" v-model:media-body="taskText" :initial="editing.initial" :latest="task" :stages="stages" :stage-label="stageLabel" :disabled="disabled" :stale="stale" :media-document="document('task')" :local-images="taskDraft.images.value" :image-budget="taskDraft.budget.value ?? undefined" :media-conflict="!!taskDraft.conflict.value" :reference-authoring="authoring" update @images="taskDraft.images.value = $event" @dirty="editDirty = $event" @save="saveEdit" @cancel="cancelEdit" @rebase="editing = { ...editing, tag: task.tag }">
            <template #draft>
              <ProjectMediaCapacity :capacity="taskDraft.capacity.value" />
              <p>任务说明仅自动保存在此设备。保存任务资料时才同步到云端。</p>
              <ContentDraftStatus :unsynced="taskDraft.unsynced.value" :writing="taskDraft.writing.value" :error="taskDraft.mediaError.value || taskDraft.error.value" :conflict="taskDraft.conflict.value" :labels="{ body: '任务说明' }" :disabled="disabled" @discard="taskDraft.discard" @review="taskDraft.refreshRemote" @resolve="taskDraft.resolve" />
            </template>
          </ProjectWorkTaskForm>
        </section>
        <section v-if="task.completedAt" class="drawer-section">
          <h3>完成记录</h3>
          <ActivityTimeDisclosure :at="task.completedAt" label="完成于" />
          <ContentMarkdown v-if="task.completionNote || data?.completion?.markdown" :source="data?.completion?.markdown ?? task.completionNote ?? ''" :resources="data?.completion?.resources" :media-document="document('task-completion')" />
          <p v-else-if="task.completionReferences" role="status">当前无法读取完成备注。</p>
        </section>
        <ResourceBacklinks :id="task.taskId" kind="task" :project-id="task.projectId" :revision="task.tag" />
        <ProjectWorkAssignments ref="assignments" class="drawer-section" :task="task" :login="login" :authority="authority" :disabled="disabled" @action="submit" />
        <ProjectWorkChecklist ref="checklist" class="drawer-section" :task="task" :authority="authority" :disabled="disabled" @action="submit" @dirty="checklistDirty = $event" />
        <ProjectWorkDependencies v-if="authority" ref="dependencies" class="drawer-section" :task="task" :login="login" :can-edit="authority.canManageDependencies" :disabled="disabled" @action="submit" @open="emit('open', $event)" />
        <div v-if="authority?.canDelete" class="drawer-section">
          <button type="button" class="button secondary remove-task" :disabled="disabled" @click="removeTask">永久删除此任务</button>
        </div>
      </template>
    </div>
  </dialog>
</template>

<style scoped>

.project-task-drawer {
  inset: 0 0 0 auto;
  margin: 0;
  width: min(42rem, 100%);
  max-width: 100%;
  height: 100dvh;
  max-height: 100%;
  padding: 0;
  border: 0;
  border-inline-start: 1px solid var(--color-border);
  color: inherit;
  background: var(--color-surface);
  overscroll-behavior: contain;
}
.project-task-drawer::backdrop { background: rgb(9 17 35 / 52%); }

.drawer-frame {
  display: grid;
  align-content: start;
  gap: 1rem;
  min-height: 100%;
  padding: 1.2rem;
  padding-bottom: max(1.2rem, env(safe-area-inset-bottom));
  overflow-wrap: anywhere;
}
.drawer-frame :is(h2, h3, p) { margin: 0; }

.drawer-header {
  display: flex;
  flex-wrap: wrap;
  align-items: start;
  justify-content: space-between;
  gap: .6rem;
}
.drawer-kicker { color: var(--color-muted); }

.drawer-actions, .drawer-facts {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .5rem;
}

.drawer-facts span {
  padding: .35rem .55rem;
  background: var(--color-soft);
  border-radius: .5rem;
}
.drawer-actions :is(.button, select), .remove-task { min-height: 44px; }

.drawer-actions select {
  padding: .35rem .5rem;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  color: inherit;
  background: var(--color-surface);
  font: inherit;
}

.drawer-section {
  display: grid;
  gap: .6rem;
  border-block-start: 1px solid var(--color-border);
  padding-block-start: .8rem;
}

.remove-task {
  justify-self: start;
  color: var(--color-danger, var(--color-text));
}

@media (width <= 700px) {
  .project-task-drawer {
    width: 100%;
    border: 0;
  }
  .drawer-frame { padding-inline: .8rem; }
}
</style>
