<script setup lang="ts">
import { projectStatuses, projectTypes } from '~/utils/project-state'
import type { ProjectState } from '~/utils/project-state'

defineProps<{ state: ProjectState, archived?: boolean }>()
</script>

<template>
  <div class="project-badges">
    <span class="type-label">{{ state.projectType ? projectTypes[state.projectType] : '未分类' }}</span>
    <span v-if="state.businessStatus" class="state-chip" :class="`state-${state.businessStatus.toLowerCase().replace('_', '-')}`">
      {{ projectStatuses[state.businessStatus] }}
    </span>
    <span v-if="archived" class="state-chip">已归档</span>
  </div>
</template>

<style scoped>
.project-badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: .4rem .65rem;
  font-size: .8125rem;
}
.type-label { color: var(--color-muted); }

.state-chip {
  display: inline-flex;
  align-items: center;
  gap: .4rem;
  border-radius: 999px;
  padding: .125rem .6rem;
  background: var(--color-background);
  color: var(--color-muted);
  font-weight: 600;
}

.state-chip::before {
  content: '';
  inline-size: .375rem;
  block-size: .375rem;
  border-radius: 50%;
  background: currentcolor;
}

.state-in-progress {
  background: var(--color-soft);
  color: var(--color-primary-hover);
}

.state-completed {
  background: color-mix(in srgb, var(--color-success) 10%, var(--color-surface));
  color: var(--color-success);
}

.state-paused {
  background: var(--color-warning-soft);
  color: var(--color-warning);
}
</style>
