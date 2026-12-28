<script setup lang="ts">
import { activityScopes } from '~/utils/activity-display'
import type { EntryState } from '~/utils/entry'
import { fetchActivityOverview } from '~/utils/minecraft-activity'

// Apply card placement to the card, not to the detail panels in the slot.
defineOptions({ inheritAttrs: false })
const props = defineProps<{ entry: EntryState, rechecking: boolean, compact?: boolean, serverId?: string }>()
const { state: session, resuming } = useSession()
const member = computed(() => props.entry.relationship === 'MEMBER')
const key = computed(() => session.value.status === 'authenticated' && props.entry.principalId
  ? `${session.value.user.sub}:${props.entry.principalId}:${props.entry.relationship}:${props.entry.revision}:${props.serverId ?? 'all'}`
  : null)
const { active, data, failure, stale, lastSuccess, pending, refresh } = useVisibleRefresh({
  key: () => key.value,
  paused: () => resuming.value || props.rechecking,
  policy: props.serverId ? 'manual' : props.compact ? 'regular' : 'high',
  read: async (signal) => {
    const result = await fetchActivityOverview(signal, props.compact && !props.serverId ? 6 : undefined)
    if (props.serverId) return { overall: null, servers: result.servers.filter(server => server.serverId === props.serverId) }
    return member.value ? result : { overall: null, servers: result.servers }
  },
})
const scopes = computed(() => data.value ? activityScopes(data.value) : [])
const requestedRoster = ref<string | null>(null)
const roster = computed(() => active.value && member.value ? scopes.value.find(scope => scope.value === requestedRoster.value) : undefined)
watch(roster, (current) => { if (!current) requestedRoster.value = null })
</script>

<template>
  <WorkspaceCard
    v-bind="$attrs"
    :title="compact ? '服务器状态' : '当前在线'"
    icon="server"
    :subtitle="compact || serverId ? '最近的网关观测，不代表实时连接。' : '按最近有效的网关观测显示。同一人或游戏角色可能出现在多个服，全服统计分别去重。'"
  >
    <template #action>
      <button v-if="!failure" class="button secondary" type="button" :disabled="!active || pending" @click="refresh">{{ compact ? '刷新状态' : '刷新当前在线' }}</button>
    </template>
    <p v-if="!active" class="overview-note" role="status">正在确认当前访问范围…</p>
    <p v-else-if="pending && !data" class="overview-note" role="status">正在读取当前在线人数…</p>
    <ActivityReadError v-else-if="failure" :error="failure.cause" subject="当前在线人数" @retry="refresh" />
    <template v-if="active && data">
      <RefreshStaleNote v-if="stale && lastSuccess !== null" :at="lastSuccess" />
      <div v-if="scopes.length" class="activity-populations" :class="{ compact }">
        <ActivityPopulationTile v-if="data.overall" name="全部服务器" :population="data.overall" :member="member" :compact="compact" @roster="requestedRoster = 'all'" />
        <ActivityPopulationTile
          v-for="server in data.servers"
          :key="server.serverId"
          :name="server.name"
          :population="server.population"
          :member="member"
          :compact="compact"
          @roster="requestedRoster = server.serverId"
        />
      </div>
      <p v-if="!data.overall && (!serverId || !scopes.length)" class="overview-note">
        {{ data.servers.length ? '当前账号不能查看全服汇总。' : '当前没有获准查看的服务器统计范围。' }}
      </p>
    </template>
    <NuxtLink v-if="compact" class="text-link activity-more" to="/activity">查看活动详情 <AppIcon name="arrow" :size="16" /></NuxtLink>
  </WorkspaceCard>
  <ActivityOnlineDialog v-if="roster" :key="roster.value" :scope="roster.value" :name="roster.label" @close="requestedRoster = null" />
  <slot name="details" :scopes="scopes" :scope-key="key" :paused="!active" />
</template>

<style scoped>
.activity-populations {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 13rem), 1fr));
  gap: 12px;
}

.activity-populations.compact {
  grid-template-columns: minmax(0, 1fr);
  gap: 8px;
}

.overview-note {
  margin-block: 8px;
  color: var(--color-muted);
  font-size: 0.875em;
}

.activity-more {
  min-height: 44px;
  margin-top: 8px;
}
</style>
