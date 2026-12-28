<script setup lang="ts">
import { fetchProjectWorkList, fetchTaskEdges, taskStates, workReadError } from '~/utils/project-work'
import type { WorkAction, WorkTask } from '~/utils/project-work'
import { lastPage } from '~/utils/numbered-page'

const props = defineProps<{ task: WorkTask, login: string | null, canEdit: boolean, disabled: boolean }>()
const emit = defineEmits<{ action: [WorkAction], open: [string] }>()
const showing = ref(false)
const direction = ref<'PREREQUISITES' | 'NEXT'>('PREREQUISITES')
const page = ref(1)
const adding = ref(false)
const title = ref('')
const query = ref('')
const candidatePage = ref(1)

const edges = useListQuery((signal) => {
  if (!showing.value || !props.login) return
  return fetchTaskEdges(props.task.projectId, props.task.taskId, direction.value, page.value, signal)
}, () => props.login)
const edgeState = edges.state
const edgeData = computed(() => edgeState.value.status === 'idle' ? undefined : edgeState.value.data)
watch(() => edgeState.value.status === 'ready' ? edgeData.value?.total : undefined, (total) => {
  if (total !== undefined && page.value > lastPage(total, 20)) page.value = lastPage(total, 20)
})
const candidates = useListQuery((signal) => {
  if (!adding.value || !props.canEdit || !props.login || !query.value) return
  const projectId = props.task.projectId
  const filters = { page: candidatePage.value, limit: 20, q: query.value, sort: 'PRIORITY', state: '', priority: '', due: 'ANY' } as const
  return Promise.resolve().then(() => fetchProjectWorkList(projectId, filters, null, signal))
}, () => props.login)
const candidateState = candidates.state
const candidateData = computed(() => candidateState.value.status === 'idle' ? undefined : candidateState.value.data)
const compatible = computed(() => candidateData.value?.items.filter(row => row.taskId !== props.task.taskId && !props.task.dependencies.includes(row.taskId)) ?? [])
function search() {
  if (candidatePage.value === 1 && query.value === title.value) candidates.refresh()
  candidatePage.value = 1
  query.value = title.value
}
function updated() {
  adding.value = false
  query.value = ''
  title.value = ''
  if (showing.value) edges.refresh()
}
defineExpose({ updated })
</script>

<template>
  <details class="task-dependencies" @toggle="showing = ($event.target as HTMLDetailsElement).open">
    <summary>任务关联</summary>
    <p>依赖仅作参考，不会阻止任务状态变更。</p>
    <label>查看方向
      <select v-model="direction" @change="page = 1"><option value="PREREQUISITES">前置任务</option><option value="NEXT">后续任务</option></select>
    </label>
    <ListState :loading="edgeState.status === 'loading'" :error="edgeState.status === 'error' ? workReadError(edgeState.error) : undefined" :empty="edgeState.status === 'ready' && !edgeData?.items.length" empty-message="此方向没有任务关联。" @retry="edges.refresh" />
    <ul v-if="edgeData?.items.length">
      <li v-for="item in edgeData.items" :key="item.taskId">
        <button class="button secondary" type="button" @click="emit('open', item.taskId)">{{ item.title }} · {{ taskStates[item.state] }}</button>
        <button v-if="canEdit && direction === 'PREREQUISITES'" class="button secondary" type="button" :aria-label="`移除前置任务：${item.title}`" :disabled="disabled || edgeState.status !== 'ready'" @click="emit('action', { kind: 'removeEdge', taskId: task.taskId, prerequisite: item.taskId })">移除关联</button>
      </li>
    </ul>
    <div v-if="edgeData && edgeData.total > 20" class="edge-actions">
      <button type="button" class="button secondary" :disabled="page <= 1" @click="page--">上一页关联</button>
      <span>{{ page }} / {{ lastPage(edgeData.total, 20) }}</span>
      <button type="button" class="button secondary" :disabled="page >= lastPage(edgeData.total, 20)" @click="page++">下一页关联</button>
    </div>
    <button v-if="canEdit && !adding && task.dependencies.length < 100" type="button" class="button secondary" :disabled="disabled" @click="adding = true">添加前置任务</button>
    <form v-if="adding && canEdit" class="edge-actions" @submit.prevent="search">
      <label>按前置任务标题搜索 <input v-model="title" type="search" required /></label>
      <button class="button secondary" :disabled="disabled">搜索前置任务</button>
      <button type="button" class="button secondary" @click="updated">取消</button>
    </form>
    <template v-if="adding && canEdit">
      <ListState :loading="candidateState.status === 'loading'" :error="candidateState.status === 'error' ? workReadError(candidateState.error) : undefined" :empty="candidateState.status === 'ready' && !compatible.length" empty-message="此页没有可添加的前置任务。" @retry="candidates.refresh" />
      <ul v-if="compatible.length">
        <li v-for="item in compatible" :key="item.taskId"><button type="button" class="button secondary" :disabled="disabled || candidateState.status !== 'ready'" @click="emit('action', { kind: 'addEdge', taskId: task.taskId, prerequisite: item.taskId })">添加：{{ item.title }}</button></li>
      </ul>
      <div v-if="candidateData && candidateData.total > 20" class="edge-actions">
        <button class="button secondary" type="button" :disabled="candidatePage <= 1" @click="candidatePage--">上一页匹配任务</button>
        <button class="button secondary" type="button" :disabled="candidatePage >= lastPage(candidateData.total, 20)" @click="candidatePage++">下一页匹配任务</button>
      </div>
    </template>
    <NuxtLink
      v-if="login" class="button secondary"
      :to="{ path: `/projects/${task.projectId}/graph`, query: { focus: task.taskId, from: $route.query.from === 'archived' || $route.query.from === 'discover' ? $route.query.from : undefined } }"
      no-prefetch
    >查看依赖图谱</NuxtLink>
  </details>
</template>

<style scoped>

.task-dependencies summary {
  cursor: pointer;
  font-weight: 650;
  min-height: 44px;
  align-content: center;
}
.task-dependencies > :not(summary) { margin-block-start: .6rem; }
.task-dependencies ul { padding-inline-start: 1.2rem; }
.task-dependencies li + li { margin-top: .4rem; }

.edge-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .4rem;
}
.task-dependencies :is(.button, input, select) { min-height: 44px; }

.task-dependencies :is(input, select) {
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  color: inherit;
  background: var(--color-surface);
  padding: .5rem;
  font: inherit;
}
</style>
