<script setup lang="ts">
import { activityDateTime, activityNumber, activityStatuses } from '~/utils/activity-display'
import type { ActivityPopulation } from '~/utils/minecraft-activity'

const props = defineProps<{ name: string, population: ActivityPopulation, member: boolean, compact?: boolean }>()
defineEmits<{ roster: [] }>()
const observedCount = computed(() => props.population.status === 'COMPLETE' || props.population.status === 'PARTIAL'
  ? props.population.count : null)
const counts = computed(() => {
  if (observedCount.value === null) return ''
  const people = `${activityNumber(observedCount.value)} 人`
  return props.member && props.population.roleCount !== null
    ? `${people} · ${activityNumber(props.population.roleCount)} 个角色` : people
})
</script>

<template>
  <article class="activity-population" :class="{ compact }">
    <h3>{{ name }}</h3>
    <p v-if="observedCount !== null" class="population-count">
      <span v-if="population.status === 'PARTIAL'">已观测到 </span>
      <button v-if="member" type="button" class="count-button" aria-haspopup="dialog" :aria-label="`${name} · 查看在线名单（${counts}）`" @click="$emit('roster')">
        <strong>{{ counts }}</strong>
      </button>
      <strong v-else>{{ counts }}</strong>
      <span v-if="population.status === 'PARTIAL'">，非总数</span>
    </p>
    <p v-else class="population-count">在线人数未知</p>
    <p class="activity-note">
      {{ activityStatuses[population.status] }}<template v-if="population.observedAt"> · <time :datetime="population.observedAt">{{ activityDateTime(population.observedAt) }}</time>（上海时间）</template>
    </p>
  </article>
</template>

<style scoped>
.activity-population {
  min-width: 0;
  padding: 14px 16px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
}

.activity-population h3 {
  font-size: 1em;
  overflow-wrap: anywhere;
}

.population-count {
  margin-block: 6px 2px;
  font-size: 0.875em;
}

.count-button {
  min-height: 44px;
  padding: 0 6px;
  border: 0;
  border-radius: 6px;
  background: var(--color-soft);
  color: var(--color-primary-hover);
  font: inherit;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.count-button:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 2px;
}

.activity-note {
  color: var(--color-muted);
  font-size: 0.875em;
}

.population-count strong {
  font-size: 1.25em;
  font-variant-numeric: tabular-nums;
}

.activity-population.compact {
  display: grid;
  grid-template-columns: minmax(0, 1fr) fit-content(60%);
  align-items: center;
  gap: 2px 8px;
  padding: 6px 10px;
}

.compact .population-count { margin: 0; }
.compact .population-count strong { font-size: 1em; }

.compact .activity-note {
  grid-column: 1 / -1;
  font-size: 0.8125rem;
}
</style>
