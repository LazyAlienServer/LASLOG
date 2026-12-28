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
  background: var(--color-info-soft);
  color: var(--color-info);
}

.access-badge.danger {
  background: var(--color-danger-soft);
  color: var(--color-danger);
}
.access-badge.pending { color: var(--color-primary-hover); }

.access-badge.muted {
  background: var(--color-soft);
  color: var(--color-muted);
}
</style>
