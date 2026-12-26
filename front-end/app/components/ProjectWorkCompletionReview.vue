<script setup lang="ts">
import { fetchProjectWorkList, fetchWorkProgress, workReadError, workReference } from '~/utils/project-work'
import type { ProjectType } from '~/utils/project-state'

type CompletionScope = { kind: 'PROJECT', projectType: ProjectType }
  | { kind: 'STAGE', stageId: string, stageLabel: string, total: number, completed: number, canReadTasks: boolean }
const props = defineProps<{ projectId: string, scope: CompletionScope }>()
const project = computed(() => workReference(props.projectId))
const route = useRoute()
const title = useId()
const { data, failure, refresh } = useProjectWorkRead(() => props.scope.kind === 'PROJECT' ? project.value : null, async (id, signal) => {
  if (props.scope.kind === 'PROJECT' && props.scope.projectType === 'ENGINEERING') {
    const progress = await fetchWorkProgress(id, signal)
    if (progress.engineeringTasks === null) throw new Error('Engineering counts unavailable')
    const { total, completed } = progress.engineeringTasks
    return { total, completed, remaining: total - completed }
  }
  const page = await fetchProjectWorkList(id, { page: 1, limit: 1, q: '', state: '', priority: '', due: 'ANY', sort: 'PRIORITY', completion: 'OUTSTANDING' }, null, signal)
  return { total: null, completed: null, remaining: page.total }
})
const counts = computed(() => props.scope.kind === 'STAGE'
  ? { total: props.scope.total, completed: props.scope.completed, remaining: props.scope.total - props.scope.completed }
  : data.value)
const destination = computed(() => {
  if (!project.value || props.scope.kind === 'STAGE' && !props.scope.canReadTasks) return null
  const stage = props.scope.kind === 'STAGE' ? props.scope.stageId : undefined
  const from = route.query.from === 'archived' || route.query.from === 'discover' ? route.query.from : undefined
  return { path: `/projects/${project.value}`, query: { tab: 'tasks', stage, completion: 'OUTSTANDING', from } }
})
</script>

<template>
  <section class="completion-review" :aria-labelledby="title">
    <strong :id="title">{{ scope.kind === 'STAGE' ? scope.stageLabel : '项目' }}完成核对</strong>
    <template v-if="counts">
      <p v-if="counts.total !== null">已完成 {{ counts.completed }} / {{ counts.total }} 项任务；未完成 {{ counts.remaining }} 项。</p>
      <p v-else>项目仍有 {{ counts.remaining }} 项未完成任务。</p>
      <NuxtLink v-if="counts.remaining > 0 && destination" class="text-link" :to="destination">查看未完成任务 →</NuxtLink>
    </template>
    <template v-else-if="failure">
      <p role="status">{{ workReadError(failure) }}无法确认未完成任务数。</p>
      <button type="button" class="button secondary" @click="refresh(false)">重新核对任务</button>
    </template>
    <p v-else role="status">正在核对当前任务…</p>
    <p>可以在仍有未完成任务时标为完成。此操作不会改变任何任务的状态。</p>
  </section>
</template>

<style scoped>
.completion-review {
  display: grid;
  justify-items: start;
  gap: .4rem;
  padding: .65rem;
  border: 1px solid var(--color-border);
  border-radius: .6rem;
}
.completion-review p { margin: 0; }
.completion-review :is(a, button) { min-height: 44px; }
.completion-review a { align-content: center; }
</style>
