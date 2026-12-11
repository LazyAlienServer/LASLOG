<script setup lang="ts">
import { activityDateTime, activityNumber, activityStatuses } from '~/utils/activity-display'
import type { ActivityPopulation } from '~/utils/minecraft-activity'

defineProps<{ name: string, population: ActivityPopulation }>()
</script>

<template>
  <article class="activity-population">
    <h3>{{ name }}</h3>
    <p v-if="population.status === 'PARTIAL' && population.count !== null" class="population-count">
      已观测到 <strong>{{ activityNumber(population.count) }}</strong> 人，非总人数
    </p>
    <p v-else-if="population.status === 'COMPLETE' && population.count !== null" class="population-count">
      <strong>{{ activityNumber(population.count) }}</strong> 人
    </p>
    <p v-else class="population-count">在线人数未知</p>
    <p class="activity-note">{{ activityStatuses[population.status] }}</p>
    <p v-if="population.observedAt" class="activity-note">观测于 <time :datetime="population.observedAt">{{ activityDateTime(population.observedAt) }}</time>（上海时间）</p>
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

.population-count strong {
  font-size: 1.75em;
  font-variant-numeric: tabular-nums;
}
</style>
