<script setup lang="ts">
import { businessYear } from '~/utils/activity-display'
import { fetchActivityHistory, historyRanges } from '~/utils/minecraft-activity'
import type { HistoryRange } from '~/utils/minecraft-activity'

const props = defineProps<{ scopes: readonly { value: string, label: string }[], fixedScope?: boolean }>()
const preferredScope = ref('all')
const activeScope = computed({
  get: () => props.scopes.find(option => option.value === preferredScope.value)?.value ?? props.scopes[0]?.value,
  set: (value) => { if (value !== undefined) preferredScope.value = value },
})
const range = ref<HistoryRange>('24h')
const year = ref(businessYear())
const { state: history, retry } = useActivityRead(signal => activeScope.value === undefined
  ? undefined
  : fetchActivityHistory(activeScope.value, range.value, year.value, signal))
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
    <p v-if="history.status === 'idle'" class="activity-note">需要先读取可查看的服务器统计范围。</p>
    <p v-else-if="history.status === 'loading'" class="state-message" role="status">正在读取在线历史…</p>
    <ActivityReadError v-else-if="history.status === 'error'" :error="history.error" subject="所选范围的在线历史" @retry="retry" />
    <ActivityHistoryChart v-else-if="history.status === 'ready'" :points="history.data.points" :daily="range === 'year'" />
  </WorkspaceCard>
</template>
