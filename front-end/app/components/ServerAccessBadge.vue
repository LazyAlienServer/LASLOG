<script setup lang="ts">
import { serverAccessLabel } from '~/utils/server-rules'

const props = defineProps<{ status: string | null, deadline: string | null, observedAt?: string }>()
const label = computed(() => serverAccessLabel(props.status, props.deadline, props.observedAt ? Date.parse(props.observedAt) : Date.now()))
</script>

<template>
  <span class="status-tag access-badge" :class="label.tone">{{ label.text }}</span>
</template>

<style scoped>
.access-badge {
  font-size: 0.8125rem;
  padding: 5px 10px;
}

.access-badge.info {
  background: #e9f2ff;
  color: #275591;
}

.access-badge.danger {
  background: #ffeded;
  color: #a43042;
}
.access-badge.pending { color: #6544aa; }

.access-badge.muted {
  background: #efeff4;
  color: #575666;
}
</style>
