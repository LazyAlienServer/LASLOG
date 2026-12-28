<script setup lang="ts">
import { activityDuration, activityNumber } from '~/utils/activity-display'
import { fetchActivityParticipation } from '~/utils/minecraft-activity'

const props = defineProps<{ scopes: readonly { value: string, label: string }[], fixedScope?: boolean }>()
const preferredScope = ref('all')
const activeScope = computed({
  get: () => props.scopes.find(option => option.value === preferredScope.value)?.value ?? props.scopes[0]?.value,
  set: (value) => { if (value !== undefined) preferredScope.value = value },
})
const { state, retry } = useActivityRead(signal => activeScope.value === undefined
  ? undefined
  : fetchActivityParticipation(activeScope.value, signal))
</script>

<template>
  <WorkspaceCard title="游玩参与统计" icon="users" subtitle="按亚洲／上海日历日计算；最近 7 天和 30 天包含今天。仅统计有正游玩时长记录的参与者。">
    <div v-if="scopes.length && !fixedScope" class="activity-controls">
      <label>
        <span>参与统计范围</span>
        <select v-model="activeScope">
          <option v-for="option in scopes" :key="option.value" :value="option.value">{{ option.label }}</option>
        </select>
      </label>
    </div>
    <p v-if="state.status === 'idle'" class="activity-note">需要先读取可查看的服务器统计范围。</p>
    <p v-else-if="state.status === 'loading'" class="state-message" role="status">正在读取游玩参与统计…</p>
    <ActivityReadError v-else-if="state.status === 'error'" :error="state.error" subject="游玩参与统计" @retry="retry" />
    <dl v-else-if="state.status === 'ready'" class="participation-metrics">
      <div><dt>今日参与</dt><dd>{{ activityNumber(state.data.today) }} 人</dd></div>
      <div><dt>最近 7 天</dt><dd>{{ activityNumber(state.data.week) }} 人</dd></div>
      <div><dt>最近 30 天</dt><dd>{{ activityNumber(state.data.month) }} 人</dd></div>
      <div><dt>累计参与</dt><dd>{{ activityNumber(state.data.participants) }} 人</dd></div>
      <div><dt>累计游玩时长</dt><dd>{{ activityDuration(state.data.seconds) }}</dd></div>
    </dl>
  </WorkspaceCard>
</template>

<style scoped>
.participation-metrics {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 9rem), 1fr));
  gap: 12px;
  margin: 0;
}

.participation-metrics div {
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
}

.participation-metrics dt {
  color: var(--color-muted);
  font-size: 0.875em;
}

.participation-metrics dd {
  margin: 4px 0 0;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
</style>
