<script setup lang="ts">
defineProps<{ label: string, total: number, completed: number, percent: number | null }>()
</script>

<template>
  <div class="work-counts">
    <strong>{{ label }}</strong>
    <div v-if="percent !== null" class="work-counts-meter">
      <progress :aria-label="label" :value="percent" max="100" />
      <strong>{{ percent }}%</strong>
    </div>
    <p>{{ total > 0 ? `${completed} / ${total} 项任务已完成` : '暂无统计任务' }}</p>
  </div>
</template>

<style scoped>
.work-counts {
  display: grid;
  gap: .4rem;
}

.work-counts-meter {
  display: flex;
  align-items: center;
  gap: .75rem;
  font-variant-numeric: tabular-nums;
}

.work-counts progress {
  inline-size: min(17rem, 75%);
  accent-color: var(--color-primary);
}

.work-counts p {
  margin: 0;
  color: var(--color-muted);
}
</style>
