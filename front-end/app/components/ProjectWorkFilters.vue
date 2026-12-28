<script setup lang="ts">
import { taskDue, taskPriorities, taskSorts, taskStates } from '~/utils/project-work'
import type { TaskListFilters } from '~/utils/project-work'

const model = defineModel<TaskListFilters>({ required: true })
const q = ref(model.value.q)
const composing = ref(false)
watch(() => model.value.q, value => { q.value = value })
function apply() {
  if (!composing.value) model.value = { ...model.value, q: q.value, page: 1 }
}
function select<Key extends 'state' | 'priority' | 'due' | 'sort'>(key: Key, event: Event) {
  model.value = { ...model.value, [key]: (event.target as HTMLSelectElement).value, page: 1 }
}
</script>

<template>
  <form class="work-filters" role="search" aria-label="筛选任务" @submit.prevent="apply">
    <label class="work-search">
      <span>按标题搜索</span>
      <span class="work-search-fields">
        <input v-model="q" type="search" autocomplete="off" @compositionstart="composing = true" @compositionend="composing = false" />
        <button class="button secondary">搜索</button>
      </span>
    </label>
    <slot />
    <label>任务状态 <select aria-label="任务状态" :value="model.state" @change="select('state', $event)"><option value="">所有状态</option><option v-for="(label, key) in taskStates" :key="key" :value="key">{{ label }}</option></select></label>
    <label>优先级 <select aria-label="优先级" :value="model.priority" @change="select('priority', $event)"><option value="">所有优先级</option><option v-for="(label, key) in taskPriorities" :key="key" :value="key">{{ label }}</option></select></label>
    <label>截止时间 <select aria-label="截止时间" :value="model.due" @change="select('due', $event)"><option v-for="(label, key) in taskDue" :key="key" :value="key">{{ label }}</option></select></label>
    <label>排序 <select aria-label="排序" :value="model.sort" @change="select('sort', $event)"><option v-for="(label, key) in taskSorts" :key="key" :value="key">{{ label }}</option></select></label>
  </form>
</template>

<style scoped>

.work-filters {
  display: flex;
  flex-wrap: wrap;
  gap: .65rem 1rem;
  padding: .85rem;
  background: var(--color-soft);
  border: 1px solid var(--color-border);
  border-radius: .75rem;
}

.work-filters :deep(label) {
  display: grid;
  flex: 1 1 8rem;
  align-content: end;
  min-width: 0;
  gap: .3rem;
  font-weight: 600;
}
.work-filters label.work-search { flex-basis: 14rem; }

.work-filters :deep(input), .work-filters :deep(select) {
  width: 100%;
  min-width: 0;
  min-height: 44px;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: .5rem;
  color: inherit;
  padding: .45rem .55rem;
  font: inherit;
}

.work-search-fields {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: .25rem;
}
.work-search-fields .button { min-height: 44px; }
</style>
