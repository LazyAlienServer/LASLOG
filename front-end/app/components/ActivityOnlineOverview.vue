<script setup lang="ts">
import { activityScopes } from '~/utils/activity-display'
import { activityAccessDenied, fetchActivityOverview } from '~/utils/minecraft-activity'
import type { ActivityOverview } from '~/utils/minecraft-activity'

// Apply card placement to the card, not to the detail panels in the slot.
defineOptions({ inheritAttrs: false })
const props = defineProps<{ member: boolean, compact?: boolean, serverId?: string }>()
const interval = 60_000
let lastRead = 0
let timer: ReturnType<typeof setTimeout> | undefined
const snapshot = shallowRef<ActivityOverview | null>(null)
const { state, retry } = useActivityRead((signal) => {
  lastRead = Date.now()
  return fetchActivityOverview(signal, props.compact && !props.serverId ? 6 : undefined)
})
const denied = computed(() => state.value.status === 'error' && activityAccessDenied(state.value.error))
const scopes = computed(() => snapshot.value ? activityScopes(snapshot.value) : [])
const requestedRoster = ref<string | null>(null)
const roster = computed(() => props.member ? scopes.value.find(scope => scope.value === requestedRoster.value) : undefined)

function refresh() {
  if (!denied.value && state.value.status !== 'loading') retry()
}

function schedule() {
  clearTimeout(timer)
  if (document.visibilityState !== 'visible' || denied.value || state.value.status === 'loading') return
  const remaining = interval - (Date.now() - lastRead)
  if (remaining <= 0) refresh()
  else timer = setTimeout(schedule, remaining)
}

watch(state, (current) => {
  if (current.status === 'ready') {
    const servers = props.serverId
      ? current.data.servers.filter(server => server.serverId === props.serverId)
      : current.data.servers
    snapshot.value = { overall: props.member && !props.serverId ? current.data.overall : null, servers }
  }
  else if (denied.value || props.serverId) snapshot.value = null
  if (props.compact && import.meta.client) schedule()
})
watch(roster, (current) => { if (!current) requestedRoster.value = null })

onMounted(() => {
  if (!props.compact) return
  document.addEventListener('visibilitychange', schedule)
  schedule()
})
onBeforeUnmount(() => {
  if (!props.compact) return
  clearTimeout(timer)
  document.removeEventListener('visibilitychange', schedule)
})
</script>

<template>
  <WorkspaceCard
    v-bind="$attrs"
    :title="compact ? '服务器状态' : '当前在线'"
    icon="server"
    :subtitle="compact || serverId ? '最近的网关观测，不代表实时连接。' : '按最近有效的网关观测显示。同一人或游戏角色可能出现在多个服，全服统计分别去重。'"
  >
    <template #action>
      <button v-if="state.status !== 'error'" class="button secondary" type="button" :disabled="state.status === 'loading'" @click="refresh">{{ compact ? '刷新状态' : '刷新当前在线' }}</button>
    </template>
    <p v-if="state.status === 'loading'" class="overview-note" role="status">正在读取当前在线人数…</p>
    <ActivityReadError v-else-if="state.status === 'error'" :error="state.error" subject="当前在线人数" @retry="refresh" />
    <template v-if="snapshot">
      <p v-if="state.status === 'error'" class="overview-note">以下为上次读取的观测。</p>
      <div v-if="scopes.length" class="activity-populations" :class="{ compact }">
        <ActivityPopulationTile v-if="snapshot.overall" name="全部服务器" :population="snapshot.overall" :member="member" :compact="compact" @roster="requestedRoster = 'all'" />
        <ActivityPopulationTile
          v-for="server in snapshot.servers"
          :key="server.serverId"
          :name="server.name"
          :population="server.population"
          :member="member"
          :compact="compact"
          @roster="requestedRoster = server.serverId"
        />
      </div>
      <p v-if="!snapshot.overall && (!serverId || !scopes.length)" class="overview-note">
        {{ snapshot.servers.length ? '当前账号不能查看全服汇总。' : '当前没有获准查看的服务器统计范围。' }}
      </p>
    </template>
    <NuxtLink v-if="compact" class="text-link activity-more" to="/activity">查看活动详情 <AppIcon name="arrow" :size="16" /></NuxtLink>
  </WorkspaceCard>
  <ActivityOnlineDialog v-if="roster" :key="roster.value" :scope="roster.value" :name="roster.label" @close="requestedRoster = null" />
  <slot name="details" :scopes="scopes" />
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
