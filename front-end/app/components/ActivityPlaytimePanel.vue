<script setup lang="ts">
import { activityDuration, businessYear } from '~/utils/activity-display'
import { fetchMyActivity, playtimeRanges } from '~/utils/minecraft-activity'
import type { PlaytimeRange } from '~/utils/minecraft-activity'

const props = defineProps<{ serverId?: string }>()
const range = ref<PlaytimeRange>(props.serverId ? 'all' : '30d')
const year = ref(businessYear())
const { state: playtime, retry } = useActivityRead(signal => fetchMyActivity(range.value, year.value, signal))
const serverPlaytime = computed(() => playtime.value.status === 'ready' && props.serverId
  ? playtime.value.data.servers.find(server => server.serverId === props.serverId)
  : undefined)
</script>

<template>
  <WorkspaceCard title="我的游玩时长" icon="user" :subtitle="serverId ? '只统计你在本服务器的有效观测时长。' : '只统计连续网关观测，包含挂机；漏报或失联的时段不补记。分服和身份时长各自合并重叠时段，不能相加得到总时长。'">
    <div class="activity-controls">
      <label>
        <span>我的时长时间范围</span>
        <select v-model="range">
          <option v-for="(label, value) in playtimeRanges" :key="value" :value="value">{{ label }}</option>
        </select>
      </label>
      <ActivityYearSelect v-if="range === 'year'" v-model="year" />
    </div>
    <p v-if="playtime.status === 'loading'" class="state-message" role="status">正在读取我的游玩时长…</p>
    <ActivityReadError v-else-if="playtime.status === 'error'" :error="playtime.error" subject="我的游玩时长" @retry="retry" />
    <template v-else-if="playtime.status === 'ready' && serverId">
      <dl v-if="serverPlaytime" class="playtime-total">
        <dt>本服务器已记录时长</dt>
        <dd>{{ activityDuration(serverPlaytime.seconds) }}</dd>
      </dl>
      <p v-else class="activity-note" role="status">此时间范围没有本服游玩记录。</p>
    </template>
    <template v-else-if="playtime.status === 'ready'">
      <dl class="playtime-total">
        <dt>已记录总时长</dt>
        <dd>{{ activityDuration(playtime.data.totalSeconds) }}</dd>
      </dl>
      <p v-if="playtime.data.totalSeconds === 0" class="activity-note">仅统计采集到的游玩时段，不代表过去从未游玩。</p>
      <section class="playtime-subsection">
        <h3>各服务器时长</h3>
        <ActivityServerTimes :servers="playtime.data.servers" />
      </section>
      <section class="playtime-subsection">
        <h3>按 Minecraft 身份</h3>
        <p v-if="!playtime.data.accounts.length" class="activity-note">此时间范围暂无身份时长记录。</p>
        <article v-for="account in playtime.data.accounts" :key="account.key" class="playtime-account">
          <h4>{{ account.name ?? '未记录名称' }}</h4>
          <p class="activity-note">{{ account.mode === 'PREMIUM' ? '正版身份' : '离线身份' }} · {{ activityDuration(account.seconds) }}</p>
          <details v-if="account.servers.length">
            <summary>查看此身份的分服时长</summary>
            <ActivityServerTimes :servers="account.servers" />
          </details>
        </article>
      </section>
    </template>
  </WorkspaceCard>
</template>

<style scoped>
.playtime-total {
  padding: 14px 16px;
  margin: 0 0 8px;
  border: 1px solid var(--color-border);
  border-radius: 12px;
}

.playtime-total dt {
  color: var(--color-muted);
  font-size: 0.875em;
}

.playtime-total dd {
  margin: 3px 0 0;
  font-size: 1.375em;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.playtime-subsection {
  margin-top: 24px;
}

.playtime-subsection h3 {
  margin-bottom: 8px;
  font-size: 1em;
}

.playtime-account {
  margin-top: 8px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
}

.playtime-account h4 {
  margin: 0;
  overflow-wrap: anywhere;
}

.playtime-account summary {
  min-height: 44px;
  padding-block: 10px;
  color: var(--color-primary);
  font-size: 0.875em;
  cursor: pointer;
}
</style>
