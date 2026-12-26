<script setup lang="ts">
import { activityDateTime, activityStatuses } from '~/utils/activity-display'
import { ApiFailure } from '~/utils/api'
import { fetchActivityOnline } from '~/utils/minecraft-activity'
import type { ActivityOnlineItem } from '~/utils/minecraft-activity'

const props = defineProps<{ scope: string, name: string }>()
const emit = defineEmits<{ close: [] }>()
const cursor = ref<string | null>(null)
const page = ref(1)
const { state, retry } = useActivityRead(signal => fetchActivityOnline(props.scope, cursor.value, signal))
const invalidCursor = computed(() => cursor.value !== null && state.value.status === 'error'
  && state.value.error instanceof ApiFailure && (state.value.error.status === 400 || state.value.error.status === 409))
const resultStart = useTemplateRef('resultStart')
const groups = computed(() => {
  const members: ActivityOnlineItem[] = []
  const visitors: ActivityOnlineItem[] = []
  const unknown: ActivityOnlineItem[] = []
  if (state.value.status === 'ready') {
    for (const item of state.value.data.items) {
      const group = item.relationship === 'MEMBER' ? members : item.relationship === 'VISITOR' ? visitors : unknown
      group.push(item)
    }
  }
  return [{ label: '成员', items: members }, { label: '访客', items: visitors }, { label: '身份未公开', items: unknown }]
})

function refresh() {
  if (cursor.value === null) retry()
  else cursor.value = null
  page.value = 1
}

function nextPage() {
  if (state.value.status !== 'ready' || state.value.data.nextCursor === null) return
  cursor.value = state.value.data.nextCursor
  page.value++
  void nextTick(() => resultStart.value?.focus())
}
</script>

<template>
  <CommunityDialog :title="`${name} · 在线名单`" @close="emit('close')">
    <p class="roster-note">每个在线游戏角色单独列出；同一人可能有多个角色。名单按最近观测显示，不会自动刷新。</p>
    <div class="roster-actions">
      <button
        v-if="state.status !== 'error'"
        type="button"
        class="button secondary"
        :disabled="state.status === 'loading'"
        @click="refresh"
      >刷新在线名单</button>
    </div>
    <p ref="resultStart" class="roster-note" tabindex="-1">在线名单 · 第 {{ page }} 页</p>
    <p v-if="state.status === 'loading'" class="state-message" role="status">正在读取在线名单…</p>
    <template v-else-if="state.status === 'error'">
      <template v-if="invalidCursor">
        <p class="notice warning" role="alert">此前的在线名单分页已失效，请刷新后从第一页读取。</p>
        <button type="button" class="button secondary" @click="refresh">刷新在线名单</button>
      </template>
      <ActivityReadError v-else :error="state.error" subject="在线名单" @retry="retry" />
    </template>
    <template v-else-if="state.status === 'ready'">
      <p class="roster-note" role="status">
        {{ activityStatuses[state.data.status] }}<template v-if="state.data.status === 'PARTIAL'">，以下仅为已观测到的角色，非全部名单</template>
        <template v-if="state.data.observedAt"> · 观测于 <time :datetime="state.data.observedAt">{{ activityDateTime(state.data.observedAt) }}</time>（上海时间）</template>
      </p>
      <p v-if="state.data.status === 'UNAVAILABLE' || state.data.status === 'NOT_CONFIGURED'" class="state-message">当前无法确认在线名单。</p>
      <template v-else>
        <p v-if="!state.data.items.length" class="roster-note">{{ state.data.status === 'COMPLETE' ? '本次观测没有在线角色。' : '没有可显示的已观测角色。' }}</p>
        <template v-for="group in groups" :key="group.label">
          <section v-if="group.items.length" class="roster-group">
            <h3>{{ group.label }}</h3>
            <ul>
              <li v-for="(item, index) in group.items" :key="index">
                <template v-if="item.gameName || item.displayName || item.profileId">
                  <div>
                    <span v-if="item.gameName">游戏角色：{{ item.gameName }}</span>
                    <small class="roster-note">暂无游戏头像</small>
                  </div>
                  <div v-if="item.profileId || item.displayName" class="roster-profile">
                    <ProfileAvatar v-if="item.profileId && item.hasAvatar" saved compact :target="item.profileId" />
                    <div>
                      <small class="roster-note">{{ item.hasAvatar ? 'LASLOG 资料与站内头像' : 'LASLOG 资料' }}</small>
                      <NuxtLink v-if="item.profileId" :to="`/profiles/${item.profileId}`" @click="emit('close')">{{ item.displayName || '查看资料' }}</NuxtLink>
                      <span v-else>{{ item.displayName }}</span>
                    </div>
                  </div>
                </template>
                <span v-else>匿名玩家</span>
              </li>
            </ul>
          </section>
        </template>
        <button v-if="state.data.nextCursor !== null" type="button" class="button secondary" @click="nextPage">下一页在线名单</button>
      </template>
    </template>
  </CommunityDialog>
</template>

<style scoped>
.roster-note {
  color: var(--color-muted);
  font-size: 0.875em;
}

.roster-actions,
.roster-group {
  margin-block: 12px;
}

.roster-group h3 {
  font-size: 0.95em;
}

.roster-group ul {
  display: grid;
  margin-block: 6px 0;
  padding: 0;
  list-style: none;
}

.roster-group li {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  align-items: center;
  min-height: 44px;
  gap: 8px 16px;
  padding-block: 8px;
  border-bottom: 1px solid var(--color-border);
}

.roster-profile {
  display: flex;
  align-items: center;
  gap: 8px;
}

.roster-group a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  text-decoration: underline;
}

.roster-group small {
  display: block;
}
</style>
