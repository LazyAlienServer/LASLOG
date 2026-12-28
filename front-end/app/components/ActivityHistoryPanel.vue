<script setup lang="ts">
import { businessYear } from '~/utils/activity-display'
import { fetchActivityHistory, historyRanges } from '~/utils/minecraft-activity'
import type { HistoryRange } from '~/utils/minecraft-activity'

const props = defineProps<{
  scopes: readonly { value: string, label: string }[]
  scopeKey: string | null
  paused: boolean
  fixedScope?: boolean
}>()
const preferredScope = ref('all')
const activeScope = computed({
  get: () => props.scopes.find(option => option.value === preferredScope.value)?.value ?? props.scopes[0]?.value,
  set: (value) => { if (value !== undefined) preferredScope.value = value },
})
const range = ref<HistoryRange>('24h')
const year = ref(businessYear())
const { data, failure, stale, lastSuccess, pending, refresh } = useVisibleRefresh({
  key: () => props.scopeKey !== null && activeScope.value !== undefined
    ? `${props.scopeKey}:${activeScope.value}:${range.value}:${range.value === 'year' ? year.value : ''}`
    : null,
  paused: () => props.paused,
  policy: 'low',
  read: signal => fetchActivityHistory(activeScope.value!, range.value, year.value, signal),
})
</script>

<template>
  <WorkspaceCard title="在线历史" icon="activity" subtitle="时间按亚洲／上海展示。平均人数和峰值来自采样，不是每个时刻的实际人数。">
    <div v-if="scopes.length" class="activity-controls">
      <label v-if="!fixedScope">
        <span>历史统计范围</span>
        <select v-model="activeScope">
          <option v-for="option in scopes" :key="option.value" :value="option.value">{{ option.label }}</option>
        </select>
      </label>
      <label>
        <span>历史时间范围</span>
        <select v-model="range">
          <option v-for="(label, value) in historyRanges" :key="value" :value="value">{{ label }}</option>
        </select>
      </label>
      <ActivityYearSelect v-if="range === 'year'" v-model="year" />
    </div>
    <p v-if="activeScope === undefined" class="activity-note">需要先读取可查看的服务器统计范围。</p>
    <template v-else-if="!paused">
      <p v-if="pending && !data" class="state-message" role="status">正在读取在线历史…</p>
      <ActivityReadError v-else-if="failure" :error="failure.cause" subject="所选范围的在线历史" @retry="refresh" />
      <template v-if="data">
        <template v-if="stale && lastSuccess !== null">
          <RefreshStaleNote :at="lastSuccess" />
          <button class="button secondary" type="button" :disabled="pending" @click="refresh">重试读取在线历史</button>
        </template>
        <ActivityHistoryChart :points="data.points" :daily="range === 'year'" />
      </template>
    </template>
  </WorkspaceCard>
</template>
