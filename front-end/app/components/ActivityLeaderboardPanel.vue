<script setup lang="ts">
import { activityDuration, activityNumber, businessYear } from '~/utils/activity-display'
import { ApiFailure } from '~/utils/api'
import { fetchActivityLeaderboard, playtimeRanges } from '~/utils/minecraft-activity'
import type { PlaytimeRange } from '~/utils/minecraft-activity'

const props = defineProps<{ member: boolean, scopes: readonly { value: string, label: string }[], fixedScope?: boolean }>()
const preferredScope = ref('all')
const activeScope = computed({
  get: () => props.scopes.find(option => option.value === preferredScope.value)?.value ?? props.scopes[0]?.value,
  set: (value) => { if (value !== undefined) preferredScope.value = value },
})
const range = ref<PlaytimeRange>('all')
const year = ref(businessYear())
const cursor = ref<string | null>(null)
const page = ref(1)
watch([activeScope, range, year, () => props.member], () => {
  cursor.value = null
  page.value = 1
}, { flush: 'sync' })

const { state: ranking, retry } = useActivityRead(signal => !props.member || activeScope.value === undefined
  ? undefined
  : fetchActivityLeaderboard(activeScope.value, range.value, year.value, cursor.value, signal))
const invalidCursor = computed(() => cursor.value !== null && ranking.value.status === 'error'
  && ranking.value.error instanceof ApiFailure && [400, 409].includes(ranking.value.error.status ?? 0))
const resultStart = useTemplateRef('resultStart')

function focusPage() {
  void nextTick(() => resultStart.value?.focus())
}

function nextPage() {
  if (ranking.value.status !== 'ready' || ranking.value.data.nextCursor === null) return
  cursor.value = ranking.value.data.nextCursor
  page.value++
  focusPage()
}

function firstPage() {
  cursor.value = null
  page.value = 1
  focusPage()
}
</script>

<template>
  <WorkspaceCard title="游玩时长排行" icon="users" subtitle="仅显示当前范围内有权查看的成员排行；按已记录时长排序。">
    <p v-if="!member" class="state-message">带显示名的排行仅向有权限的平台成员开放。</p>
    <template v-else>
      <div v-if="scopes.length" class="activity-controls">
        <label v-if="!fixedScope">
          <span>排行统计范围</span>
          <select v-model="activeScope">
            <option v-for="option in scopes" :key="option.value" :value="option.value">{{ option.label }}</option>
          </select>
        </label>
        <label>
          <span>排行时间范围</span>
          <select v-model="range">
            <option v-for="(label, value) in playtimeRanges" :key="value" :value="value">{{ label }}</option>
          </select>
        </label>
        <ActivityYearSelect v-if="range === 'year'" v-model="year" />
      </div>
      <p v-if="scopes.length" ref="resultStart" class="activity-note" tabindex="-1">本次排行 · 第 {{ page }} 页</p>
      <p v-if="ranking.status === 'idle'" class="activity-note">需要先读取可查看的服务器统计范围。</p>
      <p v-else-if="ranking.status === 'loading'" class="state-message" role="status">正在读取排行第 {{ page }} 页…</p>
      <template v-else-if="ranking.status === 'error'">
        <p v-if="invalidCursor" class="notice warning" role="alert">此前的排行分页已失效，请从第一页重新读取。</p>
        <ActivityReadError v-else :error="ranking.error" subject="所选范围的排行" @retry="retry" />
      </template>
      <template v-else-if="ranking.status === 'ready'">
        <table v-if="ranking.data.items.length" class="ranking-table">
          <caption>游玩时长排行 · 第 {{ page }} 页</caption>
          <thead>
            <tr><th scope="col">名次</th><th scope="col">显示名</th><th scope="col">已记录时长</th></tr>
          </thead>
          <tbody>
            <tr v-for="(item, index) in ranking.data.items" :key="index">
              <td :class="{ gold: item.rank === 1, silver: item.rank === 2, bronze: item.rank === 3 }">{{ activityNumber(item.rank) }}</td>
              <td>{{ item.displayName ?? '匿名玩家' }}</td>
              <td>{{ activityDuration(item.seconds) }}</td>
            </tr>
          </tbody>
        </table>
        <p v-else class="activity-note" role="status">此范围暂无可显示的排行记录。</p>
        <p v-if="ranking.data.items.length && ranking.data.nextCursor === null" class="activity-note activity-followup" role="status">已到本次排行末页。</p>
      </template>
      <div v-if="cursor !== null || (ranking.status === 'ready' && ranking.data.nextCursor !== null)" class="actions">
        <button v-if="cursor !== null" type="button" class="button secondary" @click="firstPage">从第一页重读</button>
        <button v-if="ranking.status === 'ready' && ranking.data.nextCursor !== null" type="button" class="button secondary" @click="nextPage">下一页排行</button>
      </div>
    </template>
  </WorkspaceCard>
</template>

<style scoped>
.ranking-table caption {
  padding-bottom: 4px;
  color: var(--color-muted);
  text-align: start;
}

.ranking-table th,
.ranking-table td {
  padding-inline: 6px;
}

.ranking-table td {
  overflow-wrap: anywhere;
}

.ranking-table td.gold,
.ranking-table td.silver,
.ranking-table td.bronze {
  font-weight: 700;
}

.ranking-table td.gold { color: var(--color-warning); }
.ranking-table td.silver { color: var(--color-muted); }
.ranking-table td.bronze { color: light-dark(#904628, #f0b69c); }

.ranking-table td:first-child,
.ranking-table td:last-child {
  font-variant-numeric: tabular-nums;
}
</style>
