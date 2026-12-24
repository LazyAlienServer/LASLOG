<script setup lang="ts">
defineProps<{ member: boolean }>()
</script>

<template>
  <div class="activity-dashboard stack-cards">
    <ActivityOnlineOverview :member="member">
      <template #details="{ scopes }">
        <ActivityParticipationPanel v-if="member" :scopes="scopes" />
        <ActivityHistoryPanel :scopes="scopes" />
        <div class="activity-bottom">
          <ActivityPlaytimePanel />
          <ActivityLeaderboardPanel :member="member" :scopes="scopes" />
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
