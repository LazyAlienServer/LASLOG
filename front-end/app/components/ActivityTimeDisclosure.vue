<script setup lang="ts">
import { activityInstantLabel, exactActivityTime } from '~/utils/activity-display'

const props = defineProps<{ at: string, label: string }>()
const concise = computed(() => activityInstantLabel(props.at, Date.now()))
const open = ref(false)
</script>

<template>
  <details class="activity-time-disclosure" @toggle="open = ($event.currentTarget as HTMLDetailsElement).open">
    <summary>{{ label }}：<time :datetime="at">{{ concise }}</time></summary>
    <p v-if="open" class="activity-time-exact">{{ exactActivityTime(at) }}</p>
  </details>
</template>

<style scoped>
.activity-time-disclosure {
  inline-size: fit-content;
  max-inline-size: 100%;
}

.activity-time-disclosure summary {
  min-block-size: 2.75rem;
  align-content: center;
  cursor: pointer;
}

.activity-time-exact { margin: 0 0 .35rem; }
</style>
