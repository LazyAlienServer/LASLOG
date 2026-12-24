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
.activity-dashboard .activity-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 20px;
}

.activity-dashboard .activity-controls label {
  display: grid;
  gap: 4px;
  min-width: 0;
  font-size: 0.875em;
  font-weight: 600;
}

.activity-dashboard .activity-controls select {
  width: min(100%, 22rem);
  min-height: 44px;
  padding: 8px 12px;
  border: 1px solid var(--color-border);
  border-radius: 9px;
  background: var(--color-surface);
  color: var(--color-foreground);
  font: inherit;
  font-size: 1rem;
}

.activity-dashboard .activity-controls select:focus-visible {
  outline: 3px solid var(--color-focus);
  outline-offset: 2px;
}

.activity-dashboard .activity-note {
  color: var(--color-muted);
  font-size: 0.875em;
}

.activity-dashboard .activity-followup {
  margin-top: 16px;
}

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
