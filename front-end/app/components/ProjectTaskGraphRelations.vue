<script setup lang="ts">
import { graphStates } from '~/utils/project-task-graph'
import type { GraphNode } from '~/utils/project-task-graph'

const props = defineProps<{ projectId: string, prerequisites: GraphNode[], next: GraphNode[] }>()
const sections = computed(() => [
  { label: '前置任务', tasks: props.prerequisites },
  { label: '后续任务', tasks: props.next },
])
</script>

<template>
  <div class="relationships">
    <section v-for="section in sections" :key="section.label" :aria-label="section.label">
      <h4>{{ section.label }}</h4>
      <p v-if="!section.tasks.length">当前视图无关联</p>
      <ul v-else>
        <li v-for="task in section.tasks" :key="task.taskId">
          <NuxtLink :to="{ path: `/projects/${projectId}`, query: { tab: 'tasks', task: task.taskId } }" no-prefetch>
            <span>{{ task.title }}</span><small>{{ graphStates[task.state] }}</small>
          </NuxtLink>
        </li>
      </ul>
    </section>
  </div>
</template>

<style scoped>
.relationships {
  display: grid;
  gap: 12px;
}

h4 {
  margin: 0 0 4px;
  font-size: 0.875rem;
}

p {
  color: var(--color-muted);
  font-size: 0.875rem;
}

ul {
  padding: 0;
  margin: 0;
  list-style: none;
}

li + li { border-block-start: 1px solid var(--color-border); }

a {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 44px;
  overflow-wrap: anywhere;
  color: var(--color-primary);
}

a:hover { text-decoration: underline; }

small {
  flex: none;
  color: var(--color-muted);
}
</style>
