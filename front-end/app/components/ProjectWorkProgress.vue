<script setup lang="ts">
import type { LocationQuery } from 'vue-router'
import { fetchProgressAuthority, fetchProjectStageBody, fetchWorkProgress, workReadError, workReference } from '~/utils/project-work'
import { scopedReferenceAuthoring } from '~/utils/reference-authoring'
import type { WorkAction, WorkStage } from '~/utils/project-work'
import type { ProjectWorkDocument } from '~/utils/content-markdown'

const props = defineProps<{ projectId: string, principal: string | null }>()
const stageMarks = useContentDraftMarks(() => props.principal, 'stage')
const milestoneMarks = useContentDraftMarks(() => props.principal, 'milestone')
function hasDraft(id: string) {
  return (stageDocument(id).purpose === 'stage' ? stageMarks.value : milestoneMarks.value).has(`${props.projectId}:${id}`)
}
const route = useRoute()
const router = useRouter()
const detailsHeading = useId()
const allHeading = useId()
const allDialog = useTemplateRef('allDialog')
const deletionDialog = useTemplateRef('deletionDialog')
const deletionHeading = useId()
const stageNav = useTemplateRef('stageNav')
const allButton = useTemplateRef('allButton')
const deleteButton = useTemplateRef('deleteButton')
const deletingId = ref<string | null>(null)
const discardSummary = ref(false)
const removedPrimary = ref(false)
const reviewStageId = ref<string | null>(null)
const compact = ref(false)
const start = ref(0)
const edit = shallowRef<{ stage: WorkStage | null, title: string, description: string, tag: string } | null>(null)
const modeTag = ref('')
let jumping = false
const title = ref('')
const description = ref('')
const modeDraft = ref<'AUTOMATIC' | 'MANUAL' | null>(null)
const percent = ref<number | ''>('')
const queryStage = computed(() => progressReference(route.query))
const originQuery = computed(() => route.query.from === 'archived' || route.query.from === 'discover' ? { from: route.query.from } : {})

const { data, failure, loading, login, refresh } = useProjectWorkRead(() => workReference(props.projectId), async (projectId, signal) => {
  const [progress, authority] = await Promise.all([
    fetchWorkProgress(projectId, signal),
    fetchProgressAuthority(projectId, signal),
  ])
  return { progress, authority }
})
const progress = computed(() => data.value?.progress)
const authority = computed(() => data.value?.authority)
const stageName = computed(() => progress.value?.projectType === 'ENGINEERING' ? '阶段' : '里程碑')
function progressReference(query: LocationQuery) {
  if (progress.value?.projectType === 'LONG_TERM') {
    return query.milestone === undefined ? workReference(query.stage)
      : query.stage === undefined ? workReference(query.milestone) : null
  }
  return query.milestone === undefined ? workReference(query.stage) : null
}
function stageDocument(id: string): ProjectWorkDocument {
  return { projectId: props.projectId, documentId: id, purpose: progress.value?.projectType === 'ENGINEERING' ? 'stage' : 'milestone' }
}
const stageDraft = useProjectDocumentDraft(description, async owner => {
  const current = await fetchWorkProgress(owner.projectId)
  const stage = current.stages.find(row => row.stageId === owner.documentId)
  if (!stage) return null
  const source = stage.referenceContent ? (await fetchProjectStageBody(current, owner.documentId, true)).markdown : stage.description
  return { version: current.tag, body: source ?? '', title: stage.title }
}, title)
const primary = computed(() => progress.value?.stages.find(stage => stage.primary))
const selected = computed(() => progress.value?.stages.find(stage => stage.stageId === queryStage.value) ?? primary.value ?? progress.value?.stages[0])
const deleting = computed(() => progress.value?.stages.find(stage => stage.stageId === deletingId.value))
const deletionSuccessor = computed(() => deleting.value?.primary && progress.value?.projectType === 'ENGINEERING'
  ? progress.value.stages.find(stage => stage.stageId !== deletingId.value) : undefined)
const stageAuthoring = computed(() => edit.value ? scopedReferenceAuthoring({ kind: 'stage', projectId: props.projectId, id: edit.value.stage?.stageId }) : undefined)
const stageBody = shallowRef<Awaited<ReturnType<typeof fetchProjectStageBody>>>()
const stageBodyPending = ref(false)
watch([() => progress.value?.tag, () => selected.value?.stageId, login], async (_, __, cleanup) => {
  stageBody.value = undefined
  stageBodyPending.value = false
  if (!progress.value || !selected.value?.referenceContent || !login.value) return
  const abort = new AbortController()
  cleanup(() => abort.abort())
  stageBodyPending.value = true
  try {
    const response = await fetchProjectStageBody(progress.value, selected.value.stageId, false, abort.signal)
    if (!abort.signal.aborted) stageBody.value = response
  } catch {
    // A failed body read must not restore stale or canonical authoring text.
  } finally {
    if (!abort.signal.aborted) stageBodyPending.value = false
  }
}, { flush: 'sync' })
const width = computed(() => compact.value ? 3 : 6)
const end = computed(() => Math.max(0, (progress.value?.stages.length ?? 0) - width.value))
const visible = computed(() => progress.value?.stages.slice(start.value, start.value + width.value) ?? [])
const tabStop = computed(() => visible.value.find(stage => stage === selected.value)?.stageId ?? visible.value[0]?.stageId)
const readOnly = computed(() => !login.value || loading.value)
const modeChanged = computed(() => modeDraft.value !== null && (modeDraft.value !== progress.value?.mode
  || (modeDraft.value === 'MANUAL' && percent.value !== (progress.value?.manualPercent ?? ''))))

const { run, busy, error, command, receipt, retryConfirmed, retry, lookup, forget } = useProjectWorkCommand((result, action) => {
  if (action.kind === 'stageEdit') void stageDraft.accepted(action.description ?? '')
  if (action.kind === 'stageEdit' || action.kind === 'stageCreate') edit.value = null
  if (action.kind === 'mode') modeDraft.value = null
  if (action.kind === 'stageMark') reviewStageId.value = null
  const deletedPrimary = action.kind === 'stageDelete' && !!progress.value?.stages.some(stage => stage.primary && stage.stageId === action.stageId)
  if (action.kind === 'stagePrimary' || action.kind === 'stageDelete') removedPrimary.value = false
  void (async () => {
    await nextTick()
    if (action.kind === 'stageCreate') await choose(result.targetId)
    if (action.kind === 'stageDelete' && queryStage.value === action.stageId) {
      const query = { ...route.query }; delete query.stage; delete query.milestone
      await router.replace({ query })
    }
    await refresh()
    if (deletedPrimary && progress.value) removedPrimary.value = true
  })()
}, () => {
  stageDraft.finishSubmission()
  if (edit.value?.stage) void stageDraft.refreshRemote()
  void refresh()
})
const disabled = computed(() => readOnly.value || busy.value || !!command.value || stageDraft.staging.value)
const dirty = computed(() => !!command.value || busy.value || stageDraft.staging.value || modeChanged.value
  || (!!edit.value && !edit.value.stage && (edit.value.title !== title.value || edit.value.description !== description.value)))
const confirmLeave = useProjectWorkDraftGuard(() => dirty.value, (to, from) => to.path === from.path
  && to.query.tab === from.query.tab && progressReference(to.query) === progressReference(from.query))

watch([selected, width, end], () => showSelection(), { immediate: true })
watch(() => selected.value?.stageId, id => {
  reviewStageId.value = null
  if (edit.value?.stage && edit.value.stage.stageId !== id) {
    edit.value = null
    stageDraft.reset()
  }
})
watch(() => progress.value?.tag, () => { discardSummary.value = false })
function showSelection() {
  const index = selected.value?.position ?? 0
  if (index < start.value || index >= start.value + width.value) start.value = Math.min(end.value, Math.max(0, index - Math.floor(width.value / 2)))
  else start.value = Math.min(end.value, start.value)
}
let mobile: MediaQueryList | undefined
function handleViewport() { compact.value = mobile?.matches ?? false }
onMounted(() => {
  mobile = window.matchMedia('(max-width: 700px)')
  handleViewport()
  mobile.addEventListener('change', handleViewport)
})
onBeforeUnmount(() => mobile?.removeEventListener('change', handleViewport))
let touchStart: { id: number, x: number, y: number } | null = null
let lastSwipe = -Infinity
function slide(by: number) {
  start.value = Math.min(end.value, Math.max(0, start.value + by))
}
function startSwipe(event: TouchEvent) {
  const touch = event.touches.length === 1 ? event.touches.item(0) : null
  touchStart = touch ? { id: touch.identifier, x: touch.clientX, y: touch.clientY } : null
  lastSwipe = -Infinity
}
function stopSwipe(event: TouchEvent) {
  const origin = touchStart
  touchStart = null
  const touch = event.changedTouches.length === 1 ? event.changedTouches.item(0) : null
  if (!origin || !touch || origin.id !== touch.identifier || event.touches.length) return
  const x = touch.clientX - origin.x
  if (Math.abs(x) < 42 || Math.abs(x) < Math.abs(touch.clientY - origin.y) * 1.5) return
  lastSwipe = event.timeStamp
  slide(x < 0 ? 1 : -1)
}
function selectStage(event: MouseEvent, stage: WorkStage) {
  if (event instanceof PointerEvent && event.pointerType === 'touch' && event.timeStamp - lastSwipe < 450) return
  void choose(stage.stageId)
}

async function focusStage(stageId: string) {
  await nextTick()
  stageNav.value?.querySelector<HTMLButtonElement>(`[data-stage="${stageId}"]`)?.focus()
}
async function choose(stageId: string, focus = false) {
  if (queryStage.value !== stageId && selected.value?.stageId !== stageId) {
    if (busy.value || stageDraft.staging.value) return
    const query = { ...route.query }
    delete query.stage; delete query.milestone
    query[progress.value?.projectType === 'LONG_TERM' ? 'milestone' : 'stage'] = stageId
    const failed = await router.replace({ query })
    if (failed) {
      if (focus) await focusStage(selected.value?.stageId ?? stageId)
      return
    }
    edit.value = null
    stageDraft.reset()
    modeDraft.value = null
  }
  if (focus) { showSelection(); await focusStage(stageId) }
}
function stagesKey(event: KeyboardEvent, stage: WorkStage) {
  const stages = progress.value?.stages
  if (!stages) return
  let position: number
  switch (event.key) {
    case 'ArrowLeft': position = stage.position - 1; break
    case 'ArrowRight': position = stage.position + 1; break
    case 'Home': position = 0; break
    case 'End': position = stages.length - 1; break
    default: return
  }
  event.preventDefault()
  const destination = stages[Math.max(0, Math.min(position, stages.length - 1))]
  if (destination) void choose(destination.stageId, true)
}
async function jump(stage: WorkStage) {
  jumping = true
  allDialog.value?.close()
  await choose(stage.stageId, true)
}
function dialogClosed() {
  if (!jumping) allButton.value?.focus()
  jumping = false
}
function openDialog() {
  allDialog.value?.showModal()
  allDialog.value?.querySelector<HTMLButtonElement>('[aria-current="true"]')?.focus()
}
async function openEdit(stage: WorkStage | null) {
  if (!progress.value || !authority.value?.canManageStages || !confirmLeave()) return
  if (edit.value?.stage && !await stageDraft.close()) return
  edit.value = null
  const project = props.projectId
  if (stage && !await stageDraft.start(stageDocument(stage.stageId))) return
  if (!progress.value || !authority.value?.canManageStages || project !== props.projectId || (stage && selected.value?.stageId !== stage.stageId)) {
    stageDraft.reset()
    return
  }
  if (!stage) { title.value = ''; description.value = '' }
  edit.value = { stage, title: stage?.title ?? '', description: stage?.description ?? '', tag: progress.value.tag }
  modeDraft.value = null
}
async function closeEdit() {
  if (!confirmLeave()) return
  if (edit.value?.stage && !await stageDraft.close()) return
  edit.value = null
}
function submit(action: WorkAction) {
  if (progress.value && !disabled.value) run(progress.value, login.value, action)
}
function rebaseStage() {
  const current = progress.value
  const draft = edit.value
  if (!current || !draft) return
  const stage = draft.stage && current.stages.find(row => row.stageId === draft.stage?.stageId)
  if (draft.stage && !stage) return
  const next = { stage: stage || null, title: stage?.title ?? '', description: stage?.description ?? '', tag: current.tag }
  if (title.value === draft.title) title.value = next.title
  if (!draft.stage && description.value === draft.description) description.value = next.description
  edit.value = next
}
async function saveStage() {
  const current = edit.value, source = progress.value
  if (!current || !source || current.tag !== source.tag || disabled.value
    || (current.stage && current.stage.stageId !== selected.value?.stageId)) return
  if (!current.stage) { submit({ kind: 'stageCreate', title: title.value, description: description.value }); return }
  const markdown = await stageDraft.prepare(source.tag)
  if (markdown === undefined) return
  if (edit.value !== current || selected.value?.stageId !== current.stage.stageId
    || progress.value?.tag !== source.tag || !authority.value?.canManageStages || disabled.value) {
    stageDraft.finishSubmission()
    return
  }
  if (!run(source, login.value, { kind: 'stageEdit', stageId: current.stage.stageId, title: title.value, description: markdown || null })) stageDraft.finishSubmission()
}
async function openDeletion(stage: WorkStage) {
  if (stage.tasks.total || disabled.value || !confirmLeave()) return
  deletingId.value = stage.stageId
  discardSummary.value = false
  await nextTick()
  deletionDialog.value?.showModal()
}
function deletionClosed() {
  deletingId.value = null
  discardSummary.value = false
  if (!allDialog.value?.open) deleteButton.value?.focus()
}
function reselectPrimary() {
  deletionDialog.value?.close()
  openDialog()
}
async function deleteStage() {
  const stage = deleting.value
  if (!stage || stage.tasks.total || disabled.value || (stage.description && !discardSummary.value) || !authority.value?.canManageStages) return
  if (edit.value?.stage) {
    const tag = progress.value?.tag
    if (!await stageDraft.close() || tag !== progress.value?.tag || deleting.value !== stage || disabled.value || !authority.value?.canManageStages) return
  }
  edit.value = null
  modeDraft.value = null
  reviewStageId.value = null
  deletionDialog.value?.close()
  submit({ kind: 'stageDelete', stageId: stage.stageId })
}
async function changeMode() {
  if (!progress.value || !confirmLeave()) return
  if (edit.value?.stage && !await stageDraft.close()) return
  if (!progress.value || !authority.value?.canManageStages) return
  edit.value = null
  modeDraft.value = progress.value.mode
  modeTag.value = progress.value.tag
  percent.value = progress.value.manualPercent ?? ''
}
function saveMode() {
  if (modeDraft.value === null || modeTag.value !== progress.value?.tag) return
  submit({ kind: 'mode', manual: modeDraft.value === 'MANUAL', percent: modeDraft.value === 'MANUAL' && percent.value !== '' ? percent.value : null })
}
</script>

<template>
  <section class="progress-work" :aria-busy="loading">
    <div v-if="failure" class="entry-confirm">
      <p role="alert">{{ workReadError(failure) }}</p>
      <button type="button" class="button secondary" @click="refresh(false)">重新读取进度</button>
    </div>
    <p v-else-if="!progress" role="status">正在读取项目进度…</p>
    <template v-else>
      <header class="progress-header">
        <div><p class="section-kicker">{{ progress.projectType === 'ENGINEERING' ? '工程型项目' : '长期型项目' }}</p><h2>{{ stageName }}进度</h2></div>
        <div class="progress-actions">
          <button v-if="primary" type="button" class="button secondary" @click="choose(primary.stageId, true)">返回主要{{ stageName }}</button>
          <button v-if="progress.stages.length" ref="allButton" type="button" class="button secondary" aria-haspopup="dialog" @click="openDialog">全部{{ stageName }}（{{ progress.stages.length }}）</button>
          <button v-if="authority?.canManageStages" type="button" class="button primary" :disabled="disabled || progress.stages.length >= 100" @click="openEdit(null)">新增{{ stageName }}</button>
        </div>
      </header>
      <div v-if="visible.length" class="stage-window">
        <div class="progress-actions stage-paging">
          <button type="button" class="button secondary" :aria-label="`显示前一个${stageName}位置`" :disabled="start === 0" @click="slide(-1)">←</button>
          <span aria-live="polite">{{ start + 1 }}–{{ start + visible.length }} / {{ progress.stages.length }}</span>
          <button type="button" class="button secondary" :aria-label="`显示后一个${stageName}位置`" :disabled="start === end" @click="slide(1)">→</button>
        </div>
        <div ref="stageNav" class="stage-cards" :class="{ 'is-compact': compact }" role="group" :aria-label="`选择${stageName}`" @touchstart.passive="startSwipe" @touchend.passive="stopSwipe" @touchcancel.passive="touchStart = null">
          <button v-for="stage in visible" :key="stage.stageId" type="button" :data-stage="stage.stageId" :tabindex="stage.stageId === tabStop ? 0 : -1" :aria-current="stage === selected ? 'true' : undefined" :aria-controls="detailsHeading" @click="selectStage($event, stage)" @keydown="stagesKey($event, stage)">
            <span class="stage-caption">{{ String(stage.position + 1).padStart(2, '0') }} <span v-if="stage.primary">· 主要</span></span>
            <strong>{{ stage.title }}</strong>
            <span class="stage-caption">{{ stage.completedAt ? '已标完成' : '未标完成' }}</span>
          </button>
        </div>
      </div>
      <p v-else>尚未添加{{ stageName }}。{{ progress.projectType === 'LONG_TERM' ? '添加里程碑来记录关键成果。' : '添加阶段来组织工程任务。' }}</p>
      <div v-if="removedPrimary && !loading && !failure" class="primary-reselection">
        <p role="status">{{ primary ? `当前主要${stageName}：${primary.title}。` : `当前没有主要${stageName}。` }}</p>
        <button v-if="authority?.canManageStages && progress.stages.length" type="button" class="button secondary" @click="openDialog">重新选择主要{{ stageName }}</button>
      </div>
      <div class="progress-columns">
        <article v-if="selected" :aria-labelledby="detailsHeading" class="progress-detail">
          <header>
            <p class="section-kicker">{{ stageName }} {{ selected.position + 1 }}<span v-if="selected.primary"> · 主要{{ stageName }}</span></p>
            <h3 :id="detailsHeading">{{ selected.title }}</h3>
            <span v-if="hasDraft(selected.stageId)" class="status-tag">未同步云端</span>
          </header>
          <ContentMarkdown
            v-if="selected.description !== null || stageBody?.markdown" :source="stageBody?.markdown ?? selected.description ?? ''"
            :resources="stageBody?.resources" :media-document="stageDocument(selected.stageId)" />
          <p v-else-if="selected.referenceContent" role="status">{{ stageBodyPending ? '正在读取说明…' : '当前无法读取说明。' }}</p>
          <p v-else class="quiet">没有{{ stageName }}说明。</p>
          <ResourceBacklinks
            :id="selected.stageId" :kind="progress.projectType === 'ENGINEERING' ? 'stage' : 'milestone'"
            :project-id="projectId" :revision="progress.tag" />
          <ProjectWorkCounts :label="`${stageName}任务进度`" v-bind="selected.tasks" />
          <p class="quiet">{{ selected.completedAt ? '此项已明确标为完成。' : '此项尚未标为完成。' }}任务进度不会自动变更此状态。</p>
          <NuxtLink v-if="authority?.canReadTasks" class="text-link" :to="{ path: route.path, query: { ...originQuery, tab: 'tasks', stage: selected.stageId } }">查看该{{ stageName }}的任务 →</NuxtLink>
          <template v-if="authority?.canManageStages">
            <div class="progress-actions" :aria-label="`管理${stageName}`">
              <button type="button" class="button secondary" :disabled="disabled" @click="openEdit(selected)">编辑</button>
              <button type="button" class="button secondary" :disabled="disabled || selected.position === 0" @click="submit({ kind: 'stageMove', stageId: selected.stageId, position: selected.position - 1 })">向前移动</button>
              <button type="button" class="button secondary" :disabled="disabled || selected.position + 1 >= progress.stages.length" @click="submit({ kind: 'stageMove', stageId: selected.stageId, position: selected.position + 1 })">向后移动</button>
              <button v-if="!selected.primary || progress.projectType === 'LONG_TERM'" type="button" class="button secondary" :disabled="disabled" @click="submit({ kind: 'stagePrimary', stageId: selected.stageId, primary: !selected.primary })">{{ selected.primary ? '取消主要里程碑' : `设为主要${stageName}` }}</button>
              <button v-if="selected.completedAt" type="button" class="button secondary" :disabled="disabled" @click="submit({ kind: 'stageReopen', stageId: selected.stageId })">重新打开</button>
              <button v-else type="button" class="button secondary" :disabled="disabled" :aria-expanded="reviewStageId === selected.stageId" @click="reviewStageId = selected.stageId">标为完成</button>
              <button ref="deleteButton" type="button" class="button secondary" aria-haspopup="dialog" :disabled="disabled || selected.tasks.total > 0" @click="openDeletion(selected)">删除{{ stageName }}</button>
            </div>
            <p v-if="selected.tasks.total" class="quiet">此{{ stageName }}仍关联 {{ selected.tasks.total }} 项任务（含已完成任务），须先移走任务才能删除。</p>
            <div v-if="reviewStageId === selected.stageId && !selected.completedAt" class="entry-confirm">
              <ProjectWorkCompletionReview :project-id="projectId" :scope="{ kind: 'STAGE', stageId: selected.stageId, stageLabel: stageName, total: selected.tasks.total, completed: selected.tasks.completed, canReadTasks: authority.canReadTasks }" />
              <div class="progress-actions">
                <button type="button" class="button primary" :disabled="disabled" @click="submit({ kind: 'stageMark', stageId: selected.stageId })">确认标为完成</button>
                <button type="button" class="button secondary" :disabled="busy || !!command" @click="reviewStageId = null">取消完成</button>
              </div>
            </div>
          </template>
        </article>
        <aside class="progress-summary" aria-label="项目进度概览">
          <template v-if="progress.engineeringTasks">
            <p class="section-kicker">工程概览</p>
            <ProjectWorkCounts label="项目总体进度" :total="progress.engineeringTasks.total" :completed="progress.engineeringTasks.completed" :percent="progress.overallPercent" />
            <p class="quiet">{{ progress.mode === 'AUTOMATIC' ? '自动：计入所有任务，包括未分阶段的任务。' : '手动：按明确填写的百分比显示。' }}</p>
            <button v-if="authority?.canChangeMode && modeDraft === null" type="button" class="button secondary" :disabled="disabled" @click="changeMode">调整进度模式</button>
            <form v-if="authority?.canChangeMode && modeDraft !== null" class="entry-confirm" @submit.prevent="saveMode">
              <label>进度模式 <select v-model="modeDraft" :disabled="disabled"><option value="AUTOMATIC">自动</option><option value="MANUAL">手动</option></select></label>
              <label v-if="modeDraft === 'MANUAL'">手动百分比 <input v-model.number="percent" type="number" min="0" max="100" step="1" required :disabled="disabled" /></label>
              <p v-if="modeTag !== progress.tag" role="alert">项目进度已更新。请对照当前进度确认草稿。</p>
              <div class="progress-actions">
                <button v-if="modeTag !== progress.tag" type="button" class="button secondary" :disabled="disabled" @click="modeTag = progress.tag">保留草稿并使用当前版本</button>
                <button class="button primary" :disabled="disabled || !modeChanged || modeTag !== progress.tag">保存进度模式</button>
                <button type="button" class="button secondary" :disabled="busy || !!command" @click="modeDraft = null">取消</button>
              </div>
            </form>
          </template>
          <template v-else>
            <p class="section-kicker">长期项目概览</p>
            <p>长期项目通过里程碑记录工作，不设项目总体百分比。</p>
          </template>
          <ActivityTimeDisclosure v-if="progress.lastActivity" class="quiet" :at="progress.lastActivity" label="最近任务活动" />
        </aside>
      </div>
      <p v-if="(!edit || !stageDraft.ready.value) && (stageDraft.mediaError.value || stageDraft.error.value)" role="alert">{{ stageDraft.mediaError.value || stageDraft.error.value }}</p>
      <form v-if="edit && authority?.canManageStages && (!edit.stage || edit.stage.stageId === selected?.stageId && stageDraft.ready.value)" class="entry-confirm stage-editor" @submit.prevent="saveStage">
        <h3>{{ edit.stage ? '编辑' : '新增' }}{{ stageName }}</h3>
        <div v-if="edit.tag !== progress.tag" role="alert">
          <p>项目进度已更新。草稿未丢失，请对照当前{{ stageName }}说明。</p>
          <button v-if="!edit.stage || progress.stages.some(stage => stage.stageId === edit?.stage?.stageId)" type="button" class="button secondary" :disabled="disabled" @click="rebaseStage">保留草稿并使用当前版本</button>
        </div>
        <label>{{ stageName }}名称 <input v-model="title" required :disabled="disabled || !!stageDraft.conflict.value" /></label>
        <ContentEditor
          v-model="description" :label="`${stageName}说明（可选）`" :disabled="disabled || !!stageDraft.conflict.value" :media-document="edit.stage ? stageDocument(edit.stage.stageId) : undefined"
          :local-images="edit.stage ? stageDraft.images.value : undefined" :image-budget="stageDraft.budget.value ?? undefined" :reference-authoring="stageAuthoring" @images="stageDraft.images.value = $event" />
        <template v-if="edit.stage">
          <ProjectMediaCapacity :capacity="stageDraft.capacity.value" />
          <p>{{ stageName }}名称和说明仅自动保存在此设备。手动保存时才同步到云端。</p>
          <ContentDraftStatus :unsynced="stageDraft.unsynced.value" :writing="stageDraft.writing.value" :error="stageDraft.mediaError.value || stageDraft.error.value" :conflict="stageDraft.conflict.value" :labels="{ title: `${stageName}名称`, body: `${stageName}说明` }" :disabled="disabled" @discard="stageDraft.discard" @review="stageDraft.refreshRemote" @resolve="stageDraft.resolve" />
        </template>
        <div class="progress-actions">
          <button class="button primary" :disabled="disabled || !!stageDraft.conflict.value || !title.trim() || edit.tag !== progress.tag">保存{{ stageName }}</button>
          <button type="button" class="button secondary" :disabled="busy || !!command" @click="closeEdit">取消</button>
        </div>
      </form>
      <ProjectWorkFeedback v-model:retry-confirmed="retryConfirmed" :busy="busy" :error="error" :pending="!!command" :saved="!!receipt" @lookup="lookup" @retry="retry" @forget="forget" />
      <dialog ref="allDialog" class="stage-dialog" :aria-labelledby="allHeading" @close="dialogClosed">
        <header class="progress-header"><h2 :id="allHeading">全部{{ stageName }}</h2><button type="button" class="button secondary" @click="allDialog?.close()">关闭</button></header>
        <ol>
          <li v-for="stage in progress.stages" :key="stage.stageId">
            <button type="button" :aria-current="stage === selected ? 'true' : undefined" @click="jump(stage)">
              <strong>{{ stage.title }}</strong>
              <span class="quiet">{{ stage.primary ? '主要 · ' : '' }}{{ stage.completedAt ? '已标完成' : '未标完成' }}</span>
              <span>任务 {{ stage.tasks.completed }} / {{ stage.tasks.total }} 已完成<span v-if="stage.tasks.percent !== null"> · {{ stage.tasks.percent }}%</span></span>
            </button>
          </li>
        </ol>
      </dialog>
      <dialog ref="deletionDialog" class="stage-dialog" :aria-labelledby="deletionHeading" @close="deletionClosed">
        <template v-if="deleting">
          <h2 :id="deletionHeading">删除{{ stageName }}「{{ deleting.title }}」</h2>
          <p>此操作不可撤销。</p>
          <template v-if="deleting.primary">
            <p v-if="deletionSuccessor">删除后，按当前顺序将「{{ deletionSuccessor.title }}」设为主要{{ stageName }}。</p>
            <p v-else>删除后没有主要{{ stageName }}，不会自动补选。</p>
            <p v-if="progress.stages.length > 1">如需指定其他主要{{ stageName }}，请先返回选择，再单独设为主要。</p>
            <p v-else>当前没有其他{{ stageName }}可改设为主要。</p>
          </template>
          <label v-if="deleting.description" class="checkbox-label summary-discard">
            <input v-model="discardSummary" type="checkbox" /> 我确认一并永久删除此{{ stageName }}的说明。
          </label>
          <div class="progress-actions">
            <button type="button" class="button secondary" @click="deletionDialog?.close()">取消删除</button>
            <button v-if="deleting.primary && progress.stages.length > 1" type="button" class="button secondary" @click="reselectPrimary">先选择主要{{ stageName }}</button>
            <button type="button" class="button secondary" :disabled="disabled || !authority?.canManageStages || deleting.tasks.total > 0 || (!!deleting.description && !discardSummary)" @click="deleteStage">确认永久删除</button>
          </div>
          <p v-if="deleting.tasks.total" role="alert">当前仍有任务关联，不能删除。</p>
        </template>
      </dialog>
    </template>
  </section>
</template>

<style scoped>

.progress-work, .progress-detail, .progress-summary, .stage-window {
  display: grid;
  gap: 1rem;
  min-width: 0;
}
.progress-work :is(h2, h3, p) { margin: 0; }

.progress-header, .progress-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .5rem;
}
.progress-header { justify-content: space-between; }
.progress-actions .button, .stage-dialog .button { min-height: 44px; }

.progress-columns {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 1fr);
  align-items: start;
  gap: 1rem;
}

.progress-detail, .progress-summary {
  background: var(--color-soft);
  border: 1px solid var(--color-border);
  border-radius: 14px;
  padding: 1rem;
  overflow-wrap: anywhere;
}
.progress-summary { grid-column: 2; }
.section-kicker, .quiet, .stage-caption { color: var(--color-muted); }

.section-kicker {
  font-size: .875rem;
  font-weight: 650;
}

.stage-paging {
  justify-content: flex-end;
  font-variant-numeric: tabular-nums;
}

.stage-cards {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: .5rem;
  touch-action: pan-y pinch-zoom;
}
.stage-cards.is-compact { grid-template-columns: repeat(3, minmax(0, 1fr)); }

.stage-cards button, .stage-dialog li button {
  display: grid;
  align-content: start;
  text-align: start;
  min-width: 0;
  min-height: 44px;
  overflow-wrap: anywhere;
  padding: .7rem;
  gap: .3rem;
  border: 1px solid var(--color-border);
  border-radius: .6rem;
  background: var(--color-surface);
  color: inherit;
  font: inherit;
  cursor: pointer;
}

.stage-cards button[aria-current='true'], .stage-dialog button[aria-current='true'] {
  border-color: var(--color-primary);
  box-shadow: inset 0 0 0 1px var(--color-primary);
  background: var(--color-soft);
}
.stage-caption { font-size: .8rem; }
.stage-editor { margin: 0; }

.stage-dialog {
  width: min(34rem, calc(100% - 2rem));
  max-height: min(75dvh, 40rem);
  border: 1px solid var(--color-border);
  background: var(--color-surface);
  color: inherit;
  border-radius: .9rem;
  padding: 1rem;
}
.stage-dialog::backdrop { background: rgb(9 17 35 / 60%); }
.stage-dialog > :not(:first-child) { margin-block-start: .65rem; }
.summary-discard { min-height: 44px; }
.primary-reselection p { margin-block-end: .4rem; }
.primary-reselection .button { min-height: 44px; }

.stage-dialog ol {
  margin: 1rem 0 0;
  padding-inline-start: 2rem;
}
.stage-dialog li + li { margin-top: .45rem; }
.stage-dialog li button { width: 100%; }

@media (width <= 700px) {
  .progress-columns { grid-template-columns: minmax(0, 1fr); }
  .progress-summary { grid-column: auto; }
  .stage-cards button { padding: .5rem; }
}
</style>
