<script setup lang="ts">
import { fetchTaskCandidates, workReadError } from '~/utils/project-work'
import type { TaskAuthority, WorkAction, WorkTask } from '~/utils/project-work'

const props = defineProps<{ task: WorkTask, authority: TaskAuthority | null, disabled: boolean, login: string | null }>()
const emit = defineEmits<{ action: [WorkAction] }>()
const showPicker = ref(false)
const search = ref('')
const q = ref('')
const activeCount = computed(() => props.task.participants.filter(participant => participant.current).length)
const full = computed(() => props.task.participantCap !== null && activeCount.value >= props.task.participantCap)
const canAssign = computed(() => !!props.authority?.canManageAssignments && props.task.state !== 'COMPLETED' && !full.value)
const results = useListQuery((signal) => {
  if (!showPicker.value || !canAssign.value || !props.login) return
  const { projectId, taskId } = props.task
  const title = q.value
  return Promise.resolve().then(() => fetchTaskCandidates(projectId, taskId, title, null, signal))
}, () => props.login)
const status = results.state
const page = computed(() => status.value.status === 'idle' ? undefined : status.value.data)
watch(canAssign, value => { if (!value) showPicker.value = false })
function more() {
  results.append(async (current, signal) => {
    if (!current.nextCursor) return current
    const next = await fetchTaskCandidates(props.task.projectId, props.task.taskId, q.value, current.nextCursor, signal)
    return { nextCursor: next.nextCursor, items: [...current.items, ...next.items] }
  })
}
function personName(person: { displayName: string | null, handle: string | null }) { return person.displayName || person.handle || '姓名不可用' }
function reset() {
  showPicker.value = false
  search.value = ''
  q.value = ''
}
defineExpose({ reset })
</script>

<template>
  <section class="assignments">
    <h3>执行者</h3>
    <p>当前 {{ activeCount }} 人<span v-if="task.participantCap !== null"> / 上限 {{ task.participantCap }} 人</span>。</p>
    <p v-if="full && task.state !== 'COMPLETED'">已达到执行人数上限。</p>
    <ul v-if="authority?.participants.length" class="participant-list">
      <li v-for="(person, index) in authority.participants" :key="person.principalId ?? index">
        <span>{{ personName(person) }}<span v-if="!person.current">（历史）</span></span>
        <button v-if="authority.canManageAssignments && person.current && person.principalId" type="button" class="button secondary" :disabled="disabled" :aria-label="`移除执行者：${personName(person)}`" @click="emit('action', { kind: 'unassign', taskId: task.taskId, principalId: person.principalId })">移除</button>
      </li>
    </ul>
    <div class="assignment-actions">
      <button v-if="authority?.canClaim && !full" type="button" class="button secondary" :disabled="disabled" @click="emit('action', { kind: 'claim', taskId: task.taskId })">领取任务</button>
      <button v-if="authority?.canExit" type="button" class="button secondary" :disabled="disabled" @click="emit('action', { kind: 'exit', taskId: task.taskId })">退出执行</button>
      <button v-if="canAssign" type="button" class="button secondary" :aria-expanded="showPicker" :disabled="disabled" @click="showPicker ? reset() : showPicker = true">{{ showPicker ? '关闭成员选择' : '指派项目成员' }}</button>
    </div>
    <div v-if="showPicker" class="entry-confirm">
      <form class="assignment-actions" @submit.prevent="q = search">
        <label>按姓名或账号前缀搜索 <input v-model="search" type="search" :disabled="disabled" /></label>
        <button class="button secondary" :disabled="disabled">搜索</button>
      </form>
      <ListState :loading="status.status === 'loading'" :error="status.status === 'error' ? workReadError(status.error) : undefined" :empty="status.status === 'ready' && !page?.items.length" empty-message="未找到可指派的项目成员。" @retry="results.refresh" />
      <ul v-if="page?.items.length" class="participant-list">
        <li v-for="person in page.items" :key="person.principalId">
          <span>{{ personName(person) }}<span v-if="person.handle && person.displayName"> · @{{ person.handle }}</span></span>
          <button type="button" class="button secondary" :disabled="disabled" :aria-label="`指派：${personName(person)}`" @click="emit('action', { kind: 'assign', taskId: task.taskId, principalId: person.principalId })">指派</button>
        </li>
      </ul>
      <button v-if="page?.nextCursor" type="button" class="button secondary" :disabled="disabled || status.status === 'loading'" @click="more">更多可指派成员</button>
    </div>
  </section>
</template>

<style scoped>

.assignments {
  display: grid;
  gap: .5rem;
}

.assignment-actions, .participant-list li {
  display: flex;
  flex-wrap: wrap;
  align-items: end;
  gap: .4rem;
}

.participant-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.participant-list li {
  align-items: center;
  justify-content: space-between;
  padding-block: .2rem;
  overflow-wrap: anywhere;
}
.assignments .button, .assignments input { min-height: 44px; }

.assignments label {
  display: grid;
  min-width: 0;
  gap: .25rem;
}

.assignments input {
  width: 100%;
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  color: inherit;
  background: var(--color-surface);
  padding: .5rem;
  font: inherit;
}
</style>
