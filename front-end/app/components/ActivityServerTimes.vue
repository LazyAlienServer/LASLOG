<script setup lang="ts">
import { activityDuration } from '~/utils/activity-display'
import type { ActivityServerTime } from '~/utils/minecraft-activity'

defineProps<{ servers: readonly ActivityServerTime[] }>()
</script>

<template>
  <dl v-if="servers.length" class="activity-duration-list">
    <div v-for="server in servers" :key="server.serverId">
      <dt>{{ server.name }}</dt>
      <dd>{{ activityDuration(server.seconds) }}</dd>
    </div>
  </dl>
  <p v-else class="activity-note">此时间范围暂无可显示的分服时长。</p>
</template>

<style scoped>
.activity-duration-list {
  margin: 0;
}

.activity-duration-list div {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 12px;
  align-items: baseline;
  padding-block: 9px;
  border-bottom: 1px solid var(--color-border);
}

.activity-duration-list dt {
  overflow-wrap: anywhere;
}

.activity-duration-list dd {
  margin: 0;
  font-size: 0.875em;
  font-variant-numeric: tabular-nums;
}

@media (width <= 380px) {
  .activity-duration-list div {
    grid-template-columns: minmax(0, 1fr);
    gap: 2px;
  }
}
</style>
