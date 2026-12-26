<script setup lang="ts">
import { ApiFailure } from '~/utils/api'
import { fetchProjectTaskGraph, graphStates, graphTaskId } from '~/utils/project-task-graph'
import type { GraphScope, GraphState } from '~/utils/project-task-graph'
import { graphOrder, graphRelations } from '~/utils/project-task-graph-layout'

const props = defineProps<{ projectId: string, focus: unknown, from?: 'archived' | 'discover' }>()
const initialTask = computed(() => graphTaskId(props.focus))
const taskList = computed(() => ({ path: `/projects/${props.projectId}`, query: { tab: 'tasks', from: props.from } }))
const scope = shallowRef<GraphScope>(initialTask.value ? { taskId: initialTask.value, neighbors: true } : null)
const stage = ref(initialTask.value ? 'focused' : '')
const pageVisible = ref(true)
const neighbors = ref(true)
const selected = ref<string | null>(null)
const isolate = ref<string | null>(null)
const search = ref('')
const state = ref<GraphState | ''>('')
const textView = ref(false)
const draftScope = computed<GraphScope>(() => {
  if (stage.value === 'focused' && initialTask.value) {
    return { taskId: initialTask.value, neighbors: neighbors.value }
  }
  return stage.value ? { stageId: stage.value, neighbors: neighbors.value } : null
})
function scopeKey(value: GraphScope) {
  if (!value) return ''
  return `${'taskId' in value ? `task:${value.taskId}` : `stage:${value.stageId}`}:${value.neighbors}`
}
const scopeChanged = computed(() => scopeKey(scope.value) !== scopeKey(draftScope.value))
const read = useProjectWorkRead(
  () => pageVisible.value ? `${props.projectId}:${scopeKey(scope.value)}` : null,
  (_, signal) => fetchProjectTaskGraph(props.projectId, scope.value, signal),
)
const view = read.data
const loading = computed(() => read.loading.value || (!view.value && !read.failure.value))
const failure = computed(() => {
  const error = read.failure.value
  if (!error) return ''
  return error instanceof ApiFailure && (error.status === 403 || error.status === 404)
    ? '项目或选定任务当前不可访问。只有符合资格的当前项目成员可以查看依赖图谱。'
    : '暂时无法确认当前依赖关系，请重试。'
})
watch(view, (answer) => {
  if (!answer) return
  const current = scope.value
  const id = current && 'taskId' in current ? current.taskId : selected.value
  selected.value = answer.graph?.nodes.some(node => node.taskId === id) ? id : null
})
function load(requested: GraphScope) {
  isolate.value = null
  if (scopeKey(requested) === scopeKey(scope.value)) void read.refresh(false)
  else scope.value = requested
}
function reset() {
  stage.value = initialTask.value ? 'focused' : ''
  selected.value = null
  neighbors.value = true
  search.value = ''
  state.value = ''
  load(draftScope.value)
}
function changeScope() {
  if (scopeChanged.value) {
    search.value = ''
    state.value = ''
  }
  load(draftScope.value)
}
function fullProject() {
  stage.value = ''
  changeScope()
}
function omitNeighbors() {
  if (!scope.value) return
  stage.value = 'stageId' in scope.value ? scope.value.stageId : 'focused'
  neighbors.value = false
  changeScope()
}
function visibility() { pageVisible.value = document.visibilityState === 'visible' }
onMounted(() => {
  visibility()
  document.addEventListener('visibilitychange', visibility)
})
onBeforeUnmount(() => document.removeEventListener('visibilitychange', visibility))
watch(initialTask, reset, { flush: 'sync' })

const groups = computed(() => new Map(view.value?.groups.map(group => [group.stageId, group.title])))
const groupLabel = computed(() => view.value?.projectType === 'LONG_TERM' ? '里程碑' : '阶段')
const scopeLabel = computed(() => {
  const current = scope.value
  if (!current) return '整个项目'
  const suffix = current.neighbors ? '及直接关联任务' : '内的任务'
  if ('taskId' in current) return current.neighbors ? '选定任务及直接关联任务' : '仅选定任务'
  const name = current.stageId === 'ungrouped' ? '未分组' : groups.value.get(current.stageId) ?? groupLabel.value
  return `${name}${suffix}`
})
const allNodes = computed(() => view.value?.graph ? graphOrder(view.value.graph.nodes, view.value.groups) : [])
const allRelations = computed(() => graphRelations(allNodes.value, view.value?.graph?.edges ?? []))
const visible = computed(() => {
  const needle = search.value.trim().toLocaleLowerCase()
  const connected = isolate.value ? allRelations.value.get(isolate.value) : undefined
  const isolatedIds = connected ? new Set([isolate.value, ...connected.prerequisites.map(node => node.taskId), ...connected.next.map(node => node.taskId)]) : null
  const nodes = allNodes.value.filter(node => (!state.value || node.state === state.value)
    && (!needle || node.title.toLocaleLowerCase().includes(needle)) && (!isolatedIds || isolatedIds.has(node.taskId)))
  const ids = new Set(nodes.map(node => node.taskId))
  const edges = view.value?.graph?.edges.filter(edge => ids.has(edge.taskId) && ids.has(edge.prerequisiteId)) ?? []
  return { nodes, edges }
})
const current = computed(() => visible.value.nodes.find(node => node.taskId === selected.value))
const relationships = computed(() => graphRelations(visible.value.nodes, visible.value.edges))
function taskLink(id: string) { return { ...taskList.value, query: { ...taskList.value.query, task: id } } }
function isolateCurrent() {
  if (!current.value) return
  isolate.value = current.value.taskId
  search.value = ''
  state.value = ''
}
</script>

<template>
  <WorkspaceCard :title="view?.projectName ?? '项目任务关系'" icon="cube" class="graph-card">
    <template #action><span v-if="view?.archived" class="graph-tag">已归档 · 只读</span></template>
    <div class="graph-surface" :aria-busy="loading">
      <div v-if="view" class="graph-controls">
        <form class="scope-form" aria-label="读取范围" @submit.prevent="changeScope">
          <label>{{ groupLabel }}范围
            <select v-model="stage">
              <option value="">整个项目</option>
              <option v-if="initialTask" value="focused">选定任务</option>
              <option v-for="group in view.groups" :key="group.stageId" :value="group.stageId">{{ group.title }}</option>
              <option value="ungrouped">未分组</option>
            </select>
          </label>
          <label v-if="stage" class="neighbor-option"><input v-model="neighbors" type="checkbox" /> 包含直接关联任务</label>
          <button class="button secondary" :disabled="loading">{{ scopeChanged ? '应用范围' : '刷新' }}</button>
        </form>
        <div v-if="!loading && allNodes.length" class="graph-filters" aria-label="筛选已读取的任务" role="group">
          <label>搜索任务标题 <input v-model="search" type="search" maxlength="120" placeholder="查找当前范围的任务" /></label>
          <label>任务状态
            <select v-model="state">
              <option value="">全部状态</option>
              <option v-for="(label, code) in graphStates" :key="code" :value="code">{{ label }}</option>
            </select>
          </label>
          <button class="button secondary" :aria-pressed="textView" @click="textView = !textView">{{ textView ? '切换到图谱' : '切换到关系列表' }}</button>
          <button v-if="isolate" class="button secondary" @click="isolate = null">取消聚焦</button>
        </div>
      </div>
      <p v-if="loading" class="graph-notice" role="status">正在读取当前依赖关系…</p>
      <div v-else-if="failure" class="graph-notice" role="alert">
        <p>{{ failure }}</p>
        <button class="button secondary" @click="load(scope)">重新读取</button>
        <button v-if="scope" class="button secondary" @click="fullProject">查看整个项目</button>
      </div>
      <template v-else-if="view">
        <p v-if="scopeChanged" class="scope-notice" role="status">范围尚未应用。当前显示：{{ scopeLabel }}。</p>
        <div v-if="scope || allNodes.length" class="view-context">
          <p v-if="scope">仅显示所选范围内的任务和关联，不代表项目中的全部关系。</p>
          <p v-if="allNodes.length" class="graph-count" aria-live="polite">显示 {{ visible.nodes.length }} / {{ allNodes.length }} 个已读取任务 · {{ visible.edges.length }} 条可见关联</p>
        </div>
        <div v-if="view.limitExceeded" class="graph-notice" role="status">
          <p>当前范围{{ view.limitExceeded === 'NODES' ? '超过 200 个任务' : '超过 800 条关联' }}，未显示不完整的图谱。请缩小范围，或从单个任务打开图谱。</p>
          <button v-if="scope?.neighbors" class="button secondary" @click="omitNeighbors">不包含直接关联任务</button>
          <NuxtLink :to="taskList" class="button secondary" no-prefetch>查看任务列表</NuxtLink>
        </div>
        <p v-else-if="!allNodes.length" class="graph-notice" role="status">此范围没有任务。</p>
        <template v-else>
          <p v-if="!visible.nodes.length" class="graph-notice" role="status">没有任务符合当前筛选条件。</p>
          <ul v-else-if="textView" class="graph-list" aria-label="任务依赖关系列表">
            <li v-for="node in visible.nodes" :key="node.taskId">
              <details>
                <summary><strong>{{ node.title }}</strong><span>{{ graphStates[node.state] }}</span></summary>
                <div class="list-details">
                  <NuxtLink :to="taskLink(node.taskId)" class="button secondary" no-prefetch>查看任务详情</NuxtLink>
                  <ProjectTaskGraphRelations :project-id="projectId" v-bind="relationships.get(node.taskId)!" />
                </div>
              </details>
            </li>
          </ul>
          <div v-show="visible.nodes.length > 0 && !textView" class="graph-columns">
            <ProjectTaskGraphCanvas :nodes="visible.nodes" :edges="visible.edges" :groups="groups" :selected="current?.taskId ?? null" @select="selected = $event" />
            <aside class="graph-inspector" aria-label="选定任务">
              <template v-if="current">
                <h3>{{ current.title }}</h3>
                <p>{{ graphStates[current.state] }} · {{ groups.get(current.stageId ?? '') ?? '未分组' }}</p>
                <div class="inspector-actions">
                  <NuxtLink :to="taskLink(current.taskId)" class="button primary" no-prefetch>查看任务详情</NuxtLink>
                  <button v-if="isolate !== current.taskId" class="button secondary" @click="isolateCurrent">聚焦直接关联</button>
                </div>
                <ProjectTaskGraphRelations :project-id="projectId" v-bind="relationships.get(current.taskId)!" />
              </template>
              <p v-else>选择一个任务，查看直接关联或打开完整详情。</p>
            </aside>
          </div>
        </template>
      </template>
    </div>
  </WorkspaceCard>
</template>

<style scoped>
.graph-surface {
  display: grid;
  min-width: 0;
  gap: 12px;
}

.graph-controls, .scope-form, .view-context, .graph-filters, .inspector-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
  min-width: 0;
}

.graph-card :deep(.card-heading) { margin-block-end: 12px; }
.graph-card :deep(.card-heading h2), .graph-inspector h3 { overflow-wrap: anywhere; }

.graph-tag {
  padding: 3px 9px;
  border-radius: 8px;
  background: var(--color-soft);
  color: var(--color-primary-hover);
  font-size: 0.875rem;
  overflow-wrap: anywhere;
}

:is(.scope-form, .graph-filters) label {
  display: grid;
  gap: 4px;
  min-width: 0;
  font-size: 0.875rem;
}

:is(.scope-form, .graph-filters) :is(button, input, select), :is(.inspector-actions, .graph-notice, .list-details) .button { min-height: 44px; }

:is(.scope-form, .graph-filters) :is(select, input[type="search"]) {
  max-width: min(280px, 100%);
  padding: 6px 8px;
  border: 1px solid var(--color-muted);
  border-radius: 8px;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
  font-size: 1rem;
}

.scope-form .neighbor-option {
  display: flex;
  align-items: center;
  min-height: 44px;
}

.scope-form input[type="checkbox"] {
  min-height: auto;
  width: 20px;
  height: 20px;
  accent-color: var(--color-primary);
}

.graph-controls, .scope-form, .graph-filters { align-items: end; }
.graph-controls { gap: 8px 20px; }

.graph-count, .view-context p, .graph-inspector > p {
  color: var(--color-muted);
  font-size: 0.875rem;
}

.scope-notice {
  color: var(--color-warning);
  font-size: 0.875rem;
}

.graph-notice, .graph-inspector {
  padding: 12px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  background: var(--color-background);
}

.graph-notice .button {
  margin-block-start: 8px;
  margin-inline-end: 8px;
}

.graph-columns {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(210px, 25%);
  align-items: start;
  gap: 12px;
}

.graph-inspector {
  display: grid;
  gap: 10px;
}

.graph-list {
  padding: 0;
  margin: 0;
  list-style: none;
}

.graph-list li + li { border-block-start: 1px solid var(--color-border); }

.graph-list summary {
  min-height: 44px;
  padding: 9px 4px;
  cursor: pointer;
  overflow-wrap: anywhere;
}

.graph-list summary span {
  margin-inline-start: 8px;
  color: var(--color-muted);
  font-size: 0.875rem;
}

.list-details {
  display: grid;
  gap: 6px;
  padding: 4px 8px 12px 20px;
}

.list-details .button { justify-self: start; }

@media (width <= 850px) { .graph-columns { grid-template-columns: minmax(0, 1fr); } }
</style>
