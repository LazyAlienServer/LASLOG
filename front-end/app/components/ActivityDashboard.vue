<script setup lang="ts">
import { activityScopes } from '~/utils/activity-display'
import { fetchActivityOverview } from '~/utils/minecraft-activity'

defineProps<{ member: boolean }>()

const { state: overview, retry } = useActivityRead(fetchActivityOverview)
const scopes = computed(() => overview.value.status === 'ready' ? activityScopes(overview.value.data) : [])
</script>

<template>
  <div class="activity-dashboard stack-cards">
    <WorkspaceCard title="当前在线" icon="server" subtitle="按最近有效的网关观测显示。同一位玩家可能出现在多个服，不将分服人数相加。">
      <template #action>
        <button v-if="overview.status !== 'error'" class="button secondary" type="button" :disabled="overview.status === 'loading'" @click="retry">刷新当前在线</button>
      </template>
      <p v-if="overview.status === 'loading'" class="state-message" role="status">正在读取当前在线人数…</p>
      <ActivityReadError v-else-if="overview.status === 'error'" :error="overview.error" subject="当前在线人数" @retry="retry" />
      <template v-else-if="overview.status === 'ready'">
        <div v-if="overview.data.overall || overview.data.servers.length" class="activity-populations">
          <ActivityPopulationTile v-if="overview.data.overall" name="全部服务器" :population="overview.data.overall" />
          <ActivityPopulationTile v-for="server in overview.data.servers" :key="server.serverId" :name="server.name" :population="server.population" />
        </div>
        <p v-if="!overview.data.overall" class="activity-note" :class="{ 'activity-followup': overview.data.servers.length }">
          {{ overview.data.servers.length ? '当前账号不能查看全服汇总。' : '当前没有获准查看的服务器统计范围。' }}
        </p>
      </template>
    </WorkspaceCard>
    <ActivityHistoryPanel :scopes="scopes" />
    <div class="activity-bottom">
      <ActivityPlaytimePanel />
      <ActivityLeaderboardPanel :member="member" :scopes="scopes" />
    </div>
  </div>
</template>

<style>
.activity-dashboard .activity-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 20px;
}

.activity-dashboard .activity-controls label {
  display: grid;
  gap: 4px;
  min-width: 0;
  font-size: 0.875em;
  font-weight: 600;
}

.activity-dashboard .activity-controls select {
  width: min(100%, 22rem);
  min-height: 44px;
  padding: 8px 12px;
  border: 1px solid var(--color-border);
  border-radius: 9px;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
  font-size: 1rem;
}

.activity-dashboard .activity-controls select:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 2px;
}

.activity-dashboard .activity-note {
  color: var(--color-muted);
  font-size: 0.875em;
}

.activity-dashboard .activity-followup {
  margin-top: 16px;
}

.activity-populations {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 13rem), 1fr));
  gap: 12px;
}

.activity-bottom {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: inherit;
  align-items: start;
}

@media (width <= 900px) {
  .activity-bottom {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
