<script setup lang="ts">
import type { EntryState } from '~/utils/entry'

const props = defineProps<{ entry: EntryState, rechecking: boolean }>()
const member = computed(() => props.entry.relationship === 'MEMBER')
</script>

<template>
  <div class="activity-dashboard stack-cards">
    <ActivityOnlineOverview :entry="entry" :rechecking="rechecking">
      <template #details="{ scopes, scopeKey, paused }">
        <div v-show="!paused" class="stack-cards">
          <ActivityParticipationPanel v-if="member" :scopes="scopes" />
          <ActivityHistoryPanel :scopes="scopes" :scope-key="scopeKey" :paused="paused" />
          <div class="activity-bottom">
            <ActivityPlaytimePanel />
            <ActivityLeaderboardPanel :member="member" :scopes="scopes" />
          </div>
        </div>
      </template>
    </ActivityOnlineOverview>
  </div>
</template>

<style>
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
